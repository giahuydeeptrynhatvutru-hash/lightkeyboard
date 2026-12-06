package com.example

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Pure Accessibility tree text & bounds extraction helper for Touch-to-Copy.
 * Reads live AccessibilityNodeInfo hierarchies directly (never takes screenshots),
 * so it works seamlessly inside FLAG_SECURE screens without TTS output.
 */
object TouchCopyNodeExtractor {

    const val OVERLAY_HUD_MARKER = "lightkeyboard_touch_copy_hud"
    const val HUD_ACTION_CANCEL_DESC = "Huỷ chọn chữ"
    const val HUD_ACTION_SCAN_ALL_DESC = "Quét toàn bộ màn hình"

    data class NodeCapture(
        val text: String,
        val bounds: Rect
    )

    fun extractFromHoveredNode(
        source: AccessibilityNodeInfo?,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): NodeCapture? {
        if (source == null) return null

        val screenArea = (screenWidthPx.coerceAtLeast(1).toLong()) *
            (screenHeightPx.coerceAtLeast(1).toLong())

        val sourceRect = Rect().also { source.getBoundsInScreen(it) }
        val sourceArea = rectArea(sourceRect)
        val ownText = readReadableNodeText(source)
        val childTexts = collectUniqueSubtreeTexts(source, includeSelf = false)

        if (ownText.isNotEmpty() && childTexts.isEmpty()) {
            return NodeCapture(ownText, sourceRect)
        }

        if (ownText.isNotEmpty() && childTexts.isNotEmpty()) {
            val joinedChildren = joinCleanLines(childTexts)
            val combined = if (joinedChildren.equals(ownText, ignoreCase = false) ||
                ownText.length >= joinedChildren.length && ownText.contains(childTexts.first(), ignoreCase = false)
            ) {
                ownText
            } else if (joinedChildren.contains(ownText)) {
                joinedChildren
            } else {
                joinCleanLines(listOf(ownText) + childTexts)
            }
            return NodeCapture(combined, sourceRect)
        }

        // ownText is empty
        if (childTexts.isNotEmpty()) {
            // Avoid accidentally capturing the entire root screen when touching blank space
            val isOversizedContainer = screenArea > 0 && sourceArea > (screenArea * 70L) / 100L
            if (!isOversizedContainer) {
                val joined = joinCleanLines(childTexts)
                if (joined.isNotEmpty()) {
                    return NodeCapture(joined, sourceRect)
                }
            }
            return null
        }

        // Walk up compact ancestors (e.g., an unlabelled icon/padding child inside a labeled button/row)
        var ancestor = source.parent
        var depth = 0
        while (ancestor != null && depth < 3) {
            val ancRect = Rect().also { ancestor.getBoundsInScreen(it) }
            val ancArea = rectArea(ancRect)
            if (screenArea > 0 && ancArea > (screenArea * 55L) / 100L) {
                break
            }
            val ancOwn = readReadableNodeText(ancestor)
            if (ancOwn.isNotEmpty()) {
                return NodeCapture(ancOwn, ancRect)
            }
            val ancChildren = collectUniqueSubtreeTexts(ancestor, includeSelf = false)
            if (ancChildren.isNotEmpty()) {
                val joined = joinCleanLines(ancChildren)
                if (joined.isNotEmpty()) {
                    return NodeCapture(joined, ancRect)
                }
            }
            ancestor = ancestor.parent
            depth++
        }

        return null
    }

    fun extractAllScreenText(
        windows: List<AccessibilityWindowInfo>?,
        rootFallback: AccessibilityNodeInfo?,
        selfPackageName: String
    ): String {
        val rootsToScan = mutableListOf<AccessibilityNodeInfo>()
        if (!windows.isNullOrEmpty()) {
            val sorted = windows.sortedByDescending { it.layer }
            for (win in sorted) {
                if (win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
                val root = try {
                    win.root
                } catch (_: Throwable) {
                    null
                } ?: continue
                if (isOwnTouchCopyOverlay(root, selfPackageName)) continue
                if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    win.type == AccessibilityWindowInfo.TYPE_SYSTEM
                ) {
                    rootsToScan.add(root)
                }
            }
        }
        if (rootsToScan.isEmpty() && rootFallback != null && !isOwnTouchCopyOverlay(rootFallback, selfPackageName)) {
            rootsToScan.add(rootFallback)
        }

        val collected = mutableListOf<String>()
        for (root in rootsToScan) {
            collectVisibleSubtreeTexts(root, collected)
            if (collected.isNotEmpty() && rootsToScan.size == 1) break
        }
        return joinCleanLines(collected)
    }

    fun isOwnTouchCopyOverlay(root: AccessibilityNodeInfo?, selfPackageName: String): Boolean {
        if (root == null) return false
        val pkg = root.packageName?.toString() ?: ""
        if (pkg != selfPackageName) return false
        return containsMarkerText(root, OVERLAY_HUD_MARKER, maxDepth = 4)
    }

    private fun containsMarkerText(node: AccessibilityNodeInfo, marker: String, maxDepth: Int): Boolean {
        val desc = node.contentDescription?.toString() ?: ""
        if (desc == marker || desc == HUD_ACTION_CANCEL_DESC || desc == HUD_ACTION_SCAN_ALL_DESC) {
            return true
        }
        if (maxDepth <= 0) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (containsMarkerText(child, marker, maxDepth - 1)) return true
        }
        return false
    }

    fun readReadableNodeText(node: AccessibilityNodeInfo?): String {
        if (node == null) return ""
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) return text
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotEmpty() &&
            desc != OVERLAY_HUD_MARKER &&
            desc != HUD_ACTION_CANCEL_DESC &&
            desc != HUD_ACTION_SCAN_ALL_DESC
        ) {
            return desc
        }
        return ""
    }

    fun collectUniqueSubtreeTexts(root: AccessibilityNodeInfo, includeSelf: Boolean): List<String> {
        val raw = mutableListOf<String>()
        if (includeSelf) {
            collectVisibleSubtreeTexts(root, raw)
        } else {
            for (i in 0 until root.childCount) {
                val child = root.getChild(i) ?: continue
                collectVisibleSubtreeTexts(child, raw)
            }
        }
        return deduplicateLines(raw)
    }

    private fun collectVisibleSubtreeTexts(node: AccessibilityNodeInfo, out: MutableList<String>) {
        if (!node.isVisibleToUser) return
        val own = readReadableNodeText(node)
        val count = node.childCount
        if (count <= 0) {
            if (own.isNotEmpty()) out.add(own)
            return
        }

        val beforeSize = out.size
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectVisibleSubtreeTexts(child, out)
        }

        if (own.isNotEmpty()) {
            val childAdded = out.subList(beforeSize, out.size)
            val childrenJoined = childAdded.joinToString(" ")
            val alreadyRepresented = childAdded.any { it == own } ||
                (childrenJoined.isNotEmpty() && own.length >= childrenJoined.length && childAdded.all { own.contains(it) })
            if (childAdded.isEmpty()) {
                out.add(own)
            } else if (!alreadyRepresented && !childrenJoined.contains(own)) {
                out.add(beforeSize, own)
            }
        }
    }

    fun deduplicateLines(raw: List<String>): List<String> {
        val result = mutableListOf<String>()
        for (item in raw) {
            val clean = item.trim()
            if (clean.isEmpty()) continue
            if (result.lastOrNull() == clean) continue
            if (result.contains(clean) && clean.length <= 24) continue
            result.add(clean)
        }
        return result
    }

    fun joinCleanLines(lines: List<String>): String {
        return deduplicateLines(lines).joinToString("\n")
    }

    private fun rectArea(rect: Rect): Long {
        val w = rect.width().coerceAtLeast(0).toLong()
        val h = rect.height().coerceAtLeast(0).toLong()
        return w * h
    }
}
