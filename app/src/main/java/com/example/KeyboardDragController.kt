package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class KeyboardDragController(
    private val context: Context,
    private val dragGhostLayer: FrameLayout,
    private val toolbarContainer: LinearLayout,
    private val toolbarSlotsRow: LinearLayout,
    private val rightQuickPinView: View,
    private val lowerDeckFrame: View,
    private val getPalette: () -> KeyboardTheme.Palette,
    private val getIsVietnamese: () -> Boolean,
    private val getHubVisibleTiles: () -> Map<String, View>,
    private val getHubScrollView: () -> ScrollView?,
    private val getHubGrid: () -> GridLayout?,
    private val onSetHubPlaceholder: (featureId: String, isPlaceholder: Boolean, showOutline: Boolean) -> Unit,
    private val onRestoreHubTiles: () -> Unit,
    private val onToolbarItemsUpdated: (List<String>) -> Unit,
    private val onRightQuickPinUpdated: (String) -> Unit,
    private val onRightQuickPinDragHover: (isHovered: Boolean, isTargetActive: Boolean) -> Unit,
    private val onHubOrderUpdated: () -> Unit,
    private val onDragStateChanged: (isDragging: Boolean, fromToolbar: Boolean, canPinToToolbar: Boolean) -> Unit
) {
    companion object {
        const val FROM_HUB_INDEX = -1
        const val FROM_RIGHT_PIN_INDEX = -2
    }

    private var activeFeatureId: String? = null
    private var sourceToolbarIndex: Int = FROM_HUB_INDEX
    private var activeSourceView: View? = null
    private var ghostView: View? = null
    private var overToolbarState: Boolean? = null
    private var overRightPinState: Boolean? = null

    private var initialHubOrder: List<String> = emptyList()
    private val visualHubOrder = mutableListOf<String>()
    private val tileInitialSlotIndex = mutableMapOf<String, Int>()
    private var slotMetrics: List<SlotRect> = emptyList()
    private var currentHubSlotIndex: Int = -1
    private var lastAutoScrollMs: Long = 0L

    private val layerScreenLoc = IntArray(2)
    private val deckScreenLoc = IntArray(2)
    private val gridScreenLoc = IntArray(2)
    private val slideInterpolator = DecelerateInterpolator(1.65f)

    private data class SlotRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float
    ) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
        val centerX: Float get() = left + width / 2f
        val centerY: Float get() = top + height / 2f
    }

    private fun dp(v: Int): Int = GboardStyle.dp(context, v)

    fun isDragging(): Boolean = activeFeatureId != null

    fun startDrag(
        featureId: String,
        fromToolbarIndex: Int,
        rawX: Float,
        rawY: Float,
        sourceView: View
    ) {
        val (displayLabel, iconType) = KeyboardFeaturePanels.hubDisplayInfo(featureId, getIsVietnamese()) ?: return
        val fullLabel = KeyboardFeaturePanels.descriptorFor(featureId)?.hubLabel ?: displayLabel
        cancelDrag()

        activeFeatureId = featureId
        sourceToolbarIndex = fromToolbarIndex
        activeSourceView = sourceView
        overToolbarState = null
        overRightPinState = null
        lastAutoScrollMs = 0L

        runCatching { sourceView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }

        val palette = getPalette()
        val fromAnyBar = fromToolbarIndex >= 0 || fromToolbarIndex == FROM_RIGHT_PIN_INDEX
        if (!fromAnyBar) {
            captureHubGridMetrics(featureId)
            onSetHubPlaceholder(featureId, true, true)
        } else {
            sourceView.alpha = 0.3f
        }

        val ghost = if (!fromAnyBar) {
            buildHubTileGhost(fullLabel, iconType, palette)
        } else {
            buildToolbarPillGhost(displayLabel, iconType, palette)
        }

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        ghostView = ghost
        dragGhostLayer.removeAllViews()
        dragGhostLayer.addView(ghost, lp)
        dragGhostLayer.visibility = View.VISIBLE

        ghost.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        ghost.scaleX = 0.94f
        ghost.scaleY = 0.94f
        ghost.animate()
            .scaleX(1.06f)
            .scaleY(1.06f)
            .setDuration(130L)
            .setInterpolator(slideInterpolator)
            .start()

        updateGhostPosition(rawX, rawY)
        val canPin = featureId in KeyboardPrefs.VALID_FEATURE_IDS
        onDragStateChanged(true, fromAnyBar, canPin)
        updateDropFeedback(rawX, rawY)
    }

    private fun buildHubTileGhost(
        label: String,
        iconType: GboardIcons.Type,
        palette: KeyboardTheme.Palette
    ): LinearLayout {
        val cardFill = when {
            palette.bgTile != Color.TRANSPARENT -> palette.bgTile
            else -> GboardStyle.bgTile
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GboardStyle.rounded(cardFill, dp(16), palette.accentSoft, dp(2))
            setPadding(dp(10), dp(10), dp(10), dp(8))
            elevation = dp(10).toFloat()
            alpha = 0.96f
            minimumWidth = dp(74)

            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(iconType, palette.textPrimary, dp(24)))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, LinearLayout.LayoutParams(dp(26), dp(26)))

            addView(TextView(context).apply {
                text = label
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun buildToolbarPillGhost(
        label: String,
        iconType: GboardIcons.Type,
        palette: KeyboardTheme.Palette
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GboardStyle.rounded(palette.accent, dp(20), Color.WHITE, dp(2))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(8).toFloat()
            alpha = 0.94f
            contentDescription = label

            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(iconType, Color.WHITE, dp(20)))
            }, LinearLayout.LayoutParams(dp(20), dp(20)))
        }
    }

    private fun captureHubGridMetrics(activeId: String) {
        val tiles = getHubVisibleTiles()
        initialHubOrder = tiles.keys.toList()
        visualHubOrder.clear()
        visualHubOrder.addAll(initialHubOrder)
        tileInitialSlotIndex.clear()

        val rects = ArrayList<SlotRect>(initialHubOrder.size)
        for ((idx, id) in initialHubOrder.withIndex()) {
            val v = tiles[id]
            tileInitialSlotIndex[id] = idx
            if (v != null) {
                rects.add(SlotRect(v.left.toFloat(), v.top.toFloat(), v.width.toFloat(), v.height.toFloat()))
            } else {
                rects.add(SlotRect(0f, 0f, 0f, 0f))
            }
        }
        slotMetrics = rects
        currentHubSlotIndex = initialHubOrder.indexOf(activeId)
    }

    fun updateDrag(rawX: Float, rawY: Float) {
        if (activeFeatureId == null) return
        updateGhostPosition(rawX, rawY)
        updateDropFeedback(rawX, rawY)
    }

    fun endDrag(rawX: Float, rawY: Float) {
        val featureId = activeFeatureId ?: return
        val fromIdx = sourceToolbarIndex
        val finalVisibleOrder = visualHubOrder.toList()
        val oldVisibleOrder = initialHubOrder
        val canPin = featureId in KeyboardPrefs.VALID_FEATURE_IDS
        val overRightPin = canPin && isOverRightQuickPin(rawX, rawY)
        val overBar = canPin && !overRightPin && isOverToolbar(rawX, rawY)

        clearVisuals()
        activeFeatureId = null
        sourceToolbarIndex = FROM_HUB_INDEX
        onDragStateChanged(false, false, true)

        val currentToolbar = KeyboardPrefs.getToolbarItems(context).toMutableList()
        when (fromIdx) {
            FROM_HUB_INDEX -> {
                if (overRightPin) {
                    currentToolbar.remove(featureId)
                    KeyboardPrefs.setToolbarItems(context, currentToolbar)
                    KeyboardPrefs.setRightQuickPinItem(context, featureId)
                    onRightQuickPinUpdated(featureId)
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                } else if (overBar) {
                    if (KeyboardPrefs.getRightQuickPinItem(context) == featureId) {
                        KeyboardPrefs.setRightQuickPinItem(context, "")
                        onRightQuickPinUpdated("")
                    }
                    val targetIdx = resolveToolbarSlotIndex(rawX)
                    val existingIdx = currentToolbar.indexOf(featureId)
                    if (existingIdx >= 0) {
                        currentToolbar.removeAt(existingIdx)
                        currentToolbar.add(targetIdx.coerceIn(0, currentToolbar.size), featureId)
                    } else if (currentToolbar.size < KeyboardPrefs.MAX_TOOLBAR_ITEMS) {
                        currentToolbar.add(targetIdx.coerceIn(0, currentToolbar.size), featureId)
                    } else {
                        val replaceAt = targetIdx.coerceIn(0, currentToolbar.lastIndex)
                        currentToolbar[replaceAt] = featureId
                    }
                    KeyboardPrefs.setToolbarItems(context, currentToolbar)
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                } else if (finalVisibleOrder.isNotEmpty() && finalVisibleOrder != oldVisibleOrder) {
                    if (KeyboardPrefs.reorderVisibleHubItems(context, finalVisibleOrder)) {
                        runCatching { lowerDeckFrame.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
                        onHubOrderUpdated()
                    }
                }
            }
            FROM_RIGHT_PIN_INDEX -> {
                if (overBar) {
                    val targetIdx = resolveToolbarSlotIndex(rawX)
                    KeyboardPrefs.setRightQuickPinItem(context, "")
                    if (featureId !in currentToolbar) {
                        if (currentToolbar.size < KeyboardPrefs.MAX_TOOLBAR_ITEMS) {
                            currentToolbar.add(targetIdx.coerceIn(0, currentToolbar.size), featureId)
                        } else {
                            val replaceAt = targetIdx.coerceIn(0, currentToolbar.lastIndex)
                            currentToolbar[replaceAt] = featureId
                        }
                    }
                    KeyboardPrefs.setToolbarItems(context, currentToolbar)
                    onRightQuickPinUpdated("")
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                } else if (isOverDeck(rawX, rawY)) {
                    KeyboardPrefs.setRightQuickPinItem(context, "")
                    onRightQuickPinUpdated("")
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                }
            }
            else -> {
                if (overRightPin) {
                    val oldRight = KeyboardPrefs.getRightQuickPinItem(context)
                    currentToolbar.remove(featureId)
                    if (oldRight.isNotEmpty() && oldRight != featureId) {
                        currentToolbar.add(fromIdx.coerceIn(0, currentToolbar.size), oldRight)
                    }
                    KeyboardPrefs.setToolbarItems(context, currentToolbar)
                    KeyboardPrefs.setRightQuickPinItem(context, featureId)
                    onRightQuickPinUpdated(featureId)
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                } else if (isOverDeck(rawX, rawY) && currentToolbar.remove(featureId)) {
                    KeyboardPrefs.setToolbarItems(context, currentToolbar)
                    onToolbarItemsUpdated(KeyboardPrefs.getToolbarItems(context))
                }
            }
        }
    }

    fun cancelDrag() {
        if (activeFeatureId == null && ghostView == null) return
        clearVisuals()
        activeFeatureId = null
        sourceToolbarIndex = FROM_HUB_INDEX
        onDragStateChanged(false, false, true)
    }

    private fun locateView(view: View, out: IntArray) {
        if (view.isAttachedToWindow) {
            view.getLocationOnScreen(out)
            return
        }
        var x = 0
        var y = 0
        var cur: View? = view
        val root = dragGhostLayer.parent as? View
        while (cur != null && cur !== root) {
            x += cur.left - cur.scrollX
            y += cur.top - cur.scrollY
            cur = cur.parent as? View
        }
        out[0] = x
        out[1] = y
    }

    private fun updateGhostPosition(rawX: Float, rawY: Float) {
        val ghost = ghostView ?: return
        locateView(dragGhostLayer, layerScreenLoc)
        val gw = ghost.measuredWidth.takeIf { it > 0 } ?: dp(78)
        val gh = ghost.measuredHeight.takeIf { it > 0 } ?: dp(56)
        ghost.x = rawX - layerScreenLoc[0] - gw / 2f
        ghost.y = rawY - layerScreenLoc[1] - gh / 2f - dp(8)
    }

    private fun updateDropFeedback(rawX: Float, rawY: Float) {
        val palette = getPalette()
        val featureId = activeFeatureId ?: return
        val fromAnyBar = sourceToolbarIndex >= 0 || sourceToolbarIndex == FROM_RIGHT_PIN_INDEX
        val canPinFeature = featureId in KeyboardPrefs.VALID_FEATURE_IDS
        val canDropOnRightPin = canPinFeature && sourceToolbarIndex != FROM_RIGHT_PIN_INDEX
        val canDropOnCenterBar = canPinFeature && !fromAnyBar || sourceToolbarIndex == FROM_RIGHT_PIN_INDEX

        val overRight = canDropOnRightPin && isOverRightQuickPin(rawX, rawY)
        val overBar = !overRight && canDropOnCenterBar && isOverToolbar(rawX, rawY)

        if (overRightPinState != overRight) {
            overRightPinState = overRight
            onRightQuickPinDragHover(overRight, canDropOnRightPin)
        }

        if (overToolbarState != overBar) {
            overToolbarState = overBar
            toolbarSlotsRow.background = when {
                overBar -> GboardStyle.rounded(Color.TRANSPARENT, dp(14), palette.accentSoft, dp(2))
                canDropOnCenterBar -> GboardStyle.rounded(Color.TRANSPARENT, dp(14), palette.borderSubtle, dp(1))
                else -> null
            }
            if (!fromAnyBar) {
                onSetHubPlaceholder(featureId, true, !(overBar || overRight))
            }
        }

        if (!fromAnyBar && slotMetrics.isNotEmpty()) {
            if (overBar || overRight) {
                val endIdx = visualHubOrder.lastIndex
                if (endIdx >= 0 && currentHubSlotIndex != endIdx) {
                    applyLiveHubReorder(featureId, endIdx, animatePlaceholder = false, playTick = false)
                }
            } else {
                maybeAutoScrollHub(rawY)
                val targetSlot = resolveNearestHubSlot(rawX, rawY)
                if (targetSlot >= 0 && targetSlot != currentHubSlotIndex) {
                    applyLiveHubReorder(featureId, targetSlot, animatePlaceholder = true, playTick = true)
                }
            }
        }
    }

    private fun applyLiveHubReorder(
        featureId: String,
        targetSlot: Int,
        animatePlaceholder: Boolean,
        playTick: Boolean
    ) {
        val clamped = targetSlot.coerceIn(0, visualHubOrder.lastIndex)
        if (clamped == currentHubSlotIndex) return

        visualHubOrder.remove(featureId)
        visualHubOrder.add(clamped, featureId)
        currentHubSlotIndex = clamped

        val tiles = getHubVisibleTiles()
        for ((slotIdx, id) in visualHubOrder.withIndex()) {
            val tileView = tiles[id] ?: continue
            val origIdx = tileInitialSlotIndex[id] ?: continue
            val targetRect = slotMetrics.getOrNull(slotIdx) ?: continue
            val origRect = slotMetrics.getOrNull(origIdx) ?: continue
            val dx = targetRect.left - origRect.left
            val dy = targetRect.top - origRect.top

            tileView.animate().cancel()
            if (id == featureId && !animatePlaceholder) {
                tileView.translationX = dx
                tileView.translationY = dy
            } else {
                val duration = if (id == featureId) 95L else 175L
                tileView.animate()
                    .translationX(dx)
                    .translationY(dy)
                    .setDuration(duration)
                    .setInterpolator(slideInterpolator)
                    .start()
            }
        }

        if (playTick) {
            if (KeyboardPrefs.isHapticEnabled(context)) {
                val tickStrength = (KeyboardPrefs.getHapticStrengthPct(context) * 0.55f).toInt().coerceAtLeast(18)
                KeyboardFeedbackManager.previewHaptic(context, tickStrength, lowerDeckFrame)
            }
        }
    }

    private fun maybeAutoScrollHub(rawY: Float) {
        val scroll = getHubScrollView() ?: return
        if (lowerDeckFrame.visibility != View.VISIBLE || lowerDeckFrame.height <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastAutoScrollMs < 40L) return

        locateView(lowerDeckFrame, deckScreenLoc)
        val deckTop = deckScreenLoc[1]
        val deckBottom = deckTop + lowerDeckFrame.height
        val edgeZone = dp(26)

        val delta = when {
            rawY < deckTop + edgeZone && scroll.canScrollVertically(-1) -> -dp(12)
            rawY > deckBottom - edgeZone && scroll.canScrollVertically(1) -> dp(12)
            else -> 0
        }
        if (delta != 0) {
            lastAutoScrollMs = now
            scroll.scrollBy(0, delta)
        }
    }

    private fun resolveNearestHubSlot(rawX: Float, rawY: Float): Int {
        val grid = getHubGrid() ?: return currentHubSlotIndex
        if (slotMetrics.isEmpty() || grid.visibility != View.VISIBLE || grid.width <= 0) {
            return currentHubSlotIndex
        }

        locateView(grid, gridScreenLoc)
        val gx = rawX - gridScreenLoc[0]
        val gy = rawY - gridScreenLoc[1]

        for ((idx, rect) in slotMetrics.withIndex()) {
            if (rect.width <= 0f || rect.height <= 0f) continue
            if (gx >= rect.left - dp(3) && gx <= rect.right + dp(3) &&
                gy >= rect.top - dp(3) && gy <= rect.bottom + dp(3)
            ) {
                return idx
            }
        }

        var bestIdx = currentHubSlotIndex.coerceAtLeast(0)
        var bestDist = Float.MAX_VALUE
        for ((idx, rect) in slotMetrics.withIndex()) {
            val dx = gx - rect.centerX
            val dy = gy - rect.centerY
            val dist = dx * dx + dy * dy
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        return bestIdx
    }

    private fun clearVisuals() {
        ghostView?.animate()?.cancel()
        ghostView = null
        overToolbarState = null
        overRightPinState = null
        onRightQuickPinDragHover(false, false)
        activeSourceView?.alpha = 1f
        activeSourceView = null
        dragGhostLayer.removeAllViews()
        dragGhostLayer.visibility = View.GONE
        toolbarSlotsRow.background = null
        for (i in 0 until toolbarSlotsRow.childCount) {
            toolbarSlotsRow.getChildAt(i).alpha = 1f
        }
        for (tileView in getHubVisibleTiles().values) {
            tileView.animate().cancel()
            tileView.translationX = 0f
            tileView.translationY = 0f
            tileView.alpha = 1f
            tileView.scaleX = 1f
            tileView.scaleY = 1f
        }
        onRestoreHubTiles()
        initialHubOrder = emptyList()
        visualHubOrder.clear()
        tileInitialSlotIndex.clear()
        slotMetrics = emptyList()
        currentHubSlotIndex = -1
    }

    private fun isOverRightQuickPin(rawX: Float, rawY: Float): Boolean {
        if (rightQuickPinView.visibility != View.VISIBLE || rightQuickPinView.width <= 0 || rightQuickPinView.height <= 0) {
            return false
        }
        locateView(rightQuickPinView, layerScreenLoc)
        val pad = dp(10)
        val left = layerScreenLoc[0] - pad
        val top = layerScreenLoc[1] - pad
        val right = layerScreenLoc[0] + rightQuickPinView.width + pad
        val bottom = layerScreenLoc[1] + rightQuickPinView.height + pad
        return rawX >= left && rawX <= right && rawY >= top && rawY <= bottom
    }

    private fun isOverToolbar(rawX: Float, rawY: Float): Boolean {
        if (toolbarContainer.visibility != View.VISIBLE || toolbarContainer.width <= 0 || toolbarContainer.height <= 0) {
            return false
        }
        locateView(toolbarContainer, layerScreenLoc)
        val left = layerScreenLoc[0]
        val top = layerScreenLoc[1] - dp(14)
        val right = left + toolbarContainer.width
        val bottom = layerScreenLoc[1] + toolbarContainer.height + dp(14)
        return rawX >= left && rawX <= right && rawY >= top && rawY <= bottom
    }

    private fun isOverDeck(rawX: Float, rawY: Float): Boolean {
        if (lowerDeckFrame.visibility != View.VISIBLE || lowerDeckFrame.width <= 0 || lowerDeckFrame.height <= 0) {
            return false
        }
        locateView(lowerDeckFrame, layerScreenLoc)
        val left = layerScreenLoc[0]
        val top = layerScreenLoc[1]
        val right = left + lowerDeckFrame.width
        val bottom = top + lowerDeckFrame.height
        return rawX >= left && rawX <= right && rawY >= top && rawY <= bottom
    }

    private fun resolveToolbarSlotIndex(rawX: Float): Int {
        val count = toolbarSlotsRow.childCount
        if (count == 0) return 0
        for (i in 0 until count) {
            val child = toolbarSlotsRow.getChildAt(i)
            locateView(child, layerScreenLoc)
            val center = layerScreenLoc[0] + child.width / 2f
            if (rawX < center) return i
        }
        return count
    }
}
