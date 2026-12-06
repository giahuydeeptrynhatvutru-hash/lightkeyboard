package com.example

import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView

class KeyboardService : InputMethodService(), KeyboardFeaturePanels.HostCallbacks {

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
    private lateinit var translateLangPickerPanel: FrameLayout
    private lateinit var resizeOverlayView: FrameLayout
    private lateinit var translatePanel: LinearLayout
    private lateinit var aiPanel: LinearLayout
    private lateinit var notebookPanel: LinearLayout
    private lateinit var pageAbcView: LinearLayout
    private lateinit var btnGridMenu: ImageButton
    private lateinit var btnRightQuickPin: ImageButton
    private var gridIdleBg: Drawable? = null
    private var rightPinIdleBg: Drawable? = null
    private var abcLetterViews: MutableList<Pair<TextView, Char>> = mutableListOf()

    override fun onCreate() {
        super.onCreate()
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
                    this@KeyboardService.requestHideSelf(0)
                }
            }
        )
        engine.initialize()
        featurePanels = engine.featurePanels
    }

    override fun onDestroy() {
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
        translateLangPickerPanel = engine.translateLangPickerPanel
        resizeOverlayView = engine.resizeOverlayView
        translatePanel = engine.translatePanel
        aiPanel = engine.aiPanel
        notebookPanel = engine.notebookPanel
        pageAbcView = engine.pageAbcView
        btnGridMenu = engine.btnGridMenu
        btnRightQuickPin = engine.btnRightQuickPin
        gridIdleBg = engine.gridIdleBg
        rightPinIdleBg = engine.rightPinIdleBg
        abcLetterViews = engine.abcLetterViews
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        engine.onStartInput(attribute, restarting)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        PinnedKeyboardOverlayService.setImeActive(this, true)
        engine.onStartInputView(info, restarting)
        syncEngineMirrors()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        engine.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        engine.onWindowHidden()
        PinnedKeyboardOverlayService.setImeActive(this, false)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        engine.onWindowHidden()
        PinnedKeyboardOverlayService.setImeActive(this, false)
        QuickShowImeActivity.notifyImeHiddenIfNeeded()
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
    override fun onCloseTopPanel() = engine.onCloseTopPanel()
    override fun onOpenPanel(mode: KeyboardFeaturePanels.PanelMode) = engine.onOpenPanel(mode)
    override fun onSetInputTarget(target: KeyboardFeaturePanels.InputTarget) = engine.onSetInputTarget(target)
    override fun onToggleNumberRow() = engine.onToggleNumberRow()
    override fun isShowNumberRow(): Boolean = engine.isShowNumberRow()
    override fun onToggleViEn() = engine.onToggleViEn()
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
    override fun onDismissKeyboardForScreenTool() = engine.onDismissKeyboardForScreenTool()
}
