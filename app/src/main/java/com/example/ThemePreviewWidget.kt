package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

object ThemePreviewWidget {

    fun decodeThumbnailBitmap(file: File, maxDim: Int = 260): Bitmap? {
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
            })
        }.getOrNull()
    }

    fun buildMiniKeyboardCanvas(
        context: Context,
        palette: KeyboardTheme.Palette,
        bgPhotoFile: File?,
        isSelected: Boolean,
        cornerRadiusDp: Int
    ): FrameLayout {
        val dp = { v: Int -> GboardStyle.dp(context, v) }
        val cardRadius = dp(14)
        val strokeColor = if (isSelected) LightKeyboardUi.starGoldMain else palette.borderSubtle
        val strokePx = if (isSelected) dp(2) else dp(1)

        val frame = FrameLayout(context).apply {
            background = GboardStyle.rounded(palette.bgCanvas, cardRadius, strokeColor, strokePx)
        }

        if (bgPhotoFile != null) {
            val bmp = decodeThumbnailBitmap(bgPhotoFile)
            if (bmp != null) {
                val img = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(bmp)
                    setColorFilter(Color.argb(palette.bgScrimAlpha, 0, 0, 0))
                }
                frame.addView(img, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ))
            }
        }

        val miniRows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(7), dp(8), dp(7), dp(7))
        }

        val keyRadius = dp((cornerRadiusDp * 0.45f).toInt().coerceIn(2, 6))
        val keyFill = if (palette.keyBordersEnabled) {
            palette.bgKey
        } else {
            if (palette.isLight) Color.argb(40, 0, 0, 0) else Color.argb(48, 255, 255, 255)
        }

        // Row 1 & Row 2 mini key bars
        for (cols in listOf(9, 8)) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            repeat(cols) {
                r.addView(View(context).apply {
                    background = GboardStyle.rounded(keyFill, keyRadius)
                }, LinearLayout.LayoutParams(0, dp(9), 1f).apply {
                    marginStart = dp(1)
                    marginEnd = dp(1)
                })
            }
            miniRows.addView(r, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) })
        }

        // Bottom space + Enter dot row
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bottomRow.addView(View(context).apply {
            background = GboardStyle.rounded(palette.bgFuncKey.takeIf { it != Color.TRANSPARENT } ?: keyFill, keyRadius)
        }, LinearLayout.LayoutParams(0, dp(10), 1.3f).apply { marginEnd = dp(3) })

        bottomRow.addView(View(context).apply {
            background = GboardStyle.rounded(keyFill, keyRadius)
        }, LinearLayout.LayoutParams(0, dp(10), 4.2f).apply { marginEnd = dp(3) })

        bottomRow.addView(View(context).apply {
            background = GboardStyle.rounded(palette.bgEnterPill, dp(5))
        }, LinearLayout.LayoutParams(0, dp(10), 1.5f))

        miniRows.addView(bottomRow)
        frame.addView(miniRows, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        if (isSelected) {
            val badge = TextView(context).apply {
                text = "✓"
                setTextColor(Color.parseColor("#0B1D3A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = GboardStyle.circleState(LightKeyboardUi.starGoldMain, LightKeyboardUi.starGoldAmber)
            }
            frame.addView(badge, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(5)
                marginEnd = dp(5)
            })
        }

        return frame
    }

    class LivePreviewBanner(
        private val context: Context,
        private val compact: Boolean = false
    ) {
        val rootFrame = FrameLayout(context)
        private val bgImageView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        private val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        private val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        private val row3 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        private val symKey = TextView(context).apply {
            text = "?123"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            gravity = Gravity.CENTER
        }
        private val spaceKey = TextView(context).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            isSingleLine = true
            setPadding(dp(4), 0, dp(4), 0)
            gravity = Gravity.CENTER
        }
        private val enterKey = TextView(context).apply {
            text = "↵"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        private val letterKeys = mutableListOf<TextView>()

        private fun dp(v: Int): Int = GboardStyle.dp(context, v)

        init {
            rootFrame.addView(bgImageView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))

            val rowH = if (compact) dp(19) else dp(26)
            val bottomRowH = if (compact) dp(19) else dp(25)
            val rowGap = if (compact) dp(3) else dp(5)
            val colPad = if (compact) dp(6) else dp(8)

            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(colPad, colPad, colPad, colPad)
            }

            for (ch in listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")) {
                val k = TextView(context).apply {
                    text = ch
                    gravity = Gravity.CENTER
                }
                letterKeys.add(k)
                row1.addView(k, LinearLayout.LayoutParams(0, rowH, 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
            col.addView(row1, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = rowGap })

            row2.addView(View(context), LinearLayout.LayoutParams(0, rowH, 0.4f))
            for (ch in listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")) {
                val k = TextView(context).apply {
                    text = ch
                    gravity = Gravity.CENTER
                }
                letterKeys.add(k)
                row2.addView(k, LinearLayout.LayoutParams(0, rowH, 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
            row2.addView(View(context), LinearLayout.LayoutParams(0, rowH, 0.4f))
            col.addView(row2, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = rowGap })

            for (ch in listOf("⇧", "Z", "X", "C", "V", "B", "N", "M", "⌫")) {
                val k = TextView(context).apply {
                    text = ch
                    gravity = Gravity.CENTER
                }
                letterKeys.add(k)
                val w = if (ch == "⇧" || ch == "⌫") 1.35f else 1f
                row3.addView(k, LinearLayout.LayoutParams(0, rowH, w).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
            col.addView(row3, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = rowGap })

            val bottomRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            bottomRow.addView(symKey, LinearLayout.LayoutParams(0, bottomRowH, 1.4f))
            bottomRow.addView(spaceKey, LinearLayout.LayoutParams(0, bottomRowH, 4.2f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
            bottomRow.addView(enterKey, LinearLayout.LayoutParams(0, bottomRowH, 1.5f))
            col.addView(bottomRow)

            rootFrame.addView(col, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }

        private var lastBgVersion: Long = -1L
        private var cachedBgDrawable: Drawable? = null
        private var cachedPaletteSignature: String = ""

        fun updateFontSizeOnly(sp: Int) {
            val previewScaleSp = if (compact) {
                (8.5f + (sp - 14) * 0.55f).coerceIn(8.5f, 14.0f)
            } else {
                (10f + (sp - 14) * 0.62f).coerceIn(10f, 16.2f)
            }
            for (tv in letterKeys) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, previewScaleSp)
            }
        }

        fun bindCurrent() {
            val palette = KeyboardTheme.resolve(context)
            val fontId = KeyboardPrefs.getKeyFontFamily(context)
            val tf = KeyboardFonts.resolveTypeface(context, fontId)
            val fontSizeSp = KeyboardPrefs.getKeyFontSizeSp(context)
            val cornerDp = KeyboardPrefs.getKeyCornerRadiusDp(context)
            val bgVer = KeyboardPrefs.getBgImageVersion(context)

            updateFontSizeOnly(fontSizeSp)

            if (palette.hasBackgroundImage) {
                if (lastBgVersion != bgVer || cachedBgDrawable == null) {
                    cachedBgDrawable = KeyboardTheme.loadBackgroundDrawable(context)
                    lastBgVersion = bgVer
                }
                val bgDrawable = cachedBgDrawable
                if (bgDrawable is BitmapDrawable && bgDrawable.bitmap != null) {
                    bgImageView.setImageDrawable(bgDrawable)
                    bgImageView.visibility = View.VISIBLE
                    bgImageView.setColorFilter(Color.argb(palette.bgScrimAlpha, 0, 0, 0))
                } else {
                    bgImageView.setImageDrawable(null)
                    bgImageView.visibility = View.GONE
                }
            } else {
                cachedBgDrawable = null
                lastBgVersion = bgVer
                bgImageView.setImageDrawable(null)
                bgImageView.visibility = View.GONE
            }

            val styleSig = "${palette.bgCanvas}|${palette.bgKey}|${palette.bgFuncKey}|${palette.bgPill}|${palette.bgEnterPill}|${palette.textPrimary}|${palette.borderSubtle}|${palette.keyBordersEnabled}|$fontId|$cornerDp"
            if (styleSig == cachedPaletteSignature) {
                return
            }
            cachedPaletteSignature = styleSig

            val radiusPx = dp((cornerDp * 0.65f).toInt().coerceIn(3, 13))
            rootFrame.background = GboardStyle.rounded(palette.bgCanvas, dp(if (compact) 12 else 16), palette.borderSubtle, dp(1))

            val shadowDark = !palette.keyBordersEnabled && (!palette.isLight || palette.hasBackgroundImage)
            for (tv in letterKeys) {
                val isFunc = tv.text == "⇧" || tv.text == "⌫"
                val fill = if (isFunc) palette.bgFuncKey else palette.bgKey
                tv.background = GboardStyle.rounded(fill, radiusPx)
                tv.setTextColor(palette.textPrimary)
                tv.typeface = tf
                if (shadowDark) {
                    tv.setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
                } else {
                    tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                }
            }

            spaceKey.text = ""
            spaceKey.background = GboardStyle.rounded(palette.bgKey, radiusPx)
            spaceKey.setTextColor(palette.textPrimary)
            spaceKey.typeface = tf
            if (shadowDark) {
                spaceKey.setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
            } else {
                spaceKey.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }

            symKey.background = GboardStyle.rounded(palette.bgPill, dp(12))
            symKey.setTextColor(palette.fgPill)
            symKey.typeface = tf

            enterKey.background = GboardStyle.rounded(palette.bgEnterPill, dp(12))
            enterKey.setTextColor(palette.fgPill)
        }
    }
}
