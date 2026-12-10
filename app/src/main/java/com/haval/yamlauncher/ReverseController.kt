package com.haval.yamlauncher

import android.os.Handler

class ReverseController(
    private val handler: Handler,
    private val currentSource: () -> Int,
    private val isPlaying: (Int) -> Boolean,
    private val pause: (Int) -> Unit,
    private val resume: (Int) -> Unit,
    private val onPlayingIcon: (Boolean) -> Unit
) {
    private var engaged = false
    private var savedSource: Int? = null
    private var resumeWanted = false
    private var restore: Runnable? = null

    fun handle(gear: String?) {
        if (gear == null) return
        if (gear == "R") {
            if (engaged) return
            cancel()
            engaged = true
            savedSource = currentSource()
            resumeWanted = isPlaying(currentSource())
            RadioLog.d("R: suspend source=" + currentSource() + " resume=" + resumeWanted)
            pause(currentSource())
            onPlayingIcon(false)
            return
        }
        if (!engaged) return
        engaged = false
        val sourceToResume = savedSource
        val shouldResume = resumeWanted
        savedSource = null
        resumeWanted = false
        cancel()
        if (!shouldResume || sourceToResume == null || sourceToResume != currentSource()) return
        val task = Runnable {
            restore = null
            if (engaged || sourceToResume != currentSource()) return@Runnable
            RadioLog.d("R: restore source=" + sourceToResume)
            resume(sourceToResume)
            onPlayingIcon(true)
        }
        restore = task
        handler.postDelayed(task, REVERSE_RESTORE_MS)
    }

    fun cancel() {
        restore?.let { handler.removeCallbacks(it) }
        restore = null
    }

    private companion object {
        const val REVERSE_RESTORE_MS = 600L
    }
}
