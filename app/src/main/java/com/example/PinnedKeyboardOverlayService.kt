package com.example

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout

/**
 * Always-on-top pinned overlay service hosting the 100% full [LightKeyboardEngine]
 * so pinning the keyboard keeps the complete LightKeyboard on screen until explicitly unpinned.
 */
class PinnedKeyboardOverlayService : Service() {

    companion object {
        const val ACTION_SHOW = "com.example.action.SHOW_PINNED_KEYBOARD"
        const val ACTION_HIDE = "com.example.action.HIDE_PINNED_KEYBOARD"
        const val ACTION_REFRESH = "com.example.action.REFRESH_PINNED_KEYBOARD"

        @Volatile
        var isShowing: Boolean = false
            private set

        @Volatile
        var isImeCurrentlyVisible: Boolean = false
            private set

        @Volatile
        private var activeInstance: PinnedKeyboardOverlayService? = null

        fun setTemporarilyHiddenForPick(@Suppress("UNUSED_PARAMETER") context: Context, hidden: Boolean) {
            val svc = activeInstance ?: return
            svc.overlayRoot?.visibility = if (hidden) View.GONE else View.VISIBLE
        }

        fun canDrawOverlays(context: Context): Boolean {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        }

        fun setImeActive(context: Context, active: Boolean) {
            isImeCurrentlyVisible = active
            if (!KeyboardPrefs.isKeyboardPinned(context)) {
                if (isShowing) {
                    hideOverlayTemporarily(context)
                }
                return
            }
            if (active) {
                hideOverlayTemporarily(context)
            } else if (canDrawOverlays(context)) {
                startServiceAction(context, ACTION_SHOW)
            }
        }

        fun refreshIfShowing(context: Context) {
            if (!KeyboardPrefs.isKeyboardPinned(context) || isImeCurrentlyVisible) return
            if (!canDrawOverlays(context)) return
            startServiceAction(context, ACTION_REFRESH)
        }

        fun showOverlay(context: Context) {
            if (!canDrawOverlays(context)) {
                val intent = Intent(context, OverlayPermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(OverlayPermissionActivity.EXTRA_ACTION, OverlayPermissionActivity.ACTION_SHOW_PINNED)
                }
                context.startActivity(intent)
                return
            }
            KeyboardPrefs.setKeyboardPinned(context, true)
            KeyboardQuickTileService.requestTileUpdate(context)
            if (!isImeCurrentlyVisible) {
                startServiceAction(context, ACTION_SHOW)
            }
        }

        fun hideOverlay(context: Context) {
            KeyboardPrefs.setKeyboardPinned(context, false)
            KeyboardQuickTileService.requestTileUpdate(context)
            hideOverlayTemporarily(context)
        }

        fun togglePin(context: Context) {
            if (KeyboardPrefs.isKeyboardPinned(context) || isShowing) {
                hideOverlay(context)
            } else {
                showOverlay(context)
            }
        }

        private fun hideOverlayTemporarily(context: Context) {
            try {
                context.stopService(Intent(context, PinnedKeyboardOverlayService::class.java))
            } catch (_: Throwable) {
            }
            isShowing = false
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

    private var windowManager: WindowManager? = null
    private var overlayRoot: FrameLayout? = null
    private var overlayLp: WindowManager.LayoutParams? = null
    internal var engine: LightKeyboardEngine? = null
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlayView()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                if (!canDrawOverlays(this) || !KeyboardPrefs.isKeyboardPinned(this) || isImeCurrentlyVisible) {
                    removeOverlayView()
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (overlayRoot != null && engine != null) {
                    engine?.onStartInputView(null, false)
                } else {
                    ensureOverlayShown()
                }
            }
            ACTION_SHOW, null -> {
                if (!canDrawOverlays(this) || !KeyboardPrefs.isKeyboardPinned(this) || isImeCurrentlyVisible) {
                    removeOverlayView()
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureOverlayShown()
            }
        }
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        removeOverlayView()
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
                override fun recreateRootView(newRoot: View) {
                    replaceOverlayContent(newRoot)
                }
            }
        ).also {
            it.initialize()
            engine = it
        }
    }

    private fun ensureOverlayShown() {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager).also {
            windowManager = it
        }
        if (overlayRoot != null) {
            removeOverlayView()
        }

        val kbEngine = ensureEngine()
        val hostFrame = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val engineView = kbEngine.buildInputView()
        hostFrame.addView(engineView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))
        kbEngine.onStartInputView(null, false)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 0
        }

        try {
            wm.addView(hostFrame, lp)
            overlayRoot = hostFrame
            overlayLp = lp
            isShowing = true
            KeyboardQuickTileService.requestTileUpdate(this)
        } catch (_: Throwable) {
            overlayRoot = null
            overlayLp = null
            isShowing = false
        }
    }

    private fun replaceOverlayContent(newRoot: View) {
        val hostFrame = overlayRoot ?: return
        hostFrame.removeAllViews()
        hostFrame.addView(newRoot, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))
    }

    private fun removeOverlayView() {
        val view = overlayRoot
        overlayRoot = null
        overlayLp = null
        if (view != null) {
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        isShowing = false
        KeyboardQuickTileService.requestTileUpdate(this)
    }
}
