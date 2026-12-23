package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.network.ControlPacket
import com.example.network.DarkDeskProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles incoming `0x07` chunked file transfers from Linux Host v1.3,
 * saves completed files safely to `Downloads/DarkDesk/` via scoped storage (`MediaStore.Downloads`)
 * with zero broad storage permissions, and exposes open/share intents via [FileProvider].
 */
class FileDropRepository(context: Context) {

    private val appContext = context.applicationContext
    private val pendingBuffers = ConcurrentHashMap<String, MutableList<Pair<Int, ByteArray>>>()

    private val _files = MutableStateFlow<List<ReceivedFileItem>>(emptyList())
    val files: StateFlow<List<ReceivedFileItem>> = _files.asStateFlow()

    private val _activeTransfer = MutableStateFlow<FileTransferProgress?>(null)
    val activeTransfer: StateFlow<FileTransferProgress?> = _activeTransfer.asStateFlow()

    init {
        refreshLocalFiles()
    }

    fun handleIncomingChunk(chunk: ControlPacket.FileChunk): ReceivedFileItem? {
        val safeName = DarkDeskProtocol.sanitizeFilename(chunk.filename)
        if (chunk.totalChunks <= 0 || chunk.chunkIndex !in 0 until chunk.totalChunks) return null

        val list = pendingBuffers.getOrPut(safeName) { mutableListOf() }
        synchronized(list) {
            list.removeAll { it.first == chunk.chunkIndex }
            list.add(chunk.chunkIndex to chunk.data)
            _activeTransfer.value = FileTransferProgress(
                filename = safeName,
                receivedChunks = list.size,
                totalChunks = chunk.totalChunks
            )
            if (list.size < chunk.totalChunks) return null

            pendingBuffers.remove(safeName)
            val orderedBytes = list.sortedBy { it.first }.fold(java.io.ByteArrayOutputStream()) { acc, pair ->
                acc.write(pair.second)
                acc
            }.toByteArray()

            _activeTransfer.value = null
            return saveCompletedFile(safeName, orderedBytes)
        }
    }

    fun saveCompletedFile(filename: String, bytes: ByteArray): ReceivedFileItem? {
        val safeName = DarkDeskProtocol.sanitizeFilename(filename)
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"

        // Always keep a copy in app-scoped Downloads/DarkDesk for reliable FileProvider open/share
        val appDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "DarkDesk").apply {
            if (!exists()) mkdirs()
        }
        val localFile = File(appDir, safeName)
        runCatching {
            FileOutputStream(localFile).use { it.write(bytes) }
        }.onFailure { return null }

        // On Android 10+ (API 29+), mirror into shared Downloads/DarkDesk via zero-permission MediaStore
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DarkDesk")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            }
        }

        val providerUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            localFile
        )
        val item = ReceivedFileItem(
            id = UUID.randomUUID().toString(),
            name = safeName,
            sizeBytes = bytes.size.toLong(),
            mimeType = mimeType,
            uriString = providerUri.toString(),
            receivedAtMillis = System.currentTimeMillis()
        )
        _files.update { current -> listOf(item) + current.filterNot { it.name == item.name } }
        return item
    }

    fun refreshLocalFiles() {
        val appDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "DarkDesk")
        if (!appDir.exists()) {
            _files.value = emptyList()
            return
        }
        val items = appDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val ext = file.name.substringAfterLast('.', "").lowercase()
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    file
                )
                ReceivedFileItem(
                    id = file.absolutePath,
                    name = file.name,
                    sizeBytes = file.length(),
                    mimeType = mime,
                    uriString = uri.toString(),
                    receivedAtMillis = file.lastModified()
                )
            }
            .orEmpty()
        _files.value = items
    }

    fun deleteFile(item: ReceivedFileItem) {
        val appDir = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "DarkDesk")
        runCatching { File(appDir, item.name).delete() }
        _files.update { list -> list.filterNot { it.id == item.id } }
    }

    fun createOpenIntent(item: ReceivedFileItem): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(item.uriString), item.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createShareIntent(item: ReceivedFileItem): Intent = Intent(Intent.ACTION_SEND).apply {
        type = item.mimeType
        putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }.let { Intent.createChooser(it, "Share ${item.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}
