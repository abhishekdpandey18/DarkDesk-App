package com.example.ui.components

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.data.AppNotificationFilterItem
import com.example.data.CommandOutputEntry
import com.example.data.DarkDeskPlugin
import com.example.data.EcosystemPermissionStatus
import com.example.data.RemoteFsEntry
import com.example.data.SharedIncomingItem
import com.example.data.SmsMessageItem
import com.example.data.SmsThreadItem
import com.example.data.TrustedHost
import com.example.ui.theme.DarkDeskThemeTokens

/**
 * Displays stdout/stderr returned by a `0x0D` ActionResult with one-tap copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandOutputSheet(
    entry: CommandOutputEntry,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("command_output_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (entry.isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (entry.isOk) colors.statusSuccess else colors.statusError
                    )
                    Text(
                        text = entry.actionId,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                }
                IconButton(
                    onClick = { onCopy(entry.output) },
                    modifier = Modifier.testTag("copy_command_output_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Output", tint = colors.accentContent)
                }
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.bgCanvas,
                border = BorderStroke(1.dp, colors.borderDivider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = entry.output,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.textPrimary,
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .padding(14.dp)
                )
            }
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.textOnAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Close")
            }
        }
    }
}

/**
 * Remote Linux host file browser (`0x19`) with path navigation, upload, download, and open-on-host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFsBrowserSheet(
    currentPath: String,
    entries: List<RemoteFsEntry>,
    isLoading: Boolean,
    onNavigate: (String) -> Unit,
    onDownload: (RemoteFsEntry) -> Unit,
    onOpenOnHost: (RemoteFsEntry) -> Unit,
    onUploadUri: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onUploadUri(uri)
    }

    LaunchedEffect(Unit) {
        if (entries.isEmpty()) onNavigate(currentPath)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .testTag("remote_fs_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (currentPath != "/") {
                        IconButton(
                            onClick = {
                                val parent = currentPath.substringBeforeLast('/').ifBlank { "/" }
                                onNavigate(parent)
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up", tint = colors.textPrimary)
                        }
                    }
                    Column {
                        Text("Browse Host", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Text(currentPath, style = MaterialTheme.typography.labelSmall, color = colors.accentContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(
                    onClick = { uploadPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("remote_fs_upload_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = "Upload", tint = colors.accentContent)
                }
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = colors.accentContent, modifier = Modifier.size(28.dp))
                }
            } else if (entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(34.dp))
                    Text("No Files", style = MaterialTheme.typography.titleSmall, color = colors.textSecondary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(entries, key = { it.path }, contentType = { if (it.isDirectory) "dir" else "file" }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.bgSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    if (entry.isDirectory) onNavigate(entry.path) else onDownload(entry)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) colors.accentContent else colors.textSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!entry.isDirectory) {
                                        Text(
                                            text = formatBytesShort(entry.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                                if (!entry.isDirectory) {
                                    IconButton(onClick = { onOpenOnHost(entry) }) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open On Host", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDownload(entry) }) {
                                        Icon(Icons.Rounded.Download, contentDescription = "Download", tint = colors.accentContent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Per-device modular plugin toggles with graceful inline permission triggers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsSheet(
    host: TrustedHost,
    permissions: EcosystemPermissionStatus,
    onTogglePlugin: (DarkDeskPlugin) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onPickSafFolder: () -> Unit,
    onPermissionsUpdated: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    val smsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onPermissionsUpdated()
    }
    val phonePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onPermissionsUpdated()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .testTag("plugins_sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Plugins · ${host.name}",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${host.enabledPlugins.size} Active",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.accentContent
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(DarkDeskPlugin.entries, key = { it.id }, contentType = { "plugin_row" }) { plugin ->
                    val enabled = plugin.id in host.enabledPlugins
                    val needsAction = when (plugin) {
                        DarkDeskPlugin.NOTIFICATIONS -> enabled && !permissions.notificationListenerGranted
                        DarkDeskPlugin.SMS -> enabled && !permissions.smsGranted
                        DarkDeskPlugin.CALLS -> enabled && !permissions.phoneStateGranted
                        DarkDeskPlugin.SFTP -> enabled && !permissions.safFolderSelected
                        else -> false
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.bgSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(plugin.label, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                                if (needsAction) {
                                    Text("Grant Access", style = MaterialTheme.typography.labelSmall, color = colors.statusWarning)
                                }
                            }
                            if (needsAction) {
                                TextButton(
                                    onClick = {
                                        when (plugin) {
                                            DarkDeskPlugin.NOTIFICATIONS -> onOpenNotificationSettings()
                                            DarkDeskPlugin.SMS -> smsPermLauncher.launch(
                                                arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS)
                                            )
                                            DarkDeskPlugin.CALLS -> phonePermLauncher.launch(
                                                arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
                                            )
                                            DarkDeskPlugin.SFTP -> onPickSafFolder()
                                            else -> Unit
                                        }
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Allow", color = colors.accentContent)
                                }
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { onTogglePlugin(plugin) },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = colors.accentContent,
                                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                                    uncheckedThumbColor = androidx.compose.ui.graphics.Color.White
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Searchable per-app notification sync filter sheet (no QUERY_ALL_PACKAGES).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationFilterSheet(
    apps: List<AppNotificationFilterItem>,
    onToggleMute: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(250L)
        debouncedQuery = query
    }
    val filtered = remember(apps, debouncedQuery) {
        if (debouncedQuery.isBlank()) apps
        else apps.filter { it.label.contains(debouncedQuery, ignoreCase = true) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .testTag("notification_filter_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("App Filters", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search Apps") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.packageName }, contentType = { "app_filter_row" }) { app ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.bgSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = !app.muted,
                                onCheckedChange = { onToggleMute(app.packageName) },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = colors.accentContent,
                                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                                    uncheckedThumbColor = androidx.compose.ui.graphics.Color.White
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Play-safe SMS thread viewer, search, and quick reply sheet (`0x1A`–`0x1B`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsSheet(
    hasPermission: Boolean,
    threads: List<SmsThreadItem>,
    messages: List<SmsMessageItem>,
    onSearch: (String) -> Unit,
    onOpenThread: (String) -> Unit,
    onSendReply: (address: String, body: String) -> Unit,
    onPermissionGranted: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    var query by remember { mutableStateOf("") }
    var selectedThread by remember { mutableStateOf<SmsThreadItem?>(null) }
    var draft by remember { mutableStateOf("") }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onPermissionGranted()
    }

    LaunchedEffect(hasPermission, query) {
        if (!hasPermission) return@LaunchedEffect
        if (query.isNotBlank()) delay(250L)
        onSearch(query)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .testTag("sms_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedThread != null) {
                    IconButton(onClick = { selectedThread = null }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                    }
                }
                Text(
                    text = selectedThread?.displayName ?: "Messages",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
            }

            if (!hasPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Sms, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(34.dp))
                    Text("SMS Access", style = MaterialTheme.typography.titleSmall, color = colors.textSecondary)
                    Button(
                        onClick = {
                            smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS))
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.textOnAccent),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Allow SMS")
                    }
                }
            } else if (selectedThread == null) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search SMS") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(threads, key = { it.threadId }, contentType = { "sms_thread" }) { thread ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.bgSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    selectedThread = thread
                                    onOpenThread(thread.threadId)
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(thread.displayName, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, maxLines = 1)
                                Text(thread.snippet, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(messages, key = { it.id }, contentType = { if (it.isIncoming) "sms_in" else "sms_out" }) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.isIncoming) Arrangement.Start else Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (msg.isIncoming) colors.bgSurfaceElevated else colors.accentSoft,
                                modifier = Modifier.fillMaxWidth(0.82f)
                            ) {
                                Text(
                                    text = msg.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.isIncoming) colors.textPrimary else colors.accentContent,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        placeholder = { Text("Reply") },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val addr = selectedThread?.address ?: return@IconButton
                            if (draft.isNotBlank()) {
                                onSendReply(addr, draft.trim())
                                draft = ""
                            }
                        },
                        modifier = Modifier
                            .background(colors.accent, RoundedCornerShape(999.dp))
                            .testTag("sms_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = colors.textOnAccent)
                    }
                }
            }
        }
    }
}

/**
 * Target desktop chooser when content is shared into DarkDesk via the Android Share Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareTargetSheet(
    item: SharedIncomingItem,
    hosts: List<TrustedHost>,
    onPickHost: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = DarkDeskThemeTokens.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = DarkDeskThemeTokens.SheetCorner, topEnd = DarkDeskThemeTokens.SheetCorner)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
                .testTag("share_target_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Send To Host", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            Text(
                text = item.displayLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.accentContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hosts.isEmpty()) {
                Text("No Devices", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            } else {
                hosts.forEach { host ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.bgSurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onPickHost(host.id) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Laptop, contentDescription = null, tint = colors.accentContent)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(host.name, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                                Text(host.ipAddress, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

private fun formatBytesShort(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576f)
    bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024f)
    else -> "$bytes B"
}
