package com.example

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView

class KeyboardService : InputMethodService(), KeyboardFeaturePanels.HostCallbacks {

    companion object {
        @Volatile
        var activeInstance: KeyboardService? = null
            private set

        @Volatile
        internal var pendingShowFromTileUntilMs: Long = 0L

        @Volatile
        internal var pausedForScreenToolUntilMs: Long = 0L

        fun requestShowAfterTileCollapse() {
            pendingShowFromTileUntilMs = System.currentTimeMillis() + 3000L
        }

        fun cancelPendingPinnedShow() {
            pendingShowFromTileUntilMs = 0L
            activeInstance?.cancelPinnedRetryRunnables()
        }

        fun pauseForScreenTool(durationMs: Long = 60_000L) {
            pausedForScreenToolUntilMs = System.currentTimeMillis() + durationMs
            activeInstance?.cancelPinnedRetryRunnables()
        }

        fun isCurrentlyPausedForScreenTool(): Boolean {
            if (TouchCopyAccessibilityService.isPickModeActive ||
                TouchCopyAccessibilityService.instance?.activeResultOverlay != null
            ) {
                return true
            }
            return System.currentTimeMillis() < pausedForScreenToolUntilMs
        }

        fun resumeAfterScreenTool(context: Context) {
            pausedForScreenToolUntilMs = 0L
            if (!KeyboardPrefs.isKeyboardPinned(context)) return
            if (PinnedKeyboardOverlayHost.isActiveWindowAttached()) {
                PinnedKeyboardOverlayHost.setTemporarilyHidden(false)
                PinnedKeyboardOverlayHost.refreshIfShowing(context)
                return
            }
            ensurePinnedImeShown(context)
        }

        fun ensurePinnedImeShown(context: Context) {
            if (!KeyboardPrefs.isKeyboardPinned(context)) return
            if (isCurrentlyPausedForScreenTool()) return
            val svc = activeInstance
            if (svc != null) {
                svc.schedulePinnedImeShow(delayMs = 30L, allowOverlayFallback = true)
            } else if (!PinnedKeyboardOverlayHost.show(context)) {
                PinnedKeyboardOverlayService.setImeActive(context, false)
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    internal var isImeViewCurrentlyShown: Boolean = false
        private set
    private var currentInputPackageName: String = ""
    private val pinnedShowRunnable = Runnable { attemptPinnedOrTileShow() }
    private val pinnedSecondAttemptRunnable = Runnable { attemptPinnedOrTileShow() }
    private val fallbackOverlayRunnable = Runnable { activateOverlayFallbackIfStillHidden() }

    internal lateinit var engine: LightKeyboardEngine
        private set

    // Mirror references synced with LightKeyboardEngine for test & tooling visibility
    private lateinit var featurePanels: KeyboardFeaturePanels
    private var dragController: KeyboardDragController? = null
    private var resizeOverlayHelper: KeyboardResizeOverlay? = null
    private lateinit var rootContainer: FrameLayout
    private lateinit var mainKeyboardColumn: LinearLayout
    private lateinit var keyboardBodyHostRow: LinearLayout
    private lateinit var oneHandedLeftGutter: LinearLayout
    private lateinit var oneHandedRightGutter: LinearLayout
    private lateinit var keyboardBodyStack: FrameLayout
    private lateinit var floatingHandleBar: LinearLayout
    private lateinit var topPanelSlot: FrameLayout
    private lateinit var toolbarContainer: LinearLayout
    private lateinit var toolbarCenterSlot: FrameLayout
    private lateinit var toolbarSlotsRow: LinearLayout
    private lateinit var toolbarPanelTitleView: TextView
    private lateinit var lowerDeckFrame: FrameLayout
    private lateinit var keyboardDeckContainer: LinearLayout
    private lateinit var hubPanel: LinearLayout
    private lateinit var emojiPanel: LinearLayout
    private lateinit var clipboardPanel: LinearLayout
    private lateinit var textEditPanel: LinearLayout
    private lateinit var soundHapticPanel: LinearLayout
    private lateinit var fontSizePanel: LinearLayout
    private lateinit var modePanel: LinearLayout
    private lateinit var languagePanel: LinearLayout
    private lateinit var translateLangPickerPanel: FrameLayout
    private lateinit var resizeOverlayView: FrameLayout
    private lateinit var translatePanel: LinearLayout
    private lateinit var aiPanel: LinearLayout
    private lateinit var notebookPanel: LinearLayout
    private lateinit var browserPanel: LinearLayout
    private lateinit var pageAbcView: LinearLayout
    private lateinit var btnGridMenu: ImageButton
    private lateinit var btnRightQuickPin: ImageButton
    private var gridIdleBg: Drawable? = null
    private var rightPinIdleBg: Drawable? = null
    private var abcLetterViews: MutableList<Pair<TextView, Char>> = mutableListOf()

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        engine = LightKeyboardEngine(
            context = this,
            bridge = object : LightKeyboardEngine.HostBridge {
                override val isOverlayMode: Boolean = false
                override fun currentInputConnection(): InputConnection? = this@KeyboardService.currentInputConnection
                override fun currentEditorInfo(): EditorInfo? = this@KeyboardService.currentInputEditorInfo
                override fun sendDownUpKey(keyCode: Int) = this@KeyboardService.sendDownUpKeyEvents(keyCode)
                override fun recreateRootView(newRoot: View) {
                    syncEngineMirrors()
                    this@KeyboardService.setInputView(newRoot)
                }
                override fun hideKeyboardForScreenTool() {
                    pauseForScreenTool()
                    this@KeyboardService.requestHideSelf(0)
                }
            }
        )
        engine.initialize()
        featurePanels = engine.featurePanels
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        PinnedKeyboardOverlayHost.onHostDestroyed("ime")
        if (activeInstance === this) {
            activeInstance = null
        }
        if (::engine.isInitialized) {
            engine.destroy()
        }
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val view = engine.buildInputView()
        syncEngineMirrors()
        return view
    }

    private fun syncEngineMirrors() {
        featurePanels = engine.featurePanels
        dragController = engine.dragController
        resizeOverlayHelper = engine.resizeOverlayHelper
        rootContainer = engine.rootContainer
        mainKeyboardColumn = engine.mainKeyboardColumn
        keyboardBodyHostRow = engine.keyboardBodyHostRow
        oneHandedLeftGutter = engine.oneHandedLeftGutter
        oneHandedRightGutter = engine.oneHandedRightGutter
        keyboardBodyStack = engine.keyboardBodyStack
        floatingHandleBar = engine.floatingHandleBar
        topPanelSlot = engine.topPanelSlot
        toolbarContainer = engine.toolbarContainer
        toolbarCenterSlot = engine.toolbarCenterSlot
        toolbarSlotsRow = engine.toolbarSlotsRow
        toolbarPanelTitleView = engine.toolbarPanelTitleView
        lowerDeckFrame = engine.lowerDeckFrame
        keyboardDeckContainer = engine.keyboardDeckContainer
        hubPanel = engine.hubPanel
        emojiPanel = engine.emojiPanel
        clipboardPanel = engine.clipboardPanel
        textEditPanel = engine.textEditPanel
        soundHapticPanel = engine.soundHapticPanel
        fontSizePanel = engine.fontSizePanel
        modePanel = engine.modePanel
        languagePanel = engine.languagePanel
        translateLangPickerPanel = engine.translateLangPickerPanel
        resizeOverlayView = engine.resizeOverlayView
        translatePanel = engine.translatePanel
        aiPanel = engine.aiPanel
        notebookPanel = engine.notebookPanel
        browserPanel = engine.browserPanel
        pageAbcView = engine.pageAbcView
        btnGridMenu = engine.btnGridMenu
        btnRightQuickPin = engine.btnRightQuickPin
        gridIdleBg = engine.gridIdleBg
        rightPinIdleBg = engine.rightPinIdleBg
        abcLetterViews = engine.abcLetterViews
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentInputPackageName = attribute?.packageName ?: ""
        engine.onStartInput(attribute, restarting)
        val now = System.currentTimeMillis()
        val fromTile = now < pendingShowFromTileUntilMs && currentInputPackageName != packageName
        val pinned = KeyboardPrefs.isKeyboardPinned(this)
        if ((fromTile || pinned) && !isPausedForExternalTool() && !isImeViewCurrentlyShown) {
            schedulePinnedImeShow(delayMs = 16L, allowOverlayFallback = pinned)
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isImeViewCurrentlyShown = true
        pausedForScreenToolUntilMs = 0L
        pendingShowFromTileUntilMs = 0L
        cancelPinnedRetryRunnables()
        PinnedKeyboardOverlayService.setImeActive(this, true)
        engine.onStartInputView(info, restarting)
        syncEngineMirrors()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        isImeViewCurrentlyShown = true
        pendingShowFromTileUntilMs = 0L
        cancelPinnedRetryRunnables()
        PinnedKeyboardOverlayService.setImeActive(this, true)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        engine.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isImeViewCurrentlyShown = false
        engine.onWindowHidden()
        handleImeHiddenForPinState()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        isImeViewCurrentlyShown = false
        engine.onWindowHidden()
        QuickShowImeActivity.notifyImeHiddenIfNeeded()
        handleImeHiddenForPinState()
    }

    private fun handleImeHiddenForPinState() {
        if (isPausedForExternalTool()) {
            PinnedKeyboardOverlayService.markImeInactiveOnly()
            if (PinnedKeyboardOverlayHost.isActiveWindowAttached()) {
                PinnedKeyboardOverlayHost.setTemporarilyHidden(true)
            }
            return
        }
        if (KeyboardPrefs.isKeyboardPinned(this)) {
            PinnedKeyboardOverlayService.markImeInactiveOnly()
            schedulePinnedImeShow(delayMs = 80L, allowOverlayFallback = true)
        } else {
            PinnedKeyboardOverlayService.setImeActive(this, false)
        }
    }

    private fun isPausedForExternalTool(): Boolean = isCurrentlyPausedForScreenTool()

    internal fun cancelPinnedRetryRunnables() {
        mainHandler.removeCallbacks(pinnedShowRunnable)
        mainHandler.removeCallbacks(pinnedSecondAttemptRunnable)
        mainHandler.removeCallbacks(fallbackOverlayRunnable)
    }

    internal fun schedulePinnedImeShow(delayMs: Long = 80L, allowOverlayFallback: Boolean = true) {
        if (isPausedForExternalTool() || isImeViewCurrentlyShown) return
        cancelPinnedRetryRunnables()
        mainHandler.postDelayed(pinnedShowRunnable, delayMs)
        mainHandler.postDelayed(pinnedSecondAttemptRunnable, delayMs + 120L)
        if (allowOverlayFallback) {
            mainHandler.postDelayed(fallbackOverlayRunnable, delayMs + 220L)
        }
    }

    internal fun scheduleTileShowWatchdog() {
        schedulePinnedImeShow(delayMs = 60L, allowOverlayFallback = true)
    }

    private fun attemptPinnedOrTileShow() {
        val now = System.currentTimeMillis()
        val fromTile = now < pendingShowFromTileUntilMs
        val pinned = KeyboardPrefs.isKeyboardPinned(this)
        if ((!pinned && !fromTile) || isPausedForExternalTool() || isImeViewCurrentlyShown) {
            return
        }
        if (currentInputPackageName == packageName && QuickShowImeActivity.isHostActive()) {
            return
        }
        attemptShowSelfForced()
    }

    internal fun attemptShowSelfForced() {
        try {
            @Suppress("DEPRECATION")
            requestShowSelf(InputMethodManager.SHOW_FORCED)
        } catch (_: Throwable) {
        }
    }

    private fun activateOverlayFallbackIfStillHidden() {
        if (isImeViewCurrentlyShown || isPausedForExternalTool()) return
        if (!KeyboardPrefs.isKeyboardPinned(this)) return
        if (!PinnedKeyboardOverlayHost.show(this) && PinnedKeyboardOverlayService.canDrawOverlays(this)) {
            PinnedKeyboardOverlayService.setImeActive(this, false)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        engine.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (::engine.isInitialized) {
            engine.applyComputeInsets(outInsets)
        }
    }

    private fun applyResizeVisualTransform(
        startGeom: KeyboardResizeOverlay.Geometry,
        previewGeom: KeyboardResizeOverlay.Geometry
    ) {
        engine.applyResizeVisualTransform(startGeom, previewGeom)
    }

    private fun resetResizeVisualTransform() {
        engine.resetResizeVisualTransform()
    }

    // HostCallbacks delegation
    override fun onCloseLowerPanel() = engine.onCloseLowerPanel()
    override fun onCompleteLowerPanelAction() = engine.onCompleteLowerPanelAction()
    override fun onCloseTopPanel() = engine.onCloseTopPanel()
    override fun onOpenPanel(mode: KeyboardFeaturePanels.PanelMode) = engine.onOpenPanel(mode)
    override fun onSetInputTarget(target: KeyboardFeaturePanels.InputTarget) = engine.onSetInputTarget(target)
    override fun getActiveTopPanel(): KeyboardFeaturePanels.PanelMode = engine.getActiveTopPanel()
    override fun getActiveLowerPanel(): KeyboardFeaturePanels.PanelMode = engine.getActiveLowerPanel()
    override fun onToggleNumberRow() = engine.onToggleNumberRow()
    override fun isShowNumberRow(): Boolean = engine.isShowNumberRow()
    override fun onToggleViEn() = engine.onToggleViEn()
    override fun onSetVietnameseMode(enabled: Boolean) = engine.onSetVietnameseMode(enabled)
    override fun isVietnameseMode(): Boolean = engine.isVietnameseMode()
    override fun onOpenSettings() = engine.onOpenSettings()
    override fun onOpenDestination(destination: String) = engine.onOpenDestination(destination)
    override fun onCommitToHost(text: String) = engine.onCommitToHost(text)
    override fun onCommitEmoji(emoji: String) = engine.onCommitEmoji(emoji)
    override fun onBackspaceAction() = engine.onBackspaceAction()
    override fun onReplaceHostText(text: String) = engine.onReplaceHostText(text)
    override fun onReadHostText(): String = engine.onReadHostText()
    override fun onReadAndClearHostText(): String = engine.onReadAndClearHostText()
    override fun onSendKeyEvent(keyCode: Int) = engine.onSendKeyEvent(keyCode)
    override fun onContextMenuAction(actionId: Int) = engine.onContextMenuAction(actionId)
    override fun onStartFeatureDrag(
        featureId: String,
        fromToolbarIndex: Int,
        rawX: Float,
        rawY: Float,
        sourceView: View
    ) = engine.onStartFeatureDrag(featureId, fromToolbarIndex, rawX, rawY, sourceView)
    override fun onUpdateFeatureDrag(rawX: Float, rawY: Float) = engine.onUpdateFeatureDrag(rawX, rawY)
    override fun onEndFeatureDrag(rawX: Float, rawY: Float) = engine.onEndFeatureDrag(rawX, rawY)
    override fun onCancelFeatureDrag() = engine.onCancelFeatureDrag()
    override fun onSetPanelDragSession(isDragging: Boolean, maxPanelHeightPx: Int) =
        engine.onSetPanelDragSession(isDragging, maxPanelHeightPx)
    override fun onUpdateLiveTranslationComposing(text: String) = engine.onUpdateLiveTranslationComposing(text)
    override fun onCommitLiveTranslation(text: String) = engine.onCommitLiveTranslation(text)
    override fun onFinishLiveTranslationComposing() = engine.onFinishLiveTranslationComposing()
    override fun onTranslateLangPickerVisibilityChanged(open: Boolean) = engine.onTranslateLangPickerVisibilityChanged(open)
    override fun onFontSizeChanged(sp: Int) = engine.onFontSizeChanged(sp)
    override fun onKeyboardModeChanged(mode: String) = engine.onKeyboardModeChanged(mode)
    override fun onTogglePinKeyboard() = engine.onTogglePinKeyboard()
    override fun isKeyboardPinned(): Boolean = engine.isKeyboardPinned()
    override fun onDismissKeyboardForScreenTool() {
        pauseForScreenTool()
        engine.onDismissKeyboardForScreenTool()
    }
}
