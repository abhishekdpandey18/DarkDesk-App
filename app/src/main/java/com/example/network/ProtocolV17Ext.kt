package com.example.network

import java.nio.charset.StandardCharsets

/**
 * Protocol v1.7 extension codec covering opcodes `0x20`–`0x4C` with strict
 * input validation (allowlists for systemd/Docker/XKB/roles/MACs/URLs/paths).
 */
internal object ProtocolV17Ext {
    val VALID_ROLES = setOf("admin", "standard", "viewer", "guest")
    val VALID_DOCKER_OPS = setOf("list", "start", "stop", "restart")
    val VALID_SYSTEMD_OPS = setOf("list", "start", "stop", "restart", "toggle")
    val VALID_PROCESS_OPS = setOf("list", "sigterm", "sigkill")
    val VALID_SNAP_DIRS = setOf("left", "right", "maximize", "restore")
    val VALID_AUDIO_ROUTES = setOf("host", "earpiece", "speaker")
    val VALID_SSH_OPS = setOf("list", "add", "remove", "connect")

    private val SAFE_UNIT_REGEX = Regex("^[A-Za-z0-9_.@-]{1,96}$")
    private val SAFE_CONTAINER_REGEX = Regex("^[A-Za-z0-9_.-]{1,64}$")
    private val SAFE_LAYOUT_REGEX = Regex("^[a-z]{2,3}(_[A-Z]{2})?(\\.[A-Za-z0-9_-]{1,16})?$")
    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")
    private val SAFE_HA_ENTITY_REGEX = Regex("^[a-z_]+\\.[a-z0-9_]{1,64}$")

    fun isValidServiceUnit(name: String): Boolean = SAFE_UNIT_REGEX.matches(name.trim())
    fun isValidContainerId(id: String): Boolean = SAFE_CONTAINER_REGEX.matches(id.trim())
    fun isValidXkbLayout(code: String): Boolean = SAFE_LAYOUT_REGEX.matches(code.trim())
    fun isValidMacAddress(mac: String): Boolean = MAC_REGEX.matches(mac.trim())
    fun isValidHaEntity(entityId: String): Boolean = SAFE_HA_ENTITY_REGEX.matches(entityId.trim())
    fun isValidRole(role: String): Boolean = role.trim().lowercase() in VALID_ROLES

    fun encode(packet: ControlPacket): ByteArray? = with(DarkDeskProtocol) {
        val json = when (packet) {
            is ControlPacket.WindowSelect ->
                """{"window_id":"${escapeJson(packet.windowId)}","screen_index":${packet.screenIndex.coerceIn(0, 8)},"pip":${packet.pip},"title":"${escapeJson(packet.title)}"}"""
            is ControlPacket.HostRecord ->
                """{"active":${packet.active},"elapsed_s":${packet.elapsedSeconds.coerceAtLeast(0L)}}"""
            is ControlPacket.HostScreenshot ->
                """{"save_to_host":${packet.saveToHost},"label":"${escapeJson(packet.label)}"}"""
            is ControlPacket.CursorHighlight ->
                """{"enabled":${packet.enabled},"scale":${formatNum(packet.scale.coerceIn(1f, 4f))},"spotlight":${packet.spotlight},"ripple":${packet.ripple}}"""
            is ControlPacket.KeyboardLayout -> {
                require(isValidXkbLayout(packet.layout)) { "Invalid XKB layout: ${packet.layout}" }
                """{"layout":"${escapeJson(packet.layout.trim())}","available_json":"${escapeJson(packet.availableJson)}"}"""
            }
            is ControlPacket.TextInject ->
                """{"kind":"${escapeJson(packet.kind)}","text":"${escapeJson(packet.text)}"}"""
            is ControlPacket.WindowSnap -> {
                require(packet.direction.lowercase() in VALID_SNAP_DIRS) { "Invalid snap direction: ${packet.direction}" }
                """{"direction":"${escapeJson(packet.direction.lowercase())}"}"""
            }
            is ControlPacket.WebcamConfig ->
                """{"active":${packet.active},"facing":"${escapeJson(packet.facing)}","width":${packet.width.coerceIn(320, 1920)},"height":${packet.height.coerceIn(240, 1080)},"fps":${packet.fps.coerceIn(10, 60)},"preset":"${escapeJson(packet.preset)}"}"""
            is ControlPacket.MicConfig ->
                """{"active":${packet.active},"muted":${packet.muted},"sample_rate":${packet.sampleRate.coerceIn(8000, 48000)},"noise_suppress":${packet.noiseSuppress}}"""
            is ControlPacket.CallAudioRoute -> {
                require(packet.route.lowercase() in VALID_AUDIO_ROUTES) { "Invalid audio route: ${packet.route}" }
                """{"route":"${escapeJson(packet.route.lowercase())}"}"""
            }
            is ControlPacket.DocumentScan ->
                """{"filename":"${escapeJson(sanitizeFilename(packet.filename))}","mime":"${escapeJson(packet.mime)}","pages":${packet.pages.coerceIn(1, 100)},"size_bytes":${packet.sizeBytes.coerceAtLeast(0L)}}"""
            is ControlPacket.OcrPush ->
                """{"text":"${escapeJson(packet.text)}","push_clipboard":${packet.pushClipboard}}"""
            is ControlPacket.AmbientLux ->
                """{"lux":${formatNum(packet.lux.coerceIn(0f, 100_000f))},"auto_brightness":${packet.autoBrightness}}"""
            is ControlPacket.PtyTerminal ->
                """{"op":"${escapeJson(packet.op)}","session_id":"${escapeJson(packet.sessionId)}","data":"${escapeJson(packet.data)}","cols":${packet.cols.coerceIn(20, 320)},"rows":${packet.rows.coerceIn(8, 120)}}"""
            is ControlPacket.SshKeyAction -> {
                require(packet.op.lowercase() in VALID_SSH_OPS) { "Invalid SSH op: ${packet.op}" }
                """{"op":"${escapeJson(packet.op.lowercase())}","label":"${escapeJson(packet.label)}","public_key":"${escapeJson(packet.publicKey)}"}"""
            }
            is ControlPacket.BuildAlert ->
                """{"title":"${escapeJson(packet.title)}","exit_code":${packet.exitCode},"duration_s":${packet.durationSeconds.coerceAtLeast(0L)},"summary":"${escapeJson(packet.summary)}"}"""
            is ControlPacket.GitStatus ->
                """{"repo":"${escapeJson(packet.repo)}","branch":"${escapeJson(packet.branch)}","dirty":${packet.dirty},"ahead":${packet.ahead},"behind":${packet.behind}}"""
            is ControlPacket.DockerControl -> {
                val op = packet.op.lowercase()
                require(op in VALID_DOCKER_OPS) { "Invalid Docker op: $op" }
                if (op != "list" && packet.containerId.isNotBlank()) {
                    require(isValidContainerId(packet.containerId)) { "Invalid container ID: ${packet.containerId}" }
                }
                """{"op":"$op","container_id":"${escapeJson(packet.containerId)}","items_json":"${escapeJson(packet.itemsJson)}"}"""
            }
            is ControlPacket.SystemdControl -> {
                val op = packet.op.lowercase()
                require(op in VALID_SYSTEMD_OPS) { "Invalid systemd op: $op" }
                if (op != "list" && packet.unit.isNotBlank()) {
                    require(isValidServiceUnit(packet.unit)) { "Invalid systemd unit: ${packet.unit}" }
                }
                """{"op":"$op","unit":"${escapeJson(packet.unit)}","user_scope":${packet.userScope},"items_json":"${escapeJson(packet.itemsJson)}"}"""
            }
            is ControlPacket.LogStream ->
                """{"op":"${escapeJson(packet.op)}","unit":"${escapeJson(packet.unit)}","query":"${escapeJson(packet.query)}","line":"${escapeJson(packet.line)}"}"""
            is ControlPacket.PortForward ->
                """{"op":"${escapeJson(packet.op)}","local_port":${packet.localPort.coerceIn(1, 65535)},"remote_port":${packet.remotePort.coerceIn(1, 65535)},"label":"${escapeJson(packet.label)}"}"""
            is ControlPacket.ProcessControl -> {
                val op = packet.op.lowercase()
                require(op in VALID_PROCESS_OPS) { "Invalid process op: $op" }
                """{"op":"$op","pid":${packet.pid.coerceAtLeast(0)},"confirmed":${packet.confirmed},"items_json":"${escapeJson(packet.itemsJson)}"}"""
            }
            is ControlPacket.HealthAlert ->
                """{"kind":"${escapeJson(packet.kind)}","value":${formatNum(packet.value)},"threshold":${formatNum(packet.threshold)},"message":"${escapeJson(packet.message)}"}"""
            is ControlPacket.HostPingGraph ->
                """{"target":"${escapeJson(packet.target)}","rtt_ms":${formatNum(packet.rttMs.coerceAtLeast(0f))},"loss_pct":${formatNum(packet.lossPercent.coerceIn(0f, 100f))}}"""
            is ControlPacket.UptimeHistory ->
                """{"op":"${escapeJson(packet.op)}","entries_json":"${escapeJson(packet.entriesJson)}"}"""
            is ControlPacket.WeeklyReport ->
                """{"hours":${formatNum(packet.extensionHours.coerceAtLeast(0f))},"bytes_mb":${formatNum(packet.transferredMb.coerceAtLeast(0f))},"commands":${packet.commandsRun.coerceAtLeast(0)},"focus_mins":${packet.focusMinutes.coerceAtLeast(0)}}"""
            is ControlPacket.HomeAssistantCmd -> {
                if (packet.entityId.isNotBlank()) {
                    require(isValidHaEntity(packet.entityId)) { "Invalid HA entity: ${packet.entityId}" }
                }
                """{"entity_id":"${escapeJson(packet.entityId)}","service":"${escapeJson(packet.service)}","state":"${escapeJson(packet.state)}","is_plug":${packet.isSmartPlug}}"""
            }
            is ControlPacket.WolRequest -> {
                require(isValidMacAddress(packet.macAddress)) { "Invalid MAC address: ${packet.macAddress}" }
                """{"mac":"${escapeJson(packet.macAddress.uppercase())}","broadcast":"${escapeJson(packet.broadcastIp)}","name":"${escapeJson(packet.deviceName)}"}"""
            }
            is ControlPacket.CalendarAgenda ->
                """{"op":"${escapeJson(packet.op)}","events_json":"${escapeJson(packet.eventsJson)}"}"""
            is ControlPacket.ReminderPush ->
                """{"id":"${escapeJson(packet.id)}","title":"${escapeJson(packet.title)}","due_epoch_ms":${packet.dueEpochMs}}"""
            is ControlPacket.FolderSync -> {
                val safePath = sanitizeRemotePath(packet.relativePath)
                    ?: throw IllegalArgumentException("Invalid sync path traversal: ${packet.relativePath}")
                """{"op":"${escapeJson(packet.op)}","path":"${escapeJson(safePath)}","hash":"${escapeJson(packet.hash)}","modified_ms":${packet.modifiedMs}}"""
            }
            is ControlPacket.PhotoBackup ->
                """{"op":"${escapeJson(packet.op)}","filename":"${escapeJson(sanitizeFilename(packet.filename))}","count":${packet.pendingCount.coerceAtLeast(0)},"enabled":${packet.enabled}}"""
            is ControlPacket.FileSearch ->
                """{"query":"${escapeJson(packet.query)}","scope":"${escapeJson(packet.scope)}","results_json":"${escapeJson(packet.resultsJson)}"}"""
            is ControlPacket.TransferResume ->
                """{"transfer_id":"${escapeJson(packet.transferId)}","filename":"${escapeJson(sanitizeFilename(packet.filename))}","offset":${packet.offsetBytes.coerceAtLeast(0L)},"total":${packet.totalBytes.coerceAtLeast(0L)}}"""
            is ControlPacket.GuestDropUrl -> {
                if (packet.url.isNotBlank()) {
                    require(isAllowedWebUrl(packet.url)) { "Invalid guest drop URL" }
                }
                """{"active":${packet.active},"url":"${escapeJson(packet.url)}","expires_s":${packet.expiresSeconds.coerceAtLeast(0)}}"""
            }
            is ControlPacket.AuditLogSync ->
                """{"op":"${escapeJson(packet.op)}","entries_json":"${escapeJson(packet.entriesJson)}"}"""
            is ControlPacket.AccessProfileSync -> {
                require(isValidRole(packet.role)) { "Invalid role: ${packet.role}" }
                """{"role":"${escapeJson(packet.role.lowercase())}","device_id":"${escapeJson(packet.deviceId)}","guest_mode":${packet.guestMode}}"""
            }
            is ControlPacket.KeyPolicy ->
                """{"rotation_days":${packet.rotationDays.coerceIn(1, 365)},"require_vpn":${packet.requireVpn},"rotate_now":${packet.rotateNow}}"""
            is ControlPacket.PanicLock ->
                """{"reason":"${escapeJson(packet.reason)}","wipe_tokens":${packet.wipeTokens},"mute_audio":${packet.muteAudio},"stop_streams":${packet.stopStreams}}"""
            is ControlPacket.PomodoroSync ->
                """{"phase":"${escapeJson(packet.phase)}","running":${packet.running},"remaining_s":${packet.remainingSeconds.coerceAtLeast(0)},"completed":${packet.completedCycles.coerceAtLeast(0)}}"""
            is ControlPacket.FocusMode ->
                """{"enabled":${packet.enabled},"pause_stream":${packet.pauseStream},"enable_dnd":${packet.enableDnd}}"""
            is ControlPacket.TaskNoteSync ->
                """{"kind":"${escapeJson(packet.kind)}","op":"${escapeJson(packet.op)}","payload_json":"${escapeJson(packet.payloadJson)}"}"""
            is ControlPacket.DndSync ->
                """{"enabled":${packet.enabled},"source":"${escapeJson(packet.source)}"}"""
            is ControlPacket.AppTimeStats ->
                """{"items_json":"${escapeJson(packet.itemsJson)}"}"""
            is ControlPacket.MeetingMode ->
                """{"active":${packet.active},"elapsed_s":${packet.elapsedSeconds.coerceAtLeast(0L)},"mute_mic":${packet.muteMic},"disable_cam":${packet.disableCam}}"""
            else -> return null
        }
        return encodeUtf8Bounded(json, packet::class.simpleName ?: "V17")
    }

    fun decode(type: Byte, payload: ByteArray): ControlPacket? = with(DarkDeskProtocol) {
        val text = String(payload, StandardCharsets.UTF_8)
        val m = parseJsonObject(text) ?: throw IllegalArgumentException("Invalid JSON for 0x${type.toUByte().toString(16)}")
        return when (type) {
            TYPE_WINDOW_SELECT -> ControlPacket.WindowSelect(
                windowId = m["window_id"]?.toString().orEmpty(),
                screenIndex = m["screen_index"].asIntOrNull() ?: 0,
                pip = m["pip"] as? Boolean ?: false,
                title = m["title"]?.toString().orEmpty()
            )
            TYPE_HOST_RECORD -> ControlPacket.HostRecord(
                active = m["active"] as? Boolean ?: false,
                elapsedSeconds = m["elapsed_s"].asLongOrNull() ?: 0L
            )
            TYPE_HOST_SCREENSHOT -> ControlPacket.HostScreenshot(
                saveToHost = m["save_to_host"] as? Boolean ?: true,
                label = m["label"]?.toString().orEmpty()
            )
            TYPE_CURSOR_HIGHLIGHT -> ControlPacket.CursorHighlight(
                enabled = m["enabled"] as? Boolean ?: false,
                scale = m["scale"].asDoubleOrNull()?.toFloat() ?: 1.5f,
                spotlight = m["spotlight"] as? Boolean ?: true,
                ripple = m["ripple"] as? Boolean ?: true
            )
            TYPE_KBD_LAYOUT -> ControlPacket.KeyboardLayout(
                layout = m["layout"]?.toString().orEmpty(),
                availableJson = m["available_json"]?.toString().orEmpty()
            )
            TYPE_TEXT_INJECT -> ControlPacket.TextInject(
                kind = m["kind"]?.toString().orEmpty(),
                text = m["text"]?.toString().orEmpty()
            )
            TYPE_WINDOW_SNAP -> ControlPacket.WindowSnap(
                direction = m["direction"]?.toString().orEmpty()
            )
            TYPE_WEBCAM_CONFIG -> ControlPacket.WebcamConfig(
                active = m["active"] as? Boolean ?: false,
                facing = m["facing"]?.toString().orEmpty().ifBlank { "back" },
                width = m["width"].asIntOrNull() ?: 1280,
                height = m["height"].asIntOrNull() ?: 720,
                fps = m["fps"].asIntOrNull() ?: 30,
                preset = m["preset"]?.toString().orEmpty().ifBlank { "standard" }
            )
            TYPE_MIC_CONFIG -> ControlPacket.MicConfig(
                active = m["active"] as? Boolean ?: false,
                muted = m["muted"] as? Boolean ?: false,
                sampleRate = m["sample_rate"].asIntOrNull() ?: 16000,
                noiseSuppress = m["noise_suppress"] as? Boolean ?: true
            )
            TYPE_CALL_AUDIO_ROUTE -> ControlPacket.CallAudioRoute(
                route = m["route"]?.toString().orEmpty().ifBlank { "host" }
            )
            TYPE_DOC_SCAN -> ControlPacket.DocumentScan(
                filename = m["filename"]?.toString().orEmpty(),
                mime = m["mime"]?.toString().orEmpty(),
                pages = m["pages"].asIntOrNull() ?: 1,
                sizeBytes = m["size_bytes"].asLongOrNull() ?: 0L
            )
            TYPE_OCR_PUSH -> ControlPacket.OcrPush(
                text = m["text"]?.toString().orEmpty(),
                pushClipboard = m["push_clipboard"] as? Boolean ?: true
            )
            TYPE_AMBIENT_LUX -> ControlPacket.AmbientLux(
                lux = m["lux"].asDoubleOrNull()?.toFloat() ?: 0f,
                autoBrightness = m["auto_brightness"] as? Boolean ?: true
            )
            TYPE_PTY_TERMINAL -> ControlPacket.PtyTerminal(
                op = m["op"]?.toString().orEmpty(),
                sessionId = m["session_id"]?.toString().orEmpty(),
                data = m["data"]?.toString().orEmpty(),
                cols = m["cols"].asIntOrNull() ?: 80,
                rows = m["rows"].asIntOrNull() ?: 24
            )
            TYPE_SSH_KEY -> ControlPacket.SshKeyAction(
                op = m["op"]?.toString().orEmpty(),
                label = m["label"]?.toString().orEmpty(),
                publicKey = m["public_key"]?.toString().orEmpty()
            )
            TYPE_BUILD_ALERT -> ControlPacket.BuildAlert(
                title = m["title"]?.toString().orEmpty(),
                exitCode = m["exit_code"].asIntOrNull() ?: 0,
                durationSeconds = m["duration_s"].asLongOrNull() ?: 0L,
                summary = m["summary"]?.toString().orEmpty()
            )
            TYPE_GIT_STATUS -> ControlPacket.GitStatus(
                repo = m["repo"]?.toString().orEmpty(),
                branch = m["branch"]?.toString().orEmpty(),
                dirty = m["dirty"].asIntOrNull() ?: 0,
                ahead = m["ahead"].asIntOrNull() ?: 0,
                behind = m["behind"].asIntOrNull() ?: 0
            )
            TYPE_DOCKER_CONTROL -> ControlPacket.DockerControl(
                op = m["op"]?.toString().orEmpty(),
                containerId = m["container_id"]?.toString().orEmpty(),
                itemsJson = m["items_json"]?.toString().orEmpty()
            )
            TYPE_SYSTEMD_CONTROL -> ControlPacket.SystemdControl(
                op = m["op"]?.toString().orEmpty(),
                unit = m["unit"]?.toString().orEmpty(),
                userScope = m["user_scope"] as? Boolean ?: true,
                itemsJson = m["items_json"]?.toString().orEmpty()
            )
            TYPE_LOG_STREAM -> ControlPacket.LogStream(
                op = m["op"]?.toString().orEmpty(),
                unit = m["unit"]?.toString().orEmpty(),
                query = m["query"]?.toString().orEmpty(),
                line = m["line"]?.toString().orEmpty()
            )
            TYPE_PORT_FORWARD -> ControlPacket.PortForward(
                op = m["op"]?.toString().orEmpty(),
                localPort = m["local_port"].asIntOrNull() ?: 0,
                remotePort = m["remote_port"].asIntOrNull() ?: 0,
                label = m["label"]?.toString().orEmpty()
            )
            TYPE_PROCESS_CONTROL -> ControlPacket.ProcessControl(
                op = m["op"]?.toString().orEmpty(),
                pid = m["pid"].asIntOrNull() ?: 0,
                confirmed = m["confirmed"] as? Boolean ?: false,
                itemsJson = m["items_json"]?.toString().orEmpty()
            )
            TYPE_HEALTH_ALERT -> ControlPacket.HealthAlert(
                kind = m["kind"]?.toString().orEmpty(),
                value = m["value"].asDoubleOrNull()?.toFloat() ?: 0f,
                threshold = m["threshold"].asDoubleOrNull()?.toFloat() ?: 0f,
                message = m["message"]?.toString().orEmpty()
            )
            TYPE_HOST_PING_GRAPH -> ControlPacket.HostPingGraph(
                target = m["target"]?.toString().orEmpty(),
                rttMs = m["rtt_ms"].asDoubleOrNull()?.toFloat() ?: 0f,
                lossPercent = m["loss_pct"].asDoubleOrNull()?.toFloat() ?: 0f
            )
            TYPE_UPTIME_HISTORY -> ControlPacket.UptimeHistory(
                op = m["op"]?.toString().orEmpty(),
                entriesJson = m["entries_json"]?.toString().orEmpty()
            )
            TYPE_WEEKLY_REPORT -> ControlPacket.WeeklyReport(
                extensionHours = m["hours"].asDoubleOrNull()?.toFloat() ?: 0f,
                transferredMb = m["bytes_mb"].asDoubleOrNull()?.toFloat() ?: 0f,
                commandsRun = m["commands"].asIntOrNull() ?: 0,
                focusMinutes = m["focus_mins"].asIntOrNull() ?: 0
            )
            TYPE_HOME_ASSISTANT -> ControlPacket.HomeAssistantCmd(
                entityId = m["entity_id"]?.toString().orEmpty(),
                service = m["service"]?.toString().orEmpty(),
                state = m["state"]?.toString().orEmpty(),
                isSmartPlug = m["is_plug"] as? Boolean ?: false
            )
            TYPE_WOL_REQUEST -> ControlPacket.WolRequest(
                macAddress = m["mac"]?.toString().orEmpty(),
                broadcastIp = m["broadcast"]?.toString().orEmpty().ifBlank { "255.255.255.255" },
                deviceName = m["name"]?.toString().orEmpty()
            )
            TYPE_CALENDAR_AGENDA -> ControlPacket.CalendarAgenda(
                op = m["op"]?.toString().orEmpty(),
                eventsJson = m["events_json"]?.toString().orEmpty()
            )
            TYPE_REMINDER_PUSH -> ControlPacket.ReminderPush(
                id = m["id"]?.toString().orEmpty(),
                title = m["title"]?.toString().orEmpty(),
                dueEpochMs = m["due_epoch_ms"].asLongOrNull() ?: 0L
            )
            TYPE_FOLDER_SYNC -> {
                val safePath = sanitizeRemotePath(m["path"]?.toString().orEmpty())
                    ?: throw IllegalArgumentException("Invalid sync path")
                ControlPacket.FolderSync(
                    op = m["op"]?.toString().orEmpty(),
                    relativePath = safePath,
                    hash = m["hash"]?.toString().orEmpty(),
                    modifiedMs = m["modified_ms"].asLongOrNull() ?: 0L
                )
            }
            TYPE_PHOTO_BACKUP -> ControlPacket.PhotoBackup(
                op = m["op"]?.toString().orEmpty(),
                filename = m["filename"]?.toString().orEmpty(),
                pendingCount = m["count"].asIntOrNull() ?: 0,
                enabled = m["enabled"] as? Boolean ?: false
            )
            TYPE_FILE_SEARCH -> ControlPacket.FileSearch(
                query = m["query"]?.toString().orEmpty(),
                scope = m["scope"]?.toString().orEmpty(),
                resultsJson = m["results_json"]?.toString().orEmpty()
            )
            TYPE_TRANSFER_RESUME -> ControlPacket.TransferResume(
                transferId = m["transfer_id"]?.toString().orEmpty(),
                filename = m["filename"]?.toString().orEmpty(),
                offsetBytes = m["offset"].asLongOrNull() ?: 0L,
                totalBytes = m["total"].asLongOrNull() ?: 0L
            )
            TYPE_GUEST_DROP_URL -> ControlPacket.GuestDropUrl(
                active = m["active"] as? Boolean ?: false,
                url = m["url"]?.toString().orEmpty(),
                expiresSeconds = m["expires_s"].asIntOrNull() ?: 0
            )
            TYPE_AUDIT_LOG -> ControlPacket.AuditLogSync(
                op = m["op"]?.toString().orEmpty(),
                entriesJson = m["entries_json"]?.toString().orEmpty()
            )
            TYPE_ACCESS_PROFILE -> ControlPacket.AccessProfileSync(
                role = m["role"]?.toString().orEmpty().ifBlank { "standard" },
                deviceId = m["device_id"]?.toString().orEmpty(),
                guestMode = m["guest_mode"] as? Boolean ?: false
            )
            TYPE_KEY_POLICY -> ControlPacket.KeyPolicy(
                rotationDays = m["rotation_days"].asIntOrNull() ?: 30,
                requireVpn = m["require_vpn"] as? Boolean ?: false,
                rotateNow = m["rotate_now"] as? Boolean ?: false
            )
            TYPE_PANIC_LOCK -> ControlPacket.PanicLock(
                reason = m["reason"]?.toString().orEmpty(),
                wipeTokens = m["wipe_tokens"] as? Boolean ?: true,
                muteAudio = m["mute_audio"] as? Boolean ?: true,
                stopStreams = m["stop_streams"] as? Boolean ?: true
            )
            TYPE_POMODORO_SYNC -> ControlPacket.PomodoroSync(
                phase = m["phase"]?.toString().orEmpty().ifBlank { "focus" },
                running = m["running"] as? Boolean ?: false,
                remainingSeconds = m["remaining_s"].asIntOrNull() ?: 1500,
                completedCycles = m["completed"].asIntOrNull() ?: 0
            )
            TYPE_FOCUS_MODE -> ControlPacket.FocusMode(
                enabled = m["enabled"] as? Boolean ?: false,
                pauseStream = m["pause_stream"] as? Boolean ?: true,
                enableDnd = m["enable_dnd"] as? Boolean ?: true
            )
            TYPE_TASK_NOTE_SYNC -> ControlPacket.TaskNoteSync(
                kind = m["kind"]?.toString().orEmpty(),
                op = m["op"]?.toString().orEmpty(),
                payloadJson = m["payload_json"]?.toString().orEmpty()
            )
            TYPE_DND_SYNC -> ControlPacket.DndSync(
                enabled = m["enabled"] as? Boolean ?: false,
                source = m["source"]?.toString().orEmpty()
            )
            TYPE_APP_TIME_STATS -> ControlPacket.AppTimeStats(
                itemsJson = m["items_json"]?.toString().orEmpty()
            )
            TYPE_MEETING_MODE -> ControlPacket.MeetingMode(
                active = m["active"] as? Boolean ?: false,
                elapsedSeconds = m["elapsed_s"].asLongOrNull() ?: 0L,
                muteMic = m["mute_mic"] as? Boolean ?: true,
                disableCam = m["disable_cam"] as? Boolean ?: true
            )
            else -> null
        }
    }

    fun selfTestSamples(): List<ControlPacket> = listOf(
        ControlPacket.WindowSelect("win_1", 1, false, "Code"),
        ControlPacket.HostRecord(true, 12L),
        ControlPacket.HostScreenshot(true, "screen_01"),
        ControlPacket.CursorHighlight(true, 2.0f, true, true),
        ControlPacket.KeyboardLayout("us", """["us","in","de"]"""),
        ControlPacket.TextInject("voice", "hello linux"),
        ControlPacket.WindowSnap("left"),
        ControlPacket.WebcamConfig(true, "back", 1280, 720, 30, "overhead"),
        ControlPacket.MicConfig(true, false, 16000, true),
        ControlPacket.CallAudioRoute("speaker"),
        ControlPacket.DocumentScan("scan_01.pdf", "application/pdf", 2, 148000L),
        ControlPacket.OcrPush("Extracted text", true),
        ControlPacket.AmbientLux(245.5f, true),
        ControlPacket.PtyTerminal("input", "pts0", "ls -la\n", 80, 24),
        ControlPacket.SshKeyAction("list", "laptop", ""),
        ControlPacket.BuildAlert("gradle", 0, 42L, "ok"),
        ControlPacket.GitStatus("DarkDesk", "main", 2, 1, 0),
        ControlPacket.DockerControl("restart", "postgres_dev", "[]"),
        ControlPacket.SystemdControl("toggle", "nginx.service", false, "[]"),
        ControlPacket.LogStream("tail", "darkdesk.service", "TLS", "connected"),
        ControlPacket.PortForward("open", 8080, 3000, "web"),
        ControlPacket.ProcessControl("list", 0, false, "[]"),
        ControlPacket.HealthAlert("cpu_temp", 92.5f, 90.0f, "High temp"),
        ControlPacket.HostPingGraph("1.1.1.1", 12.4f, 0.0f),
        ControlPacket.UptimeHistory("list", "[]"),
        ControlPacket.WeeklyReport(14.5f, 820.2f, 64, 310),
        ControlPacket.HomeAssistantCmd("switch.desk_charger", "turn_off", "off", true),
        ControlPacket.WolRequest("AA:BB:CC:DD:EE:FF", "192.168.1.255", "Workstation"),
        ControlPacket.CalendarAgenda("list", "[]"),
        ControlPacket.ReminderPush("r1", "Standup", 1735000000000L),
        ControlPacket.FolderSync("delta", "/Notes/todo.md", "abc123", 1735000000000L),
        ControlPacket.PhotoBackup("status", "IMG_001.jpg", 3, true),
        ControlPacket.FileSearch("report", "both", "[]"),
        ControlPacket.TransferResume("tx_1", "archive.zip", 1024L, 4096L),
        ControlPacket.GuestDropUrl(true, "https://192.168.1.10:5905/drop/abc", 300),
        ControlPacket.AuditLogSync("sync", "[]"),
        ControlPacket.AccessProfileSync("standard", "dev_1", false),
        ControlPacket.KeyPolicy(30, true, false),
        ControlPacket.PanicLock("manual", true, true, true),
        ControlPacket.PomodoroSync("focus", true, 1450, 2),
        ControlPacket.FocusMode(true, true, true),
        ControlPacket.TaskNoteSync("task", "sync", "[]"),
        ControlPacket.DndSync(true, "android"),
        ControlPacket.AppTimeStats("[]"),
        ControlPacket.MeetingMode(true, 95L, true, true)
    )
}
