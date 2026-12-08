package com.example

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Transparent host activity invoked exclusively by the Quick Settings "LightKeyboard" tile
 * to bring up the full KeyboardService IME anywhere on screen without altering pin state.
 */
class QuickShowImeActivity : Activity() {

    companion object {
        const val EXTRA_PIN_MODE_LAUNCH = "extra_pin_mode_launch"

        @Volatile
        private var activeInstance: QuickShowImeActivity? = null

        fun isHostActive(): Boolean = activeInstance?.let { !it.isPinHandoffTrampoline } == true

        fun handoffToMessengerAfterPin() {
            val inst = activeInstance ?: return
            KeyboardService.requestShowAfterTileCollapse()
            KeyboardService.activeInstance?.scheduleTileShowWatchdog()
            inst.runOnUiThread {
                if (!inst.isFinishing && !inst.isDestroyed) {
                    inst.finishCleanly(hideIme = false)
                }
            }
        }

        fun notifyImeHiddenIfNeeded() {
            val inst = activeInstance ?: return
            inst.runOnUiThread {
                if (!inst.isFinishing && !inst.isDestroyed) {
                    inst.finishCleanly(hideIme = false)
                }
            }
        }
    }

    private lateinit var hostEditText: EditText
    private lateinit var topBar: LinearLayout
    private var hasShownPickerForDefault = false
    private var pendingShowRunnable: Runnable? = null
    private var isPinHandoffTrampoline = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = this

        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)

        if (!isLightKeyboardEnabled()) {
            Toast.makeText(
                this,
                "Hãy bật LightKeyboard trong Cài đặt bàn phím",
                Toast.LENGTH_LONG
            ).show()
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Throwable) {
            }
            finishCleanly(hideIme = false)
            return
        }

        val pinModeLaunch = intent?.getBooleanExtra(EXTRA_PIN_MODE_LAUNCH, false) == true
        val canDirectPinHandoff = pinModeLaunch &&
            KeyboardService.activeInstance != null &&
            isLightKeyboardDefault() &&
            (TouchCopyAccessibilityService.instance != null || PinnedKeyboardOverlayService.canDrawOverlays(this))
        if (canDirectPinHandoff) {
            isPinHandoffTrampoline = true
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            )
            setContentView(View(this).apply { setBackgroundColor(Color.TRANSPARENT) })
            overridePendingTransition(0, 0)
            return
        }

        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        )

        val palette = KeyboardTheme.resolve(this)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            setOnClickListener { finishCleanly() }
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(palette.bgSurface, dp(16), palette.borderSubtle, dp(1))
            setPadding(dp(12), dp(8), dp(10), dp(8))
            elevation = dp(8).toFloat()
            alpha = 0f
            isClickable = true
        }

        hostEditText = EditText(this).apply {
            hint = "Nhập nhanh..."
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = null
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val hasText = !s.isNullOrEmpty()
                    topBar.alpha = if (hasText) 1f else 0f
                }
            })
        }
        topBar.addView(hostEditText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        val btnCopy = Button(this).apply {
            text = "Chép"
            isAllCaps = false
            setTextColor(palette.fgPill)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(palette.bgPill, palette.bgPillPressed, dp(12))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener {
                val txt = hostEditText.text?.toString().orEmpty()
                if (txt.isNotEmpty()) {
                    try {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("LightKeyboard", txt))
                        ClipboardStore(this@QuickShowImeActivity).apply { load(); add(txt) }
                        Toast.makeText(this@QuickShowImeActivity, "Đã sao chép", Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {
                    }
                    hostEditText.setText("")
                }
            }
        }
        topBar.addView(btnCopy, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) })

        val btnClose = Button(this).apply {
            text = "Đóng"
            isAllCaps = false
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            background = GboardStyle.stateRounded(palette.bgTile, palette.bgTilePressed, dp(12))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { finishCleanly() }
        }
        topBar.addView(btnClose)

        root.addView(topBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            topMargin = dp(44)
        })

        setContentView(root)
        hostEditText.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        if (isPinHandoffTrampoline) {
            KeyboardService.requestShowAfterTileCollapse()
            KeyboardService.activeInstance?.scheduleTileShowWatchdog()
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    finishCleanly(hideIme = false)
                }
            }
            return
        }
        scheduleShowIme()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (isPinHandoffTrampoline) return
        if (hasFocus) {
            if (!isLightKeyboardDefault() && !hasShownPickerForDefault) {
                hasShownPickerForDefault = true
                try {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                } catch (_: Throwable) {
                }
            }
            scheduleShowIme()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!isPinHandoffTrampoline) {
            scheduleShowIme()
        }
    }

    override fun onDestroy() {
        if (::hostEditText.isInitialized) {
            pendingShowRunnable?.let { hostEditText.removeCallbacks(it) }
        }
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun scheduleShowIme() {
        if (!::hostEditText.isInitialized) return
        pendingShowRunnable?.let { hostEditText.removeCallbacks(it) }
        val r = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            hostEditText.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            @Suppress("DEPRECATION")
            imm?.showSoftInput(hostEditText, InputMethodManager.SHOW_FORCED)
        }
        pendingShowRunnable = r
        hostEditText.post(r)
        hostEditText.postDelayed(r, 80L)
    }

    private fun isLightKeyboardEnabled(): Boolean {
        if (KeyboardService.activeInstance != null) return true
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        return try {
            if (imm.enabledInputMethodList.any { it.packageName == packageName }) {
                true
            } else {
                val raw = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_INPUT_METHODS) ?: ""
                raw.contains(packageName)
            }
        } catch (_: Throwable) {
            true
        }
    }

    private fun isLightKeyboardDefault(): Boolean {
        return try {
            val cur = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
            val expectedShort = ComponentName(this, KeyboardService::class.java).flattenToShortString()
            val expectedFull = ComponentName(this, KeyboardService::class.java).flattenToString()
            cur == expectedShort || cur == expectedFull || cur.startsWith("$packageName/")
        } catch (_: Throwable) {
            true
        }
    }

    private fun finishCleanly(hideIme: Boolean = true) {
        if (hideIme) {
            try {
                if (::hostEditText.isInitialized) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(hostEditText.windowToken, 0)
                }
            } catch (_: Throwable) {
            }
        }
        finish()
        overridePendingTransition(0, 0)
    }

    private fun dp(v: Int): Int = GboardStyle.dp(this, v)
}
