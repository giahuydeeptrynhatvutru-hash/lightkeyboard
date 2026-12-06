package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable

object GboardStyle {
    val bgCanvas = Color.parseColor("#131314")
    val bgSurface = Color.parseColor("#1B1C1F")
    val bgTile = Color.parseColor("#242529")
    val bgTilePressed = Color.parseColor("#35373D")
    val bgKey = Color.parseColor("#2D2E31")
    val bgKeyPressed = Color.parseColor("#44474E")
    val bgFuncKey = Color.parseColor("#202124")
    val bgFuncPressed = Color.parseColor("#35373C")
    val bgPill = Color.parseColor("#C2D4FF")
    val bgPillPressed = Color.parseColor("#A5C0FC")
    val bgEnterPill = Color.parseColor("#D3E3FD")
    val bgEnterPressed = Color.parseColor("#B6D0FB")
    val fgPill = Color.parseColor("#0B1D3A")
    val accentBlue = Color.parseColor("#4A80F5")
    val accentBlueSoft = Color.parseColor("#8AB4F8")
    val accentBluePressed = Color.parseColor("#3B6DE0")
    val accentTeal = Color.parseColor("#0D9488")
    val accentPurple = Color.parseColor("#7C3AED")
    val textPrimary = Color.parseColor("#E8EAED")
    val textSecondary = Color.parseColor("#9AA0A6")
    val borderSubtle = Color.parseColor("#3C4043")
    val errorBg = Color.parseColor("#3F1D1D")
    val errorText = Color.parseColor("#FCA5A5")

    fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    fun rounded(
        fillColor: Int,
        radiusPx: Int,
        strokeColor: Int = 0,
        strokePx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(fillColor)
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }
    }

    fun stateRounded(
        normalColor: Int,
        pressedColor: Int,
        radiusPx: Int,
        strokeColor: Int = 0,
        strokePx: Int = 0
    ): StateListDrawable {
        return StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed),
                rounded(pressedColor, radiusPx, strokeColor, strokePx)
            )
            addState(
                intArrayOf(),
                rounded(normalColor, radiusPx, strokeColor, strokePx)
            )
        }
    }

    fun circleState(normalColor: Int, pressedColor: Int, strokeColor: Int = 0, strokePx: Int = 0): StateListDrawable {
        return StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed),
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pressedColor)
                    if (strokePx > 0) setStroke(strokePx, strokeColor)
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(normalColor)
                    if (strokePx > 0) setStroke(strokePx, strokeColor)
                }
            )
        }
    }
}
