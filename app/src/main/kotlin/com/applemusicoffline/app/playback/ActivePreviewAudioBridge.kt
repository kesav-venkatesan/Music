package com.applemusicoffline.app.playback

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight bridge guaranteeing strict mutual exclusion between the main ExoPlayer
 * (local / Telegram / OneDrive / Telegram Bot songs) and Global Search's 30-second Demo preview player.
 */
object ActivePreviewAudioBridge {
    private val mainHandler = Handler(Looper.getMainLooper())
    val previewGeneration = AtomicLong(0L)

    @Volatile
    var stopDemoPreview: (() -> Unit)? = null

    fun nextGeneration(): Long = previewGeneration.incrementAndGet()

    fun stopActiveDemoPreview() {
        previewGeneration.incrementAndGet()
        val cb = stopDemoPreview ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { cb.invoke() }
        } else {
            mainHandler.post { runCatching { cb.invoke() } }
        }
    }
}
