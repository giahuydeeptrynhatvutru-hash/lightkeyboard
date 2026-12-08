package com.example

import android.annotation.TargetApi
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

@TargetApi(Build.VERSION_CODES.N)
class KeyboardQuickTileService : TileService() {

    companion object {
        fun requestTileUpdate(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            try {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, KeyboardQuickTileService::class.java)
                )
            } catch (_: Throwable) {
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileVisual()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileVisual()
    }

    override fun onClick() {
        super.onClick()
        val currentlyPinned = KeyboardPrefs.isKeyboardPinned(this)
        if (currentlyPinned) {
            KeyboardPrefs.setKeyboardPinned(this, false)
            KeyboardService.cancelPendingPinnedShow()
            KeyboardService.activeInstance?.requestHideSelf(0)
            PinnedKeyboardOverlayService.hideOverlay(this)
            syncTileVisual()
            return
        }

        // Always turn Pin ON directly when activating the Quick Settings tile
        KeyboardPrefs.setKeyboardPinned(this, true)
        syncTileVisual()

        val intent = Intent(this, QuickShowImeActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(QuickShowImeActivity.EXTRA_PIN_MODE_LAUNCH, true)
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this,
                    102,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Throwable) {
            try {
                startActivity(intent)
            } catch (_: Throwable) {
            }
        }
    }

    private fun syncTileVisual() {
        val tile = qsTile ?: return
        val pinned = KeyboardPrefs.isKeyboardPinned(this)
        tile.label = getString(R.string.qs_tile_keyboard)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_keyboard)
        tile.state = if (pinned) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (pinned) "Đang ghim" else "Ghim bàn phím"
        }
        try {
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }
}
