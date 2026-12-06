package com.example

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings

class OverlayPermissionActivity : Activity() {

    companion object {
        const val EXTRA_ACTION = "extra_overlay_action"
        const val ACTION_SHOW_PINNED = "show_pinned"
        const val ACTION_TOGGLE_PINNED = "toggle_pinned"
        private const val REQ_OVERLAY_PERMISSION = 4091
    }

    private var pendingAction: String = ACTION_SHOW_PINNED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAction = intent?.getStringExtra(EXTRA_ACTION) ?: ACTION_SHOW_PINNED

        if (canDrawOverlaysCompat()) {
            executeGrantedAction()
            finish()
            overridePendingTransition(0, 0)
            return
        }

        val themeCtx = android.view.ContextThemeWrapper(
            this,
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        )
        AlertDialog.Builder(themeCtx)
            .setTitle("Ghim bàn phím trên màn hình")
            .setMessage("Cho phép LightKeyboard hiển thị trên các ứng dụng khác để ghim bàn phím luôn hiện trên màn hình và bật nhanh từ thanh trạng thái.")
            .setPositiveButton("Cấp quyền") { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivityForResult(intent, REQ_OVERLAY_PERMISSION)
                } else {
                    executeGrantedAction()
                    finish()
                }
            }
            .setNegativeButton("Huỷ") { _, _ ->
                KeyboardPrefs.setKeyboardPinned(this, false)
                KeyboardQuickTileService.requestTileUpdate(this)
                finish()
                overridePendingTransition(0, 0)
            }
            .setOnCancelListener {
                KeyboardPrefs.setKeyboardPinned(this, false)
                KeyboardQuickTileService.requestTileUpdate(this)
                finish()
                overridePendingTransition(0, 0)
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_OVERLAY_PERMISSION) {
            if (canDrawOverlaysCompat()) {
                executeGrantedAction()
            } else {
                KeyboardPrefs.setKeyboardPinned(this, false)
                KeyboardQuickTileService.requestTileUpdate(this)
            }
            finish()
            overridePendingTransition(0, 0)
        }
    }

    private fun canDrawOverlaysCompat(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
    }

    private fun executeGrantedAction() {
        when (pendingAction) {
            ACTION_TOGGLE_PINNED -> PinnedKeyboardOverlayService.togglePin(this)
            else -> PinnedKeyboardOverlayService.showOverlay(this)
        }
    }
}
