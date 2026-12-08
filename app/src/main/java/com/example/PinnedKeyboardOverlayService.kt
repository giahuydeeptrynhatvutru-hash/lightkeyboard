package com.example

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

/**
 * Legacy/foreground service wrapper around [PinnedKeyboardOverlayHost] so callers and tests
 * have a consistent API while overlay windows attach directly via live service WindowManagers.
 */
class PinnedKeyboardOverlayService : Service() {

    companion object {
        const val ACTION_SHOW = "com.example.action.SHOW_PINNED_KEYBOARD"
        const val ACTION_HIDE = "com.example.action.HIDE_PINNED_KEYBOARD"
        const val ACTION_REFRESH = "com.example.action.REFRESH_PINNED_KEYBOARD"

        val isShowing: Boolean
            get() = PinnedKeyboardOverlayHost.isShowing

        @Volatile
        var isImeCurrentlyVisible: Boolean = false
            private set

        @Volatile
        private var activeInstance: PinnedKeyboardOverlayService? = null

        fun activeServiceInstance(): PinnedKeyboardOverlayService? = activeInstance

        fun setTemporarilyHiddenForPick(@Suppress("UNUSED_PARAMETER") context: Context, hidden: Boolean) {
            PinnedKeyboardOverlayHost.setTemporarilyHidden(hidden)
        }

        fun canDrawOverlays(context: Context): Boolean {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        }

        fun markImeInactiveOnly() {
            isImeCurrentlyVisible = false
        }

        fun setImeActive(context: Context, active: Boolean) {
            isImeCurrentlyVisible = active
            if (!KeyboardPrefs.isKeyboardPinned(context)) {
                if (PinnedKeyboardOverlayHost.isActiveWindowAttached()) {
                    PinnedKeyboardOverlayHost.hide(context)
                }
                return
            }
            if (active) {
                PinnedKeyboardOverlayHost.hide(context)
            } else {
                if (!PinnedKeyboardOverlayHost.show(context) && canDrawOverlays(context)) {
                    startServiceAction(context, ACTION_SHOW)
                }
            }
        }

        fun refreshIfShowing(context: Context) {
            if (!KeyboardPrefs.isKeyboardPinned(context) || isImeCurrentlyVisible) return
            PinnedKeyboardOverlayHost.refreshIfShowing(context)
        }

        fun showOverlay(context: Context) {
            KeyboardPrefs.setKeyboardPinned(context, true)
            KeyboardQuickTileService.requestTileUpdate(context)
            if (isImeCurrentlyVisible) return
            if (!PinnedKeyboardOverlayHost.show(context)) {
                if (!canDrawOverlays(context)) {
                    val intent = Intent(context, OverlayPermissionActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        putExtra(OverlayPermissionActivity.EXTRA_ACTION, OverlayPermissionActivity.ACTION_SHOW_PINNED)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Throwable) {
                    }
                } else {
                    startServiceAction(context, ACTION_SHOW)
                }
            }
        }

        fun hideOverlay(context: Context) {
            KeyboardPrefs.setKeyboardPinned(context, false)
            KeyboardQuickTileService.requestTileUpdate(context)
            PinnedKeyboardOverlayHost.hide(context)
            stopServiceQuietly(context)
        }

        fun togglePin(context: Context) {
            if (KeyboardPrefs.isKeyboardPinned(context) || isShowing) {
                hideOverlay(context)
            } else {
                showOverlay(context)
            }
        }

        private fun stopServiceQuietly(context: Context) {
            try {
                context.stopService(Intent(context, PinnedKeyboardOverlayService::class.java))
            } catch (_: Throwable) {
            }
        }

        private fun startServiceAction(context: Context, action: String) {
            try {
                val intent = Intent(context, PinnedKeyboardOverlayService::class.java).apply {
                    this.action = action
                }
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }

    internal var engine: LightKeyboardEngine? = null
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                PinnedKeyboardOverlayHost.hide(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                if (!KeyboardPrefs.isKeyboardPinned(this) || isImeCurrentlyVisible) {
                    PinnedKeyboardOverlayHost.hide(this)
                    stopSelf()
                    return START_NOT_STICKY
                }
                PinnedKeyboardOverlayHost.refreshIfShowing(this)
            }
            ACTION_SHOW, null -> {
                if (!KeyboardPrefs.isKeyboardPinned(this) || isImeCurrentlyVisible) {
                    PinnedKeyboardOverlayHost.hide(this)
                    stopSelf()
                    return START_NOT_STICKY
                }
                PinnedKeyboardOverlayHost.show(this)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        PinnedKeyboardOverlayHost.onHostDestroyed("service")
        if (activeInstance === this) {
            activeInstance = null
        }
        engine?.destroy()
        engine = null
        super.onDestroy()
    }

    private fun ensureEngine(): LightKeyboardEngine {
        return engine ?: LightKeyboardEngine(
            context = this,
            bridge = object : LightKeyboardEngine.HostBridge {
                override val isOverlayMode: Boolean = true
                override fun currentInputConnection(): InputConnection? = null
                override fun currentEditorInfo(): EditorInfo? = null
                override fun sendDownUpKey(keyCode: Int) = Unit
                override fun recreateRootView(newRoot: View) = Unit
            }
        ).also {
            it.initialize()
            engine = it
        }
    }
}
