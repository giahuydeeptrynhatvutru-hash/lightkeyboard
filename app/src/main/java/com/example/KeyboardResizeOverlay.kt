package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class KeyboardResizeOverlay(
    private val context: Context,
    private val getPalette: () -> KeyboardTheme.Palette,
    private val getGeometry: () -> Geometry,
    private val onPreviewGeometry: (start: Geometry, preview: Geometry) -> Unit,
    private val onCommitGeometry: (Geometry) -> Unit,
    private val onResetGeometry: () -> Unit,
    private val onDone: () -> Unit,
    private val onDragActiveChanged: (Boolean) -> Unit = {}
) {
    data class Geometry(
        val heightDp: Int,
        val bottomOffsetDp: Int,
        val leftInsetDp: Int,
        val rightInsetDp: Int
    )

    private lateinit var overlayFrame: FrameLayout
    private lateinit var heightBadge: TextView
    private lateinit var centerTriad: LinearLayout

    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartGeom = Geometry(
        heightDp = KeyboardPrefs.DEFAULT_KEY_HEIGHT_DP,
        bottomOffsetDp = 0,
        leftInsetDp = 0,
        rightInsetDp = 0
    )
    private var previewGeom = dragStartGeom

    private fun dp(v: Int): Int = GboardStyle.dp(context, v)

    fun buildView(): FrameLayout {
        val palette = getPalette()
        val accentStroke = palette.accentSoft
        val surfaceTint = Color.argb(118, 0, 0, 0)
        val buttonBg = if (palette.isLight) palette.bgTile else Color.argb(232, 46, 30, 42)
        val buttonPressed = palette.bgTilePressed
        val buttonTextColor = if (palette.isLight) palette.textPrimary else Color.WHITE

        overlayFrame = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            background = GboardStyle.rounded(
                fillColor = surfaceTint,
                radiusPx = dp(12),
                strokeColor = accentStroke,
                strokePx = dp(2)
            )
            contentDescription = "Chỉnh kích cỡ và vị trí bàn phím"
            // Vertical drag on open overlay area still resizes height smoothly
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.TOP_HEIGHT, v)
            }
        }

        // Top Edge Resize Bar (Height)
        val topTouchArea = FrameLayout(context).apply {
            contentDescription = "Kéo cạnh trên để chỉnh chiều cao bàn phím"
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.TOP_HEIGHT, v)
            }
            addView(
                View(context).apply {
                    background = GboardStyle.rounded(accentStroke, dp(4))
                },
                FrameLayout.LayoutParams(dp(54), dp(5), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
                    topMargin = dp(8)
                }
            )
        }
        overlayFrame.addView(
            topTouchArea,
            FrameLayout.LayoutParams(dp(112), dp(30), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        )

        // Bottom Edge Drag Bar (Vertical Lift / Bottom Position)
        val bottomTouchArea = FrameLayout(context).apply {
            contentDescription = "Kéo cạnh dưới để nâng hoặc hạ bàn phím"
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.BOTTOM_OFFSET, v)
            }
            addView(
                View(context).apply {
                    background = GboardStyle.rounded(accentStroke, dp(4))
                },
                FrameLayout.LayoutParams(dp(54), dp(5), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply {
                    bottomMargin = dp(8)
                }
            )
        }
        overlayFrame.addView(
            bottomTouchArea,
            FrameLayout.LayoutParams(dp(112), dp(30), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        )

        // Left Edge Drag Bar (Left Width Inset)
        val leftTouchArea = FrameLayout(context).apply {
            contentDescription = "Kéo cạnh trái để thu hẹp hoặc mở rộng chiều ngang"
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.LEFT_INSET, v)
            }
            addView(
                View(context).apply {
                    background = GboardStyle.rounded(accentStroke, dp(4))
                },
                FrameLayout.LayoutParams(dp(5), dp(64), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                    marginStart = dp(8)
                }
            )
        }
        overlayFrame.addView(
            leftTouchArea,
            FrameLayout.LayoutParams(dp(30), dp(112), Gravity.START or Gravity.CENTER_VERTICAL)
        )

        // Right Edge Drag Bar (Right Width Inset)
        val rightTouchArea = FrameLayout(context).apply {
            contentDescription = "Kéo cạnh phải để thu hẹp hoặc mở rộng chiều ngang"
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.RIGHT_INSET, v)
            }
            addView(
                View(context).apply {
                    background = GboardStyle.rounded(accentStroke, dp(4))
                },
                FrameLayout.LayoutParams(dp(5), dp(64), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                    marginEnd = dp(8)
                }
            )
        }
        overlayFrame.addView(
            rightTouchArea,
            FrameLayout.LayoutParams(dp(30), dp(112), Gravity.END or Gravity.CENTER_VERTICAL)
        )

        // Fixed-width Live Size Pill so setText() NEVER triggers parent requestLayout() during 120fps drag
        heightBadge = TextView(context).apply {
            text = formatBadgeText(getGeometry())
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
            background = GboardStyle.rounded(Color.argb(170, 15, 23, 42), dp(10))
            alpha = 0.85f
        }
        overlayFrame.addView(
            heightBadge,
            FrameLayout.LayoutParams(
                dp(92),
                dp(22),
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(10)
                marginEnd = dp(12)
            }
        )

        // Gboard-Style Center Triad: [↺ Đặt lại]  [✥]  [✓ Xong]
        centerTriad = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnReset = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(buttonBg, buttonPressed, dp(24), Color.argb(95, 255, 255, 255), dp(1))
            setPadding(dp(15), dp(9), dp(16), dp(9))
            elevation = dp(4).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Đặt lại kích thước mặc định"
            setOnClickListener {
                onResetGeometry()
                updateHeightBadge()
            }

            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(GboardIcons.Type.RESET, buttonTextColor, dp(16)))
            }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) })

            addView(TextView(context).apply {
                text = "Đặt lại"
                setTextColor(buttonTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
            })
        }
        centerTriad.addView(btnReset, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(44)
        ).apply { marginEnd = dp(10) })

        val moveCircle = FrameLayout(context).apply {
            background = GboardStyle.circleState(palette.accent, palette.accentPressed, accentStroke, dp(2))
            elevation = dp(6).toFloat()
            contentDescription = "Kéo để di chuyển vị trí bàn phím"
            isClickable = true
            isFocusable = true
            setOnTouchListener { v, event ->
                handleEdgeDrag(event, EdgeMode.MOVE_4WAY, v)
            }
            addView(
                ImageView(context).apply {
                    setImageDrawable(GboardIcons.drawable(GboardIcons.Type.MOVE_4WAY, Color.WHITE, dp(24)))
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                },
                FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)
            )
        }
        centerTriad.addView(moveCircle, LinearLayout.LayoutParams(dp(54), dp(54)).apply {
            marginEnd = dp(10)
        })

        val btnDone = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(buttonBg, buttonPressed, dp(24), Color.argb(95, 255, 255, 255), dp(1))
            setPadding(dp(16), dp(9), dp(18), dp(9))
            elevation = dp(4).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Hoàn tất chỉnh kích thước"
            setOnClickListener {
                onDone()
            }

            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHECK, buttonTextColor, dp(16)))
            }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) })

            addView(TextView(context).apply {
                text = "Xong"
                setTextColor(buttonTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
            })
        }
        centerTriad.addView(btnDone, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(44)
        ))

        overlayFrame.addView(
            centerTriad,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        return overlayFrame
    }

    fun applyVisualScaleCompensation(parentScaleX: Float, parentScaleY: Float) {
        val invX = (1f / parentScaleX.coerceAtLeast(0.4f)).coerceIn(0.65f, 2.2f)
        val invY = (1f / parentScaleY.coerceAtLeast(0.4f)).coerceIn(0.65f, 2.2f)
        if (::centerTriad.isInitialized) {
            centerTriad.scaleX = invX
            centerTriad.scaleY = invY
        }
        if (::heightBadge.isInitialized) {
            heightBadge.pivotX = heightBadge.width.toFloat()
            heightBadge.pivotY = 0f
            heightBadge.scaleX = invX
            heightBadge.scaleY = invY
        }
    }

    fun updateHeightBadge(geom: Geometry = getGeometry()) {
        if (::heightBadge.isInitialized) {
            val next = formatBadgeText(geom)
            if (heightBadge.text?.toString() != next) {
                heightBadge.text = next
            }
        }
    }

    private fun formatBadgeText(g: Geometry): String {
        return if (g.bottomOffsetDp > 0 || g.leftInsetDp > 0 || g.rightInsetDp > 0) {
            "${g.heightDp}dp • ↑${g.bottomOffsetDp}"
        } else {
            "${g.heightDp}dp"
        }
    }

    private enum class EdgeMode {
        TOP_HEIGHT,
        BOTTOM_OFFSET,
        LEFT_INSET,
        RIGHT_INSET,
        MOVE_4WAY
    }

    private fun handleEdgeDrag(event: MotionEvent, mode: EdgeMode, view: View): Boolean {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartGeom = getGeometry()
                previewGeom = dragStartGeom
                onDragActiveChanged(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxDp = ((event.rawX - dragStartRawX) / density).roundToInt()
                val dyUpDp = ((dragStartRawY - event.rawY) / density).roundToInt()
                val nextGeom = when (mode) {
                    EdgeMode.TOP_HEIGHT -> {
                        val nextH = (dragStartGeom.heightDp + (dyUpDp / 4f).roundToInt())
                            .coerceIn(KeyboardPrefs.MIN_KEY_HEIGHT_DP, KeyboardPrefs.MAX_KEY_HEIGHT_DP)
                        dragStartGeom.copy(heightDp = nextH)
                    }
                    EdgeMode.BOTTOM_OFFSET -> {
                        val nextBottom = (dragStartGeom.bottomOffsetDp + dyUpDp)
                            .coerceIn(0, KeyboardPrefs.MAX_BOTTOM_OFFSET_DP)
                        dragStartGeom.copy(bottomOffsetDp = nextBottom)
                    }
                    EdgeMode.LEFT_INSET -> {
                        val nextLeft = (dragStartGeom.leftInsetDp + dxDp)
                            .coerceIn(0, KeyboardPrefs.MAX_SIDE_INSET_DP)
                        dragStartGeom.copy(leftInsetDp = nextLeft)
                    }
                    EdgeMode.RIGHT_INSET -> {
                        val nextRight = (dragStartGeom.rightInsetDp - dxDp)
                            .coerceIn(0, KeyboardPrefs.MAX_SIDE_INSET_DP)
                        dragStartGeom.copy(rightInsetDp = nextRight)
                    }
                    EdgeMode.MOVE_4WAY -> {
                        val nextBottom = (dragStartGeom.bottomOffsetDp + dyUpDp)
                            .coerceIn(0, KeyboardPrefs.MAX_BOTTOM_OFFSET_DP)
                        val totalSide = dragStartGeom.leftInsetDp + dragStartGeom.rightInsetDp
                        if (totalSide > 0) {
                            val clampedLeft = (dragStartGeom.leftInsetDp + dxDp)
                                .coerceIn(0, totalSide.coerceAtMost(KeyboardPrefs.MAX_SIDE_INSET_DP * 2))
                            val newLeft = clampedLeft.coerceIn(0, KeyboardPrefs.MAX_SIDE_INSET_DP)
                            val newRight = (totalSide - newLeft).coerceIn(0, KeyboardPrefs.MAX_SIDE_INSET_DP)
                            dragStartGeom.copy(
                                bottomOffsetDp = nextBottom,
                                leftInsetDp = newLeft,
                                rightInsetDp = newRight
                            )
                        } else {
                            dragStartGeom.copy(bottomOffsetDp = nextBottom)
                        }
                    }
                }
                if (nextGeom != previewGeom) {
                    previewGeom = nextGeom
                    onPreviewGeometry(dragStartGeom, nextGeom)
                    updateHeightBadge(nextGeom)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.parent?.requestDisallowInterceptTouchEvent(false)
                val finalGeom = previewGeom
                onDragActiveChanged(false)
                onCommitGeometry(finalGeom)
                updateHeightBadge(finalGeom)
                return true
            }
        }
        return false
    }
}
