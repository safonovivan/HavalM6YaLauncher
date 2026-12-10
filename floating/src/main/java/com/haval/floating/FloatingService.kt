package com.haval.floating

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs

class FloatingService : AccessibilityService() {

    companion object {
        const val LAUNCHER_PACKAGE = "com.haval.yamlauncher"
    }

    private lateinit var windowManager: WindowManager
    private var button: FloatingButtonView? = null
    private lateinit var params: WindowManager.LayoutParams

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false
    private var launcherVisible = false
    private var touchable = true

    private val handler = Handler(Looper.getMainLooper())

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateAppearance()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        launcherVisible = isLauncherForeground()
        addButton()
        val filter = IntentFilter().apply { addAction(FloatingPrefs.ACTION_UPDATE) }
        registerReceiver(updateReceiver, filter)
        handler.post { syncVisibility() }
    }

    override fun onDestroy() {
        try { unregisterReceiver(updateReceiver) } catch (_: Exception) {}
        try {
            button?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        button = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()
        if (pkg != null) {
            launcherVisible = pkg == LAUNCHER_PACKAGE
            syncVisibility()
        }
    }

    override fun onInterrupt() {}

    private fun addButton() {
        button = FloatingButtonView(this).apply {
            setAccentColor(FloatingPrefs.accentArgb(this@FloatingService))
        }
        val b = button ?: return

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val sizePx = (FloatingPrefs.sizeDp(this@FloatingService) * resources.displayMetrics.density).toInt()
        params.width = sizePx
        params.height = sizePx

        val metrics = resources.displayMetrics
        val savedX = FloatingPrefs.x(this@FloatingService, 200)
        val savedY = FloatingPrefs.y(this@FloatingService, 200)
        params.x = savedX.coerceIn(0, (metrics.widthPixels - sizePx).coerceAtLeast(0))
        params.y = savedY.coerceIn(0, (metrics.heightPixels - sizePx).coerceAtLeast(0))

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isDragging) return false
                button?.playSoundEffect(SoundEffectConstants.CLICK)
                performAction(FloatingPrefs.action(this@FloatingService, "single"))
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isDragging) return false
                button?.playSoundEffect(SoundEffectConstants.CLICK)
                performAction(FloatingPrefs.action(this@FloatingService, "double"))
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (isDragging) return
                button?.playSoundEffect(SoundEffectConstants.CLICK)
                performAction(FloatingPrefs.action(this@FloatingService, "long"))
            }
        })

        b.setOnTouchListener { _, event ->
            if (!touchable) return@setOnTouchListener false
            detector.onTouchEvent(event)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    b.flash()
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        isDragging = true
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        windowManager.updateViewLayout(b, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        FloatingPrefs.setPosition(this@FloatingService, params.x, params.y)
                        isDragging = false
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(b, params)
        } catch (_: Exception) {}
        updateAppearance()
    }

    private fun launchAssignedApp() {
        val pkg = FloatingPrefs.appPackage(this) ?: return
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
        }
    }

    private fun performAction(action: Int) {
        when (action) {
            FloatingPrefs.ACTION_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            FloatingPrefs.ACTION_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            FloatingPrefs.ACTION_RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            FloatingPrefs.ACTION_APP -> launchAssignedApp()
        }
    }

    private fun updateAppearance() {
        val b = button ?: return
        b.setAccentColor(FloatingPrefs.accentArgb(this))
        val sizePx = (FloatingPrefs.sizeDp(this) * resources.displayMetrics.density).toInt()
        params.width = sizePx
        params.height = sizePx
        val alphaPercent = FloatingPrefs.alpha(this)
        val enabled = FloatingPrefs.enabled(this)
        if (enabled && !launcherVisible) {
            touchable = true
            b.alpha = alphaPercent / 100f
            b.isClickable = true
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            touchable = false
            b.alpha = 0f
            b.isClickable = false
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (b.parent != null) {
            try { windowManager.updateViewLayout(b, params) } catch (_: Exception) {}
        }
    }

    private fun isLauncherForeground(): Boolean = try {
        val root = rootInActiveWindow ?: windows.firstOrNull { it.isFocused }?.root
        root?.packageName?.toString() == LAUNCHER_PACKAGE
    } catch (t: Throwable) {
        false
    }

    private fun syncVisibility() {
        launcherVisible = launcherVisible || isLauncherForeground()
        updateAppearance()
    }
}