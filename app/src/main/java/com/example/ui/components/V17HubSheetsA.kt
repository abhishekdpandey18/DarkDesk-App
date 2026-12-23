package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.DarkDeskViewModel
import com.example.data.PortForwardRule
import com.example.data.ReminderItem
import com.example.data.SshKeyEntry
import com.example.data.V17LiveState
import com.example.data.WolDevice
import com.example.network.DarkDeskProtocol
import com.example.ui.theme.DarkDeskThemeTokens

@Composable
internal fun TerminalHubSheet(
    state: V17LiveState,
    sshKeys: List<SshKeyEntry>,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var cmdInput by remember { mutableStateOf("") }
    var keyLabel by remember { mutableStateOf("") }
    var keyValue by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Terminal", onAction = { viewModel.clearTerminalOutput() }, actionLabel = "Clear")
        HubTabRow(listOf("PTY", "SSH Keys"), tab) { tab = it }

        if (tab == 0) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 260.dp),
                shape = RoundedCornerShape(16.dp),
                color = c.bgCanvas,
                border = BorderStroke(1.dp, c.borderDivider)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    state.terminalLines.takeLast(80).forEach { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = c.textPrimary
                        )
                    }
                }
            }
            // Extra key bar: Ctrl+C, Tab, Esc, arrows
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "Ctrl+C" to "\u0003",
                    "Tab" to "\t",
                    "Esc" to "\u001b",
                    "Ctrl+D" to "\u0004",
                    "↑" to "\u001b[A",
                    "↓" to "\u001b[B",
                    "←" to "\u001b[D",
                    "→" to "\u001b[C"
                ).forEach { (label, seq) ->
                    HubChip(label, selected = false) { viewModel.sendTerminalControlKey(seq) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    placeholder = { Text("Command") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    viewModel.sendTerminalInput(cmdInput)
                    cmdInput = ""
                }) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run", tint = c.accentContent)
                }
            }
        } else {
            sshKeys.forEach { k ->
                HubCardRow(
                    title = k.label,
                    subtitle = k.publicKey.take(32),
                    trailing = {
                        IconButton(onClick = { viewModel.removeSshKey(k.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = c.statusError)
                        }
                    }
                )
            }
            OutlinedTextField(value = keyLabel, onValueChange = { keyLabel = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = keyValue, onValueChange = { keyValue = it }, label = { Text("Public Key") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
            OneUiPillButton("Add SSH Key", onClick = {
                viewModel.addSshKey(keyLabel, keyValue)
                keyLabel = ""
                keyValue = ""
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun DevOpsHubSheet(
    state: V17LiveState,
    portForwards: List<PortForwardRule>,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var logUnit by remember { mutableStateOf("darkdesk") }
    var pfLabel by remember { mutableStateOf("") }
    var pfLocal by remember { mutableStateOf("8080") }
    var pfRemote by remember { mutableStateOf("8080") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("DevOps", onAction = { viewModel.requestDevOpsRefresh() }, actionLabel = "Refresh")
        HubTabRow(listOf("Docker", "Services", "Logs", "Ports", "Procs"), tab) { tab = it }

        if (state.gitStatus.repo.isNotBlank()) {
            HubCardRow(
                title = "${state.gitStatus.repo} · ${state.gitStatus.branch}",
                subtitle = "Dirty ${state.gitStatus.dirty} · ↑${state.gitStatus.ahead} ↓${state.gitStatus.behind}"
            )
        }

        when (tab) {
            0 -> {
                if (state.dockerContainers.isEmpty()) HubEmptyState("No Containers")
                state.dockerContainers.forEach { d ->
                    HubCardRow(
                        title = d.name,
                        subtitle = "${d.state} · ${d.image.take(24)}",
                        trailing = {
                            Row {
                                IconButton(onClick = { viewModel.controlDocker(if (d.state == "running") "stop" else "start", d.id) }) {
                                    Icon(if (d.state == "running") Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = "Toggle", tint = c.accentContent)
                                }
                                IconButton(onClick = { viewModel.controlDocker("restart", d.id) }) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Restart", tint = c.textSecondary)
                                }
                            }
                        }
                    )
                }
            }
            1 -> {
                if (state.systemdServices.isEmpty()) HubEmptyState("No Services")
                state.systemdServices.forEach { svc ->
                    HubCardRow(
                        title = svc.unit,
                        subtitle = svc.activeState,
                        trailing = {
                            OneUiSwitch(
                                checked = svc.activeState == "active",
                                onCheckedChange = { on ->
                                    viewModel.controlSystemd(if (on) "start" else "stop", svc.unit, svc.userScope)
                                }
                            )
                        }
                    )
                }
            }
            2 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = logUnit, onValueChange = { logUnit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1f))
                    OneUiPillButton(if (state.logsPaused) "Resume" else "Pause", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.toggleLogsPaused() })
                    IconButton(onClick = { viewModel.startLogStream(logUnit) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Stream", tint = c.accentContent)
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 200.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = c.bgCanvas,
                    border = BorderStroke(1.dp, c.borderDivider)
                ) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                        if (state.logLines.isEmpty()) Text("No Logs", color = c.textTertiary, fontSize = 12.sp)
                        state.logLines.takeLast(80).forEach {
                            Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = c.textSecondary)
                        }
                    }
                }
            }
            3 -> {
                portForwards.forEach { rule ->
                    HubCardRow(
                        title = rule.label,
                        subtitle = "${rule.localPort} → ${rule.remotePort}",
                        trailing = {
                            IconButton(onClick = { viewModel.removePortForward(rule.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = c.statusError)
                            }
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = pfLabel, onValueChange = { pfLabel = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.weight(1.3f))
                    OutlinedTextField(value = pfLocal, onValueChange = { pfLocal = it.filter(Char::isDigit) }, label = { Text("Local") }, singleLine = true, modifier = Modifier.weight(0.9f))
                    OutlinedTextField(value = pfRemote, onValueChange = { pfRemote = it.filter(Char::isDigit) }, label = { Text("Host") }, singleLine = true, modifier = Modifier.weight(0.9f))
                }
                OneUiPillButton("Add Forward", onClick = {
                    val l = pfLocal.toIntOrNull() ?: return@OneUiPillButton
                    val r = pfRemote.toIntOrNull() ?: return@OneUiPillButton
                    viewModel.addPortForward(pfLabel, l, r)
                    pfLabel = ""
                }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                if (state.processes.isEmpty()) HubEmptyState("No Processes")
                state.processes.take(15).forEach { p ->
                    HubCardRow(
                        title = p.name,
                        subtitle = "PID ${p.pid} · ${p.cpuPercent.toInt()}% · ${p.memMb.toInt()}MB",
                        trailing = {
                            IconButton(onClick = { viewModel.killProcess(p.pid, forceKill = false) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Terminate", tint = c.statusError)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SensorsMediaHubSheet(
    state: V17LiveState,
    kritaEnabled: Boolean,
    onToggleKrita: (Boolean) -> Unit,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var ocrText by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Sensors & Media")

        // Webcam card
        HubCardRow(
            title = "Webcam",
            subtitle = "${state.webcamPreset} · ${state.webcamFps}fps · ${state.webcamFacing}",
            trailing = { OneUiSwitch(state.webcamActive, { viewModel.toggleWebcam(active = it) }) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("480p", "720p", "1080p").forEach { preset ->
                HubChip(preset, state.webcamPreset == preset) { viewModel.toggleWebcam(active = state.webcamActive, preset = preset) }
            }
            HubChip(if (state.webcamFacing == "back") "Rear" else "Front", true) {
                viewModel.toggleWebcam(active = state.webcamActive, facing = if (state.webcamFacing == "back") "front" else "back")
            }
        }

        HubCardRow(
            title = "Mic Uplink",
            subtitle = if (state.micActive) "Live 16kHz" else "Idle",
            trailing = { OneUiSwitch(state.micActive, { viewModel.toggleMicUplink(it) }) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("host" to "Host", "earpiece" to "Earpiece", "speaker" to "Speaker").forEach { (id, lbl) ->
                HubChip(lbl, state.callAudioRoute == id) { viewModel.setCallAudioRoute(id) }
            }
        }

        HubCardRow(
            title = "Air Mouse",
            subtitle = if (state.airMouseActive) "Gyro Active" else "Idle",
            trailing = { OneUiSwitch(state.airMouseActive, { viewModel.toggleAirMouse(it) }) }
        )
        HubCardRow(
            title = "Krita Profile",
            subtitle = if (kritaEnabled) "High Pressure" else "Standard",
            trailing = { OneUiSwitch(kritaEnabled, onToggleKrita) }
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OneUiPillButton(
                text = if (state.torchOn) "Torch On" else "Torch",
                leadingIcon = Icons.Rounded.FlashlightOn,
                variant = if (state.torchOn) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                onClick = { viewModel.toggleTorch() },
                modifier = Modifier.weight(1f)
            )
            OneUiPillButton(
                text = "Lamp",
                leadingIcon = Icons.Rounded.LightMode,
                variant = if (state.screenLampOn) PillButtonVariant.PRIMARY else PillButtonVariant.SECONDARY,
                onClick = { viewModel.toggleScreenLamp() },
                modifier = Modifier.weight(1f)
            )
        }

        HubCardRow(
            title = "Ambient Lux",
            subtitle = "${state.ambientLux.toInt()} lx",
            trailing = { OneUiPillButton("Read", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.toggleAmbientLuxSensor(true) }) }
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = ocrText, onValueChange = { ocrText = it }, label = { Text("Push Text / OCR") }, singleLine = true, modifier = Modifier.weight(1f))
            OneUiPillButton("Push", onClick = {
                viewModel.pushOcrText(ocrText)
                ocrText = ""
            })
        }
    }
}

@Composable
internal fun SmartHomeRemoteHubSheet(
    state: V17LiveState,
    wolDevices: List<WolDevice>,
    reminders: List<ReminderItem>,
    viewModel: DarkDeskViewModel
) {
    val c = DarkDeskThemeTokens.colors
    var tab by remember { mutableIntStateOf(0) }
    var wolName by remember { mutableStateOf("") }
    var wolMac by remember { mutableStateOf("") }
    var haEntity by remember { mutableStateOf("light.desk") }
    var remTitle by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeaderRow("Remote & Home")
        HubTabRow(listOf("Remote", "WoL", "Home", "Agenda"), tab) { tab = it }

        when (tab) {
            0 -> {
                // Couch / TV D-pad
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = { viewModel.sendStickyKey(103, 0) }) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Up", tint = c.textPrimary, modifier = Modifier.size(34.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.sendStickyKey(105, 0) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Left", tint = c.textPrimary, modifier = Modifier.size(34.dp))
                        }
                        Surface(
                            onClick = { viewModel.sendStickyKey(28, 0) },
                            shape = CircleShape,
                            color = c.accent,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("OK", style = MaterialTheme.typography.titleSmall, color = c.textOnAccent)
                            }
                        }
                        IconButton(onClick = { viewModel.sendStickyKey(106, 0) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Right", tint = c.textPrimary, modifier = Modifier.size(34.dp))
                        }
                    }
                    IconButton(onClick = { viewModel.sendStickyKey(108, 0) }) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Down", tint = c.textPrimary, modifier = Modifier.size(34.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconButton(onClick = { viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_MUTE_TOGGLE) }) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeMute, contentDescription = "Mute", tint = c.textPrimary)
                        }
                        IconButton(onClick = { viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, volume = 0.35f) }) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Vol Down", tint = c.textPrimary)
                        }
                        IconButton(onClick = { viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_PLAY_PAUSE) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = c.accentContent)
                        }
                        IconButton(onClick = { viewModel.sendMediaCommand(DarkDeskProtocol.MEDIA_CMD_VOLUME_SET, volume = 0.85f) }) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Vol Up", tint = c.textPrimary)
                        }
                    }
                }
            }
            1 -> {
                wolDevices.forEach { d ->
                    HubCardRow(
                        title = d.name,
                        subtitle = d.macAddress,
                        trailing = {
                            Row {
                                IconButton(onClick = { viewModel.sendWolPacket(d) }) {
                                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Wake", tint = c.accentContent)
                                }
                                IconButton(onClick = { viewModel.removeWolDevice(d.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = c.statusError)
                                }
                            }
                        }
                    )
                }
                OutlinedTextField(value = wolName, onValueChange = { wolName = it }, label = { Text("Device Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = wolMac, onValueChange = { wolMac = it }, label = { Text("MAC (AA:BB:CC:DD:EE:FF)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OneUiPillButton("Add Device", leadingIcon = Icons.Rounded.Add, onClick = {
                    viewModel.addWolDevice(wolName, wolMac)
                    wolName = ""
                    wolMac = ""
                }, modifier = Modifier.fillMaxWidth())
            }
            2 -> {
                OutlinedTextField(value = haEntity, onValueChange = { haEntity = it }, label = { Text("HA Entity") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OneUiPillButton("Toggle Light", onClick = { viewModel.sendHomeAssistantToggle(haEntity, false) }, modifier = Modifier.weight(1f))
                    OneUiPillButton("Smart Plug", variant = PillButtonVariant.SECONDARY, onClick = { viewModel.sendHomeAssistantToggle(haEntity, true) }, modifier = Modifier.weight(1f))
                }
            }
            else -> {
                if (state.calendarEvents.isEmpty()) HubEmptyState("No Events")
                state.calendarEvents.take(5).forEach { ev ->
                    HubCardRow(title = ev.title, subtitle = "In ${ev.minutesUntil()} min")
                }
                reminders.forEach { r ->
                    HubCardRow(
                        title = r.title,
                        subtitle = if (r.done) "Done" else "Pending",
                        trailing = { OneUiSwitch(r.done, { viewModel.toggleReminderDone(r.id) }) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = remTitle, onValueChange = { remTitle = it }, label = { Text("Reminder") }, singleLine = true, modifier = Modifier.weight(1f))
                    OneUiPillButton("Add", onClick = {
                        viewModel.addReminder(remTitle, System.currentTimeMillis() + 3_600_000L)
                        remTitle = ""
                    })
                }
            }
        }
    }
}
