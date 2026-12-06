package com.example

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object KeyboardFeedbackManager {

    data class SoundOption(val id: String, val label: String)

    val soundOptions: List<SoundOption> = listOf(
        SoundOption("soft", "Gõ êm"),
        SoundOption("clicky", "Cơ học"),
        SoundOption("bubble", "Giọt nước"),
        SoundOption("typewriter", "Máy chữ"),
        SoundOption("custom", "Tự tải lên")
    )

    private const val CUSTOM_SOUND_FILENAME = "custom_keypress_sound.audio"
    private const val SAMPLE_RATE = 22050
    private val lock = Any()

    @Volatile
    private var soundPool: SoundPool? = null
    private val loadedSoundIds = mutableMapOf<String, Int>()
    private var loadedCustomVersion: Long = -1L
    private var customSoundPoolId: Int = 0

    // Cached feedback handler & vibrator metadata so keydown NEVER blocks UI thread on Binder/Settings IPC
    private val feedbackHandler: Handler by lazy {
        val thread = HandlerThread("LightKbFeedback", Thread.MAX_PRIORITY).apply { start() }
        Handler(thread.looper)
    }

    @Volatile
    private var vibratorInitialized = false
    @Volatile
    private var cachedVibrator: Vibrator? = null
    @Volatile
    private var cachedHasVibrator = false
    @Volatile
    private var cachedHasAmplitude = false
    @Volatile
    private var lastSettingsRefreshMs = 0L
    @Volatile
    private var cachedPreferTouchUsage = true

    private var cachedEffectKey = -1L
    private var cachedEffect: Any? = null
    private var cachedVibrationAttrsTouch: Any? = null
    private var cachedVibrationAttrsHw: Any? = null
    private val legacyAudioAttrs: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    fun customSoundFile(context: Context): File = File(context.filesDir, CUSTOM_SOUND_FILENAME)

    fun hasCustomSound(context: Context): Boolean = customSoundFile(context).let { it.exists() && it.length() > 0 }

    fun importCustomSoundUri(context: Context, uri: Uri): Result<String> {
        return try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(context, uri) ?: "Âm thanh tuỳ chỉnh"
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    total += n
                    if (total > 2 * 1024 * 1024) {
                        return Result.failure(Exception("Tệp âm thanh quá lớn (tối đa 2MB cho tiếng gõ phím)."))
                    }
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            } ?: return Result.failure(Exception("Không thể đọc tệp âm thanh đã chọn."))

            if (bytes.isEmpty()) {
                return Result.failure(Exception("Tệp âm thanh trống."))
            }

            val dest = customSoundFile(context)
            FileOutputStream(dest).use { it.write(bytes) }

            KeyboardPrefs.setCustomSoundName(context, displayName)
            KeyboardPrefs.setSoundPreset(context, "custom")
            KeyboardPrefs.setSoundEnabled(context, true)
            KeyboardPrefs.bumpSoundVersion(context)
            reloadCustomSoundLocked(context)

            Result.success(displayName)
        } catch (e: Throwable) {
            Result.failure(Exception(e.message ?: "Lỗi nhập âm thanh"))
        }
    }

    fun warmUp(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            ensureSoundPool(appCtx)
        }
        feedbackHandler.post {
            ensureVibratorCached(appCtx, forceRefreshSettings = true)
        }
    }

    fun playKeyFeedback(context: Context, anchorView: View? = null) {
        val soundOn = KeyboardPrefs.isSoundEnabled(context)
        val hapticOn = KeyboardPrefs.isHapticEnabled(context)
        if (!soundOn && !hapticOn) return

        val appCtx = context.applicationContext
        if (soundOn) {
            val volPct = KeyboardPrefs.getSoundVolumePct(appCtx)
            if (volPct > 0) {
                val presetId = KeyboardPrefs.getSoundPreset(appCtx)
                playSoundPresetFast(appCtx, presetId, volPct)
            }
        }
        if (hapticOn) {
            val durationMs = KeyboardPrefs.getHapticDurationMs(appCtx)
            if (!vibratorInitialized || cachedHasVibrator) {
                feedbackHandler.post {
                    vibrateForDuration(appCtx, durationMs)
                }
            } else if (anchorView != null) {
                performFallbackViewHaptic(anchorView)
            }
        }
    }

    fun previewSound(context: Context, presetId: String) {
        val appCtx = context.applicationContext
        val volPct = KeyboardPrefs.getSoundVolumePct(appCtx).coerceAtLeast(15)
        playSoundPresetFast(appCtx, presetId, volPct)
    }

    fun previewSoundWithVolume(context: Context, presetId: String, volumePct: Int) {
        if (volumePct <= 0) return
        playSoundPresetFast(context.applicationContext, presetId, volumePct)
    }

    fun previewHapticDuration(context: Context, durationMs: Int, anchorView: View? = null) {
        val appCtx = context.applicationContext
        if (!vibratorInitialized || cachedHasVibrator) {
            feedbackHandler.post {
                vibrateForDuration(appCtx, durationMs)
            }
        } else if (anchorView != null) {
            performFallbackViewHaptic(anchorView)
        }
    }

    fun previewHaptic(context: Context, strengthPct: Int, anchorView: View? = null) {
        val ms = (KeyboardPrefs.MIN_HAPTIC_DURATION_MS +
            ((strengthPct.coerceIn(10, 100) - 10) / 90f) *
            (KeyboardPrefs.MAX_HAPTIC_DURATION_MS - KeyboardPrefs.MIN_HAPTIC_DURATION_MS)).toInt()
        previewHapticDuration(context, ms, anchorView)
    }

    private fun performFallbackViewHaptic(anchorView: View) {
        runCatching {
            anchorView.isHapticFeedbackEnabled = true
            @Suppress("DEPRECATION")
            anchorView.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        }
    }

    private fun playSoundPresetFast(appCtx: Context, presetId: String, volumePct: Int) {
        val volScale = (volumePct.coerceIn(0, 100) / 100f)
        if (volScale <= 0f) return
        runCatching {
            val pool = soundPool ?: synchronized(lock) { ensureSoundPool(appCtx) } ?: return
            if (presetId == "custom") {
                val ver = KeyboardPrefs.getSoundVersion(appCtx)
                if (ver != loadedCustomVersion || customSoundPoolId == 0) {
                    synchronized(lock) {
                        if (ver != loadedCustomVersion || customSoundPoolId == 0) {
                            reloadCustomSoundLocked(appCtx)
                        }
                    }
                }
                val cid = customSoundPoolId
                if (cid != 0) {
                    val v = (0.95f * volScale).coerceIn(0.01f, 1.0f)
                    pool.play(cid, v, v, 1, 0, 1.0f)
                    return
                }
            }
            val fallbackId = when (presetId) {
                "soft", "clicky", "bubble", "typewriter" -> presetId
                else -> "soft"
            }
            val sid = loadedSoundIds[fallbackId] ?: 0
            if (sid != 0) {
                val base = if (fallbackId == "soft") 0.78f else 0.92f
                val v = (base * volScale).coerceIn(0.01f, 1.0f)
                pool.play(sid, v, v, 1, 0, 1.0f)
            }
        }
    }

    private fun ensureVibratorCached(appCtx: Context, forceRefreshSettings: Boolean = false) {
        if (!vibratorInitialized) {
            runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                cachedVibrator = vibrator
                cachedHasVibrator = vibrator?.hasVibrator() == true
                cachedHasAmplitude = if (cachedHasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.hasAmplitudeControl() == true
                } else {
                    false
                }
                vibratorInitialized = true
            }
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (forceRefreshSettings || now - lastSettingsRefreshMs > 10_000L)
        ) {
            lastSettingsRefreshMs = now
            val sysTouchEnabled = runCatching {
                Settings.System.getInt(
                    appCtx.contentResolver,
                    Settings.System.HAPTIC_FEEDBACK_ENABLED,
                    1
                )
            }.getOrDefault(1) != 0
            val touchIntensity = runCatching {
                Settings.System.getInt(
                    appCtx.contentResolver,
                    "touch_vibration_intensity",
                    -1
                )
            }.getOrDefault(-1)
            cachedPreferTouchUsage = sysTouchEnabled && touchIntensity != 0
        }
    }

    private fun vibrateForDuration(appCtx: Context, durationMsInput: Int) {
        val durationMs = durationMsInput
            .coerceIn(KeyboardPrefs.MIN_HAPTIC_DURATION_MS, KeyboardPrefs.MAX_HAPTIC_DURATION_MS)
            .toLong()
        runCatching {
            ensureVibratorCached(appCtx)
            val vibrator = cachedVibrator
            if (vibrator != null && cachedHasVibrator) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val hasAmp = cachedHasAmplitude
                    val amplitude = if (hasAmp) {
                        (120 + (durationMs * 1.35f).toInt()).coerceIn(120, 255)
                    } else {
                        VibrationEffect.DEFAULT_AMPLITUDE
                    }
                    val key = (durationMs shl 16) or (amplitude.toLong() and 0xFFFFL)
                    val effect = if (key == cachedEffectKey && cachedEffect is VibrationEffect) {
                        cachedEffect as VibrationEffect
                    } else {
                        VibrationEffect.createOneShot(durationMs, amplitude).also {
                            cachedEffectKey = key
                            cachedEffect = it
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val useTouch = cachedPreferTouchUsage
                        val attrs = if (useTouch) {
                            (cachedVibrationAttrsTouch as? VibrationAttributes)
                                ?: VibrationAttributes.Builder()
                                    .setUsage(VibrationAttributes.USAGE_TOUCH)
                                    .build()
                                    .also { cachedVibrationAttrsTouch = it }
                        } else {
                            (cachedVibrationAttrsHw as? VibrationAttributes)
                                ?: VibrationAttributes.Builder()
                                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                                    .build()
                                    .also { cachedVibrationAttrsHw = it }
                        }
                        vibrator.vibrate(effect, attrs)
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(effect, legacyAudioAttrs)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs, legacyAudioAttrs)
                }
            }
        }
    }

    private fun ensureSoundPool(appCtx: Context): SoundPool? {
        soundPool?.let { return it }
        val pool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(legacyAudioAttrs)
            .build()
        soundPool = pool

        for (opt in soundOptions) {
            if (opt.id == "custom") continue
            val wavFile = ensureSynthesizedWav(appCtx, opt.id)
            if (wavFile.exists()) {
                val sid = runCatching { pool.load(wavFile.absolutePath, 1) }.getOrDefault(0)
                if (sid != 0) loadedSoundIds[opt.id] = sid
            }
        }
        reloadCustomSoundLocked(appCtx)
        return pool
    }

    private fun reloadCustomSoundLocked(appCtx: Context) {
        val pool = soundPool ?: return
        if (customSoundPoolId != 0) {
            runCatching { pool.unload(customSoundPoolId) }
            customSoundPoolId = 0
        }
        val f = customSoundFile(appCtx)
        loadedCustomVersion = KeyboardPrefs.getSoundVersion(appCtx)
        if (f.exists() && f.length() > 0) {
            customSoundPoolId = runCatching { pool.load(f.absolutePath, 1) }.getOrDefault(0)
        }
    }

    private fun ensureSynthesizedWav(appCtx: Context, presetId: String): File {
        val dir = File(appCtx.cacheDir, "key_sounds")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "snd_${presetId}_v1.wav")
        if (target.exists() && target.length() > 44) return target

        val samples = when (presetId) {
            "clicky" -> synthesizeClicky()
            "bubble" -> synthesizeBubble()
            "typewriter" -> synthesizeTypewriter()
            else -> synthesizeSoftTap()
        }
        writeWav(target, samples)
        return target
    }

    private fun synthesizeSoftTap(): ShortArray {
        val count = (SAMPLE_RATE * 0.020).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 170.0)
            val wave = sin(2.0 * PI * 240.0 * t) * 0.75 + sin(2.0 * PI * 520.0 * t) * 0.25
            (wave * env * 18000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthesizeClicky(): ShortArray {
        val count = (SAMPLE_RATE * 0.024).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 210.0)
            val primary = sin(2.0 * PI * 1450.0 * t) * 0.55 + sin(2.0 * PI * 2900.0 * t) * 0.30
            val thump = sin(2.0 * PI * 320.0 * t) * 0.45 * exp(-t * 120.0)
            ((primary * env + thump) * 21000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthesizeBubble(): ShortArray {
        val count = (SAMPLE_RATE * 0.030).toInt()
        var phase = 0.0
        return ShortArray(count) { i ->
            val progress = i.toDouble() / count
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 480.0 + 620.0 * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = sin(PI * progress) * exp(-t * 45.0)
            (sin(phase) * env * 22000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthesizeTypewriter(): ShortArray {
        val count = (SAMPLE_RATE * 0.032).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 150.0)
            val transient = sin(2.0 * PI * 980.0 * t) * 0.5 +
                sin(2.0 * PI * 2150.0 * t) * 0.35 +
                sin(2.0 * PI * 185.0 * t) * 0.45
            (transient * env * 23000.0).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) pcmBytes.putShort(s)

        FileOutputStream(file).use { fos ->
            fos.write(header)
            fos.write(pcmBytes.array())
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.trim()?.takeIf { it.isNotEmpty() } else null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
