package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import java.util.concurrent.atomic.AtomicInteger

/**
 * Coordinates two-way text clipboard sync between Android and the Linux host
 * while suppressing echo loops from programmatically applied remote updates.
 */
class ClipboardSyncHelper(
    context: Context,
    private val onLocalClipboardChanged: (String) -> Unit
) {
    private val clipboardManager =
        context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private val lastSyncedHash = AtomicInteger(0)
    private var isRegistered = false

    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        val text = readCurrentText() ?: return@OnPrimaryClipChangedListener
        val hash = text.hashCode()
        if (hash == lastSyncedHash.get()) return@OnPrimaryClipChangedListener
        lastSyncedHash.set(hash)
        onLocalClipboardChanged(text)
    }

    fun start() {
        if (isRegistered) return
        clipboardManager?.addPrimaryClipChangedListener(listener)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        clipboardManager?.removePrimaryClipChangedListener(listener)
        isRegistered = false
    }

    fun applyRemoteText(text: String) {
        if (text.isEmpty()) return
        lastSyncedHash.set(text.hashCode())
        runCatching {
            clipboardManager?.setPrimaryClip(ClipData.newPlainText("DarkDesk", text))
        }
    }

    fun readCurrentText(): String? {
        val clip = clipboardManager?.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).text?.toString()?.takeIf { it.isNotBlank() && it.length <= 32_000 }
    }
}
