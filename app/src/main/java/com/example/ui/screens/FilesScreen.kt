package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.DarkDeskViewModel
import com.example.V17HubSheet
import com.example.network.ConnectionState
import com.example.ui.components.OneUiCardGroup
import com.example.ui.components.OneUiGroupDivider
import com.example.ui.components.OneUiPillButton
import com.example.ui.components.OneUiScaffold
import com.example.ui.components.OneUiSettingRow
import com.example.ui.components.OneUiSwitchRow
import com.example.ui.components.PillButtonVariant
import com.example.ui.components.RemoteFsBrowserSheet
import com.example.ui.theme.DarkDeskThemeTokens

@Composable
fun FilesScreen(viewModel: DarkDeskViewModel) {
    val files by viewModel.receivedFiles.collectAsStateWithLifecycle()
    val activeTransfer by viewModel.activeFileTransfer.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val remotePath by viewModel.remoteFsPath.collectAsStateWithLifecycle()
    val remoteEntries by viewModel.remoteFsEntries.collectAsStateWithLifecycle()
    val remoteLoading by viewModel.remoteFsLoading.collectAsStateWithLifecycle()
    val v17State by viewModel.v17State.collectAsStateWithLifecycle()

    var showRemoteFs by remember { mutableStateOf(false) }
    val isConnected = connectionState is ConnectionState.Connected

    val safFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setSafTreeUri(uri)
    }
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.uploadUriToHost(uri)
    }

    OneUiScaffold(
        title = "Files",
        subtitle = if (files.isEmpty()) null else "${files.size} files",
        topBarActions = {
            IconButton(
                onClick = viewModel::refreshFiles,
                modifier = Modifier
                    .testTag("files_refresh_button")
                    .semantics { contentDescription = "Refresh received files" }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = DarkDeskThemeTokens.colors.textPrimary
                )
            }
        }
    ) {
        item(key = "ecosystem_files_actions") {
            OneUiCardGroup(title = "Bridge") {
                OneUiSettingRow(
                    title = "Browse Host",
                    subtitle = if (isConnected) remotePath else "Offline",
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Laptop,
                    onClick = { if (isConnected) showRemoteFs = true },
                    testTag = "files_browse_host_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Open",
                            variant = if (isConnected) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                            onClick = { if (isConnected) showRemoteFs = true }
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "SAF Folder",
                    subtitle = if (settings.safTreeUri.isNotBlank()) "Port 5904 · Active" else "Pick Folder",
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.CreateNewFolder,
                    onClick = { safFolderLauncher.launch(null) },
                    testTag = "files_saf_folder_row",
                    trailing = {
                        OneUiPillButton(
                            text = if (settings.safTreeUri.isNotBlank()) "Change" else "Choose",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { safFolderLauncher.launch(null) }
                        )
                    }
                )
                if (isConnected) {
                    OneUiGroupDivider(hasLeadingIcon = true)
                    OneUiSettingRow(
                        title = "Send File",
                        leadingIcon = Icons.Rounded.UploadFile,
                        onClick = { uploadPicker.launch(arrayOf("*/*")) },
                        testTag = "files_send_upload_row"
                    )
                }
            }
        }

        item(key = "v17_sync_vault_group") {
            OneUiCardGroup(title = "Sync & Vault") {
                OneUiSwitchRow(
                    title = "Folder Sync",
                    subtitle = v17State.folderSyncStatus,
                    leadingIcon = Icons.Rounded.Refresh,
                    checked = settings.folderSyncEnabled,
                    onCheckedChange = { viewModel.toggleFolderSync() }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSwitchRow(
                    title = "Photo Backup",
                    subtitle = if (v17State.photoBackupPending > 0) "${v17State.photoBackupPending} queued" else null,
                    leadingIcon = Icons.Rounded.Image,
                    checked = settings.photoBackupEnabled,
                    onCheckedChange = { viewModel.togglePhotoBackup() }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Vault",
                    subtitle = if (v17State.vaultLocked) "AES-256 Locked" else "Unlocked",
                    leadingIcon = Icons.Rounded.Description,
                    onClick = { viewModel.openHubSheet(V17HubSheet.SECURITY_VAULT) },
                    testTag = "files_open_vault_row",
                    trailing = {
                        OneUiPillButton(
                            text = "Open",
                            variant = PillButtonVariant.SECONDARY,
                            onClick = { viewModel.openHubSheet(V17HubSheet.SECURITY_VAULT) }
                        )
                    }
                )
                OneUiGroupDivider(hasLeadingIcon = true)
                OneUiSettingRow(
                    title = "Guest Drop",
                    subtitle = v17State.guestDropUrl.ifBlank { "Inactive" },
                    useMonospaceSubtitle = true,
                    leadingIcon = Icons.Rounded.Share,
                    onClick = { viewModel.requestGuestDropUrl(v17State.guestDropUrl.isBlank()) }
                )
            }
        }

        if (activeTransfer != null) {
            val transfer = activeTransfer!!
            item(key = "active_transfer_card") {
                OneUiCardGroup(
                    title = "Receiving",
                    borderColor = DarkDeskThemeTokens.colors.accentBorder
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = transfer.filename,
                            style = MaterialTheme.typography.titleMedium,
                            color = DarkDeskThemeTokens.colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { transfer.fraction },
                            color = DarkDeskThemeTokens.colors.accentContent,
                            trackColor = DarkDeskThemeTokens.colors.borderDivider,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${transfer.receivedChunks}/${transfer.totalChunks} · ${(transfer.fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = DarkDeskThemeTokens.colors.accentContent
                        )
                    }
                }
            }
        }

        item(key = "received_files_group") {
            OneUiCardGroup(title = "Received (${files.size})") {
                if (files.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = DarkDeskThemeTokens.colors.accentContent,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No Files",
                            style = MaterialTheme.typography.titleMedium,
                            color = DarkDeskThemeTokens.colors.textPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    files.forEachIndexed { index, file ->
                        if (index > 0) OneUiGroupDivider(hasLeadingIcon = true)
                        val icon = when {
                            file.mimeType.startsWith("image/") -> Icons.Rounded.Image
                            file.mimeType.startsWith("text/") -> Icons.Rounded.Description
                            else -> Icons.Rounded.DownloadDone
                        }
                        OneUiSettingRow(
                            title = file.name,
                            subtitle = "${formatFileSize(file.sizeBytes)} · ${file.mimeType}",
                            useMonospaceSubtitle = true,
                            leadingIcon = icon,
                            onClick = { viewModel.openFile(file) },
                            testTag = "received_file_${file.name}",
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { viewModel.shareFile(file) },
                                        modifier = Modifier.semantics { contentDescription = "Share ${file.name}" }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            tint = DarkDeskThemeTokens.colors.accentContent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteFile(file) },
                                        modifier = Modifier.semantics { contentDescription = "Delete ${file.name}" }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = DarkDeskThemeTokens.colors.statusError,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showRemoteFs) {
        RemoteFsBrowserSheet(
            currentPath = remotePath,
            entries = remoteEntries,
            isLoading = remoteLoading,
            onNavigate = viewModel::browseRemotePath,
            onDownload = viewModel::downloadRemoteFile,
            onOpenOnHost = viewModel::openRemoteFileOnHost,
            onUploadUri = viewModel::uploadUriToHost,
            onDismiss = { showRemoteFs = false }
        )
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024L -> "%.1f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}
