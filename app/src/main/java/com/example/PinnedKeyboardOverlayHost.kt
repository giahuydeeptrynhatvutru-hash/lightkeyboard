package com.example

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout

/**
 * Direct WindowManager host for the pinned full keyboard overlay.
 * Prefers attaching through an already-live service context ([TouchCopyAccessibilityService]
 * with TYPE_ACCESSIBILITY_OVERLAY or [KeyboardService] with TYPE_APPLICATION_OVERLAY) so
 * background Android 12+ / HyperOS service-start restrictions never block re-showing the
 * pinned keyboard after Touch-to-Copy scanning completes.
 */
object PinnedKeyboardOverlayHost {

    @Volatile
    var isShowing: Boolean = false
        private set

    @Volatile
    var isTemporarilyHidden: Boolean = false
        private set

    private var activeWindowManager: WindowManager? = null
    private var activeRoot: FrameLayout? = null
    internal var activeEngine: LightKeyboardEngine? = null
        private set
    private var activeHostTag: String = ""

    fun isActiveWindowAttached(): Boolean = activeRoot != null

    fun setTemporarilyHidden(hidden: Boolean) {
        isTemporarilyHidden = hidden
        val root = activeRoot ?: return
        root.visibility = if (hidden) View.GONE else View.VISIBLE
        isShowing = !hidden
    }

    fun refreshIfShowing(context: Context) {
        if (!KeyboardPrefs.isKeyboardPinned(context)) return
        if (activeRoot != null && activeEngine != null) {
            activeEngine?.onStartInputView(null, false)
        }
    }

    fun show(context: Context): Boolean {
        if (!KeyboardPrefs.isKeyboardPinned(context)) {
            hide(context)
            return false
        }
        if (TouchCopyAccessibilityService.isPickModeActive ||
            TouchCopyAccessibilityService.instance?.activeResultOverlay != null ||
            KeyboardService.isCurrentlyPausedForScreenTool()
        ) {
            return false
        }

        val existingRoot = activeRoot
        if (existingRoot != null) {
            isTemporarilyHidden = false
            existingRoot.visibility = View.VISIBLE
            isShowing = true
            activeEngine?.onStartInputView(null, false)
            KeyboardQuickTileService.requestTileUpdate(context)
            return true
        }

        val hostInfo = resolveLiveHost(context) ?: return false
        val wm = hostInfo.windowManager
        val themedCtx = hostInfo.themedContext

        val engine = LightKeyboardEngine(
            context = themedCtx,
            bridge = object : LightKeyboardEngine.HostBridge {
                override val isOverlayMode: Boolean = true
                override fun currentInputConnection(): InputConnection? = null
                override fun currentEditorInfo(): EditorInfo? = null
                override fun sendDownUpKey(keyCode: Int) = Unit
                override fun recreateRootView(newRoot: View) {
                    val root = activeRoot ?: return
                    root.removeAllViews()
                    root.addView(
                        newRoot,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM
                        )
                    )
                }

                override fun hideKeyboardForScreenTool() {
                    setTemporarilyHidden(true)
                }
            }
        ).apply { initialize() }

        val hostFrame = FrameLayout(themedCtx).apply {
            clipChildren = false
            clipToPadding = false
        }
        val engineView = engine.buildInputView()
        hostFrame.addView(
            engineView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        engine.onStartInputView(null, false)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            hostInfo.windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 0
        }

        return try {
            wm.addView(hostFrame, lp)
            activeWindowManager = wm
            activeRoot = hostFrame
            activeEngine = engine
            activeHostTag = hostInfo.tag
            isTemporarilyHidden = false
            isShowing = true
            KeyboardQuickTileService.requestTileUpdate(context)
            true
        } catch (_: Throwable) {
            engine.destroy()
            false
        }
    }

    fun hide(context: Context? = null) {
        val root = activeRoot
        val wm = activeWindowManager
        val engine = activeEngine
        activeRoot = null
        activeWindowManager = null
        activeEngine = null
        activeHostTag = ""
        isTemporarilyHidden = false
        isShowing = false

        if (root != null && wm != null) {
            try {
                wm.removeViewImmediate(root)
            } catch (_: Throwable) {
                try {
                    wm.removeView(root)
                } catch (_: Throwable) {
                }
            }
        }
        engine?.destroy()
        if (context != null) {
            KeyboardQuickTileService.requestTileUpdate(context)
        }
    }

    fun onHostDestroyed(tag: String) {
        if (activeHostTag == tag) {
            hide(null)
        }
    }

    private data class HostResolution(
        val windowManager: WindowManager,
        val themedContext: Context,
        val windowType: Int,
        val tag: String
    )

    private fun resolveLiveHost(context: Context): HostResolution? {
        val a11y = TouchCopyAccessibilityService.instance
        if (a11y != null) {
            val wm = a11y.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null) {
                return HostResolution(
                    windowManager = wm,
                    themedContext = ContextThemeWrapper(a11y, android.R.style.Theme_DeviceDefault),
                    windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    tag = "a11y"
                )
            }
        }

        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            android.provider.Settings.canDrawOverlays(context)
        if (!canOverlay) return null

        val overlayWindowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val ime = KeyboardService.activeInstance
        if (ime != null) {
            val wm = ime.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null) {
                return HostResolution(
                    windowManager = wm,
                    themedContext = ime,
                    windowType = overlayWindowType,
                    tag = "ime"
                )
            }
        }

        val overlaySvc = PinnedKeyboardOverlayService.activeServiceInstance()
        if (overlaySvc != null) {
            val wm = overlaySvc.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null) {
                return HostResolution(
                    windowManager = wm,
                    themedContext = overlaySvc,
                    windowType = overlayWindowType,
                    tag = "service"
                )
            }
        }

        return null
    }
}
