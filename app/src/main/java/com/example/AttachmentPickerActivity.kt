package com.example

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import java.io.ByteArrayOutputStream

class AttachmentPickerActivity : Activity() {

    companion object {
        const val EXTRA_KIND = "extra_picker_kind"
        const val KIND_IMAGE = "image"
        const val KIND_FILE = "file"

        private const val REQ_PICK_IMAGE = 2101
        private const val REQ_PICK_FILE = 2102
        private const val MAX_FILE_BYTES = 6 * 1024 * 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return

        val kind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_IMAGE
        if (kind == KIND_IMAGE) {
            launchImagePicker()
        } else {
            launchFilePicker()
        }
    }

    private fun launchImagePicker() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
            }
            startActivityForResult(intent, REQ_PICK_IMAGE)
        } catch (_: Throwable) {
            try {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(fallback, REQ_PICK_IMAGE)
            } catch (_: Throwable) {
                Toast.makeText(this, "Không thể mở bộ chọn ảnh.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun launchFilePicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "text/plain",
                        "text/markdown",
                        "text/csv"
                    )
                )
            }
            startActivityForResult(intent, REQ_PICK_FILE)
        } catch (_: Throwable) {
            try {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                startActivityForResult(fallback, REQ_PICK_FILE)
            } catch (_: Throwable) {
                Toast.makeText(this, "Không thể mở trình chọn tệp.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            finish()
            return
        }

        Thread {
            val res = when (requestCode) {
                REQ_PICK_IMAGE -> processImageUri(uri)
                REQ_PICK_FILE -> processFileUri(uri)
                else -> Result.failure(Exception("Yêu cầu không hợp lệ."))
            }
            runOnUiThread {
                res.fold(
                    onSuccess = { attachment ->
                        AiChatStore.addPendingAttachment(this, attachment)
                        Toast.makeText(this, "Đã đính kèm: ${attachment.label}", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(this, err.message ?: "Không thể đính kèm tệp.", Toast.LENGTH_LONG).show()
                    }
                )
                finish()
            }
        }.start()
    }

    private fun processImageUri(uri: Uri): Result<AiAttachmentData> {
        return try {
            val name = queryDisplayName(uri)
            val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(Exception("Không đọc được ảnh đã chọn."))
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return Result.failure(Exception("Ảnh không hợp lệ."))
            val maxDim = 1024
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val scale = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, w, h, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            scaled.recycle()
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            Result.success(
                AiAttachmentData(
                    kind = AiAttachmentKind.IMAGE,
                    label = name,
                    mimeType = "image/jpeg",
                    base64Data = b64
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Lỗi xử lý ảnh."))
        }
    }

    private fun processFileUri(uri: Uri): Result<AiAttachmentData> {
        return try {
            val name = queryDisplayName(uri)
            val mime = contentResolver.getType(uri)?.lowercase() ?: ""
            val lower = name.lowercase()
            when {
                mime.contains("wordprocessingml") || lower.endsWith(".docx") -> {
                    val txt = contentResolver.openInputStream(uri)?.use { SourceExtractor.extractDocxFromStream(it) }
                        ?: return Result.failure(Exception("Không thể đọc tệp DOCX."))
                    if (txt.isBlank()) return Result.failure(Exception("Tệp DOCX không có nội dung."))
                    Result.success(
                        AiAttachmentData(
                            kind = AiAttachmentKind.FILE,
                            label = name,
                            mimeType = "text/plain",
                            textContent = txt.take(24_000)
                        )
                    )
                }
                mime.startsWith("text/") || lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") -> {
                    val txt = contentResolver.openInputStream(uri)?.use { SourceExtractor.extractTxtFromStream(it) }
                        ?: return Result.failure(Exception("Không thể đọc tệp văn bản."))
                    if (txt.isBlank()) return Result.failure(Exception("Tệp văn bản đang trống."))
                    Result.success(
                        AiAttachmentData(
                            kind = AiAttachmentKind.FILE,
                            label = name,
                            mimeType = "text/plain",
                            textContent = txt.take(24_000)
                        )
                    )
                }
                mime.contains("pdf") || lower.endsWith(".pdf") -> {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return Result.failure(Exception("Không thể đọc tệp PDF."))
                    if (bytes.size > MAX_FILE_BYTES) {
                        return Result.failure(Exception("Tệp PDF vượt quá giới hạn 6MB cho chat nhanh."))
                    }
                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    Result.success(
                        AiAttachmentData(
                            kind = AiAttachmentKind.FILE,
                            label = name,
                            mimeType = "application/pdf",
                            base64Data = b64
                        )
                    )
                }
                else -> Result.failure(Exception("Chỉ hỗ trợ đính kèm PDF, DOCX, TXT, MD hoặc CSV."))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Lỗi xử lý tệp."))
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val v = cursor.getString(idx)
                        if (!v.isNullOrBlank()) return v
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "tep_dinh_kem" } ?: "tep_dinh_kem"
    }
}
