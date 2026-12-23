package com.example

import com.example.data.MacroActionType
import com.example.data.NotificationDeckCodec
import com.example.data.NotificationDeckConfig
import com.example.data.NotificationDeckLiveState
import com.example.data.ShadeActionCatalog
import com.example.data.ShadeButtonShape
import com.example.data.ShadeGridLayout
import com.example.data.ShadeLockGuard
import com.example.data.ShadeLockMode
import com.example.data.ShadeLockScreenPolicy
import com.example.data.ShadePreset
import com.example.data.ShadeStatMetric
import com.example.data.ShadeTapDecision
import com.example.data.ShadeTintMode
import com.example.data.UnifiedMacro
import com.example.network.DarkDeskProtocol
import com.example.services.NotificationShadeRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Level 7 automated verification suite for DarkDesk v2.0 Customizable Notification Shade Control Deck.
 */
class NotificationDeckVerificationTest {

    @Test
    fun `pending intent request codes are strictly unique across all slots and footer controls`() {
        val codes = mutableSetOf<Int>()
        for (i in 0 until 8) {
            assertTrue("Expanded slot $i collided", codes.add(NotificationShadeRenderer.requestCodeForSlot(isCollapsed = false, index = i)))
        }
        for (i in 0 until 3) {
            assertTrue("Collapsed slot $i collided", codes.add(NotificationShadeRenderer.requestCodeForSlot(isCollapsed = true, index = i)))
        }
        assertTrue(codes.add(NotificationShadeRenderer.REQ_OPEN_APP))
        assertTrue(codes.add(NotificationShadeRenderer.REQ_TOGGLE_LOCK))
        assertTrue(codes.add(NotificationShadeRenderer.REQ_REFRESH))
        assertTrue(codes.add(NotificationShadeRenderer.REQ_CYCLE_HOST))
        assertEquals(15, codes.size)
    }

    @Test
    fun `lock screen policies redact sensitive buttons, switch to stats only, or hide deck`() {
        val shutdown = ShadeActionCatalog.resolve("shutdown_pc")
        val play = ShadeActionCatalog.resolve("play_pause")

        val fullCfg = NotificationDeckConfig(lockScreenPolicy = ShadeLockScreenPolicy.SHOW_FULL)
        assertFalse(ShadeLockGuard.isActionRestrictedOnLockScreen(fullCfg, isKeyguardLocked = true, action = shutdown))
        assertFalse(ShadeLockGuard.shouldHideEntireDeck(fullCfg, isKeyguardLocked = true))

        val hideSensitive = NotificationDeckConfig(lockScreenPolicy = ShadeLockScreenPolicy.HIDE_SENSITIVE)
        assertTrue(ShadeLockGuard.isActionRestrictedOnLockScreen(hideSensitive, isKeyguardLocked = true, action = shutdown))
        assertFalse(ShadeLockGuard.isActionRestrictedOnLockScreen(hideSensitive, isKeyguardLocked = true, action = play))
        assertFalse(ShadeLockGuard.isActionRestrictedOnLockScreen(hideSensitive, isKeyguardLocked = false, action = shutdown))

        val statsOnly = NotificationDeckConfig(lockScreenPolicy = ShadeLockScreenPolicy.STATS_ONLY)
        assertTrue(ShadeLockGuard.isStatsOnlyMode(statsOnly, isKeyguardLocked = true))
        assertTrue(ShadeLockGuard.isActionRestrictedOnLockScreen(statsOnly, isKeyguardLocked = true, action = play))

        val hidden = NotificationDeckConfig(lockScreenPolicy = ShadeLockScreenPolicy.HIDDEN)
        assertTrue(ShadeLockGuard.shouldHideEntireDeck(hidden, isKeyguardLocked = true))
        assertFalse(ShadeLockGuard.shouldHideEntireDeck(hidden, isKeyguardLocked = false))
    }

    @Test
    fun `two-tap guard arms for 3 seconds and allows second tap within window`() {
        val cfg = NotificationDeckConfig(lockMode = ShadeLockMode.TWO_TAP, isShadeLocked = true)
        val mute = ShadeActionCatalog.resolve("mute_audio")
        val t0 = 10_000L

        assertEquals(
            ShadeTapDecision.ARM_2TAP,
            ShadeLockGuard.evaluateTap(cfg, mute, isKeyguardLocked = false, slotKey = "e_1", armedSlotKey = null, armedAtMs = 0L, nowMs = t0)
        )
        assertEquals(
            ShadeTapDecision.ALLOW_DIRECT,
            ShadeLockGuard.evaluateTap(cfg, mute, isKeyguardLocked = false, slotKey = "e_1", armedSlotKey = "e_1", armedAtMs = t0, nowMs = t0 + 1_500L)
        )
        assertEquals(
            ShadeTapDecision.ARM_2TAP,
            ShadeLockGuard.evaluateTap(cfg, mute, isKeyguardLocked = false, slotKey = "e_1", armedSlotKey = "e_1", armedAtMs = t0, nowMs = t0 + 3_500L)
        )
    }

    @Test
    fun `biometric mode gates sensitive actions even when unlocked and respects auto-lock timer`() {
        val cfg = NotificationDeckConfig(
            lockMode = ShadeLockMode.BIOMETRIC,
            isShadeLocked = false,
            autoLockMinutes = 5,
            lastUnlockedAtMs = 1_000L
        )
        val panic = ShadeActionCatalog.resolve("panic_lock")
        val play = ShadeActionCatalog.resolve("play_pause")

        assertEquals(
            ShadeTapDecision.REQUIRE_BIOMETRIC,
            ShadeLockGuard.evaluateTap(cfg, panic, isKeyguardLocked = false, slotKey = "e_0", armedSlotKey = null, armedAtMs = 0L, nowMs = 2_000L)
        )
        assertEquals(
            ShadeTapDecision.ALLOW_DIRECT,
            ShadeLockGuard.evaluateTap(cfg, play, isKeyguardLocked = false, slotKey = "e_1", armedSlotKey = null, armedAtMs = 0L, nowMs = 2_000L)
        )
        // After 5m auto-lock window elapses, even non-sensitive actions require biometric auth
        assertEquals(
            ShadeTapDecision.REQUIRE_BIOMETRIC,
            ShadeLockGuard.evaluateTap(cfg, play, isKeyguardLocked = false, slotKey = "e_1", armedSlotKey = null, armedAtMs = 0L, nowMs = 1_000L + 6 * 60_000L)
        )
    }

    @Test
    fun `codec round-trips full deck configuration and presets cleanly`() {
        val preset = ShadePreset.STREAMER
        val original = NotificationDeckConfig(
            enabled = true,
            persistent = false,
            autoShowOnConnect = true,
            collapsedCount = 2,
            gridLayout = ShadeGridLayout.GRID_2X4,
            showLabels = false,
            buttonShape = ShadeButtonShape.PILL,
            tintMode = ShadeTintMode.APP_ACCENT,
            showStatsRow = true,
            statMetrics = listOf(ShadeStatMetric.CPU, ShadeStatMetric.GPU, ShadeStatMetric.NET_SPEED, ShadeStatMetric.PING),
            refreshIntervalSec = 5,
            lockMode = ShadeLockMode.BIOMETRIC,
            lockScreenPolicy = ShadeLockScreenPolicy.STATS_ONLY,
            autoLockMinutes = 1,
            isShadeLocked = true,
            lastUnlockedAtMs = 99_999L,
            collapsedSlots = preset.collapsedSlots,
            expandedSlots = preset.expandedSlots,
            activePresetId = preset.id
        )
        val encoded = NotificationDeckCodec.encode(original)
        val decoded = NotificationDeckCodec.decode(encoded)
        assertEquals(original, decoded)
        assertEquals(8, decoded.effectiveExpandedSlots().size)
        assertEquals(2, decoded.effectiveCollapsedSlots().size)
    }

    @Test
    fun `catalog maps built-in actions and synced v19 macros to valid opcodes`() {
        val expectedOpcodes = setOf(
            DarkDeskProtocol.TYPE_KEY,
            DarkDeskProtocol.TYPE_CLIPBOARD,
            DarkDeskProtocol.TYPE_MEDIA_COMMAND,
            DarkDeskProtocol.TYPE_ACTION_TRIGGER,
            DarkDeskProtocol.TYPE_DESKTOP_LOCK,
            DarkDeskProtocol.TYPE_HOST_RECORD,
            DarkDeskProtocol.TYPE_HOST_SCREENSHOT,
            DarkDeskProtocol.TYPE_PANIC_LOCK,
            DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE
        )
        ShadeActionCatalog.BUILT_IN.forEach { spec ->
            assertTrue("Unexpected opcode for ${spec.id}", spec.opcodeByte in expectedOpcodes)
            assertNotNull(NotificationShadeRenderer.iconResForKey(spec.iconKey))
        }

        val hostCmdMacro = UnifiedMacro(
            id = "m_deploy",
            label = "Deploy API",
            type = MacroActionType.HOST_COMMAND,
            command = "deploy.sh",
            colorHex = "#10B981"
        )
        val resolved = ShadeActionCatalog.resolve("${ShadeActionCatalog.MACRO_PREFIX}m_deploy", listOf(hostCmdMacro))
        assertTrue(resolved.isMacroRef)
        assertEquals(DarkDeskProtocol.TYPE_MACRO_COMMAND_EXECUTE, resolved.opcodeByte)
        assertTrue(resolved.isSensitive)
    }

    @Test
    fun `live state formats all telemetry metrics accurately`() {
        val live = NotificationDeckLiveState(
            isConnected = true,
            hostName = "Kali-PC",
            cpuPercent = 24,
            cpuTempC = 61,
            ramPercent = 58,
            gpuPercent = 37,
            hostBatteryPercent = 82,
            netDownKbps = 2048,
            pingMs = 3,
            mediaTrack = "Synthwave Mix"
        )
        assertEquals("CPU 24%", live.formatStat(ShadeStatMetric.CPU))
        assertEquals("61°C", live.formatStat(ShadeStatMetric.CPU_TEMP))
        assertEquals("RAM 58%", live.formatStat(ShadeStatMetric.RAM))
        assertEquals("GPU 37%", live.formatStat(ShadeStatMetric.GPU))
        assertEquals("BAT 82%", live.formatStat(ShadeStatMetric.HOST_BATTERY))
        assertEquals("2.0 MB/s", live.formatStat(ShadeStatMetric.NET_SPEED))
        assertEquals("3 ms", live.formatStat(ShadeStatMetric.PING))
        assertEquals("Synthwave Mix", live.formatStat(ShadeStatMetric.MEDIA_TRACK))
    }

    @Test
    fun `v20 branding preserves protocol v19 wire compatibility`() {
        assertEquals("DarkDesk v2.0", AppVersion.APP_FULL_TITLE)
        assertEquals("v2.0", AppVersion.APP_VERSION)
        assertEquals("2.0.0", AppVersion.CLIENT_VERSION_NUMBER)
        assertEquals("1.9", AppVersion.PROTOCOL_VERSION)
    }
}
