package com.example.services

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.AppVersion
import com.example.MainActivity
import com.example.R
import com.example.data.DarkDeskDataStore
import com.example.data.MacroExecutionState
import com.example.data.MacroRunPhase
import com.example.data.UnifiedMacro
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * In-process bridge allowing Quick Settings tiles and the floating deck overlay to execute
 * macros and read live host status cleanly without binding heavy services on tile idle.
 */
object QsTileBridge {
    @Volatile var isHostConnected: () -> Boolean = { false }
    @Volatile var executionStateFor: (String) -> MacroExecutionState? = { null }
    @Volatile var onExecuteMacro: ((macro: UnifiedMacro, confirmed: Boolean, sourceSurface: String) -> Unit)? = null
}

object QsTileHelper {

    fun tileClassForSlot(slot: Int): Class<out TileService> = when (slot) {
        1 -> DarkDeskQsTile1::class.java
        2 -> DarkDeskQsTile2::class.java
        3 -> DarkDeskQsTile3::class.java
        4 -> DarkDeskQsTile4::class.java
        else -> DarkDeskQuickPickerTile::class.java
    }

    fun requestRefreshAll(context: Context) {
        val classes = listOf(
            DarkDeskQsTile1::class.java,
            DarkDeskQsTile2::class.java,
            DarkDeskQsTile3::class.java,
            DarkDeskQsTile4::class.java,
            DarkDeskQuickPickerTile::class.java
        )
        classes.forEach { cls ->
            runCatching {
                TileService.requestListeningState(context.applicationContext, ComponentName(context, cls))
            }
        }
    }

    /**
     * Triggers the native Android 13+ (API 33+) "Add Tile" sheet so users can pin a DarkDesk
     * tile to their Quick Settings shade in one tap.
     */
    fun requestAddToShade(
        context: Context,
        slot: Int,
        label: String,
        onResult: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResult("Add tile manually in Quick Settings")
            return
        }
        val statusBar = context.getSystemService(StatusBarManager::class.java)
        if (statusBar == null) {
            onResult("Quick Settings unavailable")
            return
        }
        val component = ComponentName(context, tileClassForSlot(slot))
        val icon = Icon.createWithResource(context, R.drawable.ic_darkdesk_notification)
        runCatching {
            statusBar.requestAddTileService(
                component,
                label.ifBlank { if (slot in 1..4) "DarkDesk $slot" else "DarkDesk Deck" },
                icon,
                context.mainExecutor
            ) { code ->
                val message = when (code) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added to Shade"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Already in Shade"
                    else -> "Cancelled"
                }
                onResult(message)
            }
        }.onFailure {
            onResult("Unable to open Shade prompt")
        }
    }

    fun launchActivityCompat(service: TileService, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                service,
                intent.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching { service.startActivityAndCollapse(pi) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { service.startActivityAndCollapse(intent) }
        }
    }
}

abstract class BaseDarkDeskQsTileService(private val slot: Int) : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope?.cancel()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope ->
            scope.launch { refreshTileState() }
        }
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            val macro = DarkDeskDataStore(applicationContext).unifiedMacrosFlow.first()
                .firstOrNull { it.qsSlot == slot }
            if (macro == null) {
                val openApp = Intent(this@BaseDarkDeskQsTileService, MainActivity::class.java)
                QsTileHelper.launchActivityCompat(this@BaseDarkDeskQsTileService, openApp)
                return@launch
            }
            if (macro.requireConfirm || QsTileBridge.onExecuteMacro == null) {
                val overlayIntent = Intent(this@BaseDarkDeskQsTileService, TransparentOverlayActivity::class.java)
                    .putExtra(TransparentOverlayActivity.EXTRA_CONFIRM_MACRO_ID, macro.id)
                QsTileHelper.launchActivityCompat(this@BaseDarkDeskQsTileService, overlayIntent)
                return@launch
            }
            updateTileDisplay(macro, isOnline = QsTileBridge.isHostConnected(), runningOverride = true)
            QsTileBridge.onExecuteMacro?.invoke(macro, false, "qs_tile")
            refreshTileState()
        }
    }

    private suspend fun refreshTileState() {
        val macro = runCatching {
            DarkDeskDataStore(applicationContext).unifiedMacrosFlow.first()
                .firstOrNull { it.qsSlot == slot }
        }.getOrNull()
        updateTileDisplay(macro, isOnline = QsTileBridge.isHostConnected(), runningOverride = false)
    }

    private fun updateTileDisplay(
        macro: UnifiedMacro?,
        isOnline: Boolean,
        runningOverride: Boolean
    ) {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_darkdesk_notification)
        if (macro == null) {
            tile.label = "DarkDesk $slot"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Unassigned"
            }
            tile.state = Tile.STATE_INACTIVE
        } else {
            val exec = QsTileBridge.executionStateFor(macro.id)
            tile.label = macro.label
            val subtitle = when {
                runningOverride || exec?.phase == MacroRunPhase.RUNNING -> "Running..."
                exec?.phase == MacroRunPhase.SUCCESS -> "Done · ${exec.exitCode ?: 0}"
                exec?.phase == MacroRunPhase.ERROR -> "Failed"
                exec?.phase == MacroRunPhase.PENDING_APPROVAL -> "Pending"
                !isOnline -> "Offline"
                else -> macro.type.badgeLabel
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = subtitle
            }
            tile.state = when {
                runningOverride || exec?.phase == MacroRunPhase.RUNNING -> Tile.STATE_INACTIVE
                isOnline -> Tile.STATE_ACTIVE
                else -> Tile.STATE_UNAVAILABLE
            }
        }
        runCatching { tile.updateTile() }
    }
}

class DarkDeskQsTile1 : BaseDarkDeskQsTileService(slot = 1)
class DarkDeskQsTile2 : BaseDarkDeskQsTileService(slot = 2)
class DarkDeskQsTile3 : BaseDarkDeskQsTileService(slot = 3)
class DarkDeskQsTile4 : BaseDarkDeskQsTileService(slot = 4)

/**
 * 5th Quick Settings tile ("DarkDesk Deck") opening the translucent floating macro overlay over any app.
 */
class DarkDeskQuickPickerTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.label = "DarkDesk Deck"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_darkdesk_notification)
        val online = QsTileBridge.isHostConnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (online) AppVersion.APP_VERSION else "Offline"
        }
        tile.state = if (online) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        runCatching { tile.updateTile() }
    }

    override fun onClick() {
        super.onClick()
        val overlay = Intent(this, TransparentOverlayActivity::class.java)
        QsTileHelper.launchActivityCompat(this, overlay)
    }
}
