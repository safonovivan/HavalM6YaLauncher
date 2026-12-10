package com.haval.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View

class FloatingButtonView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A2A2A")
        setShadowLayer(8f * density, 0f, 4f * density, Color.parseColor("#99000000"))
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#33FFFFFF")
        strokeWidth = 1.5f * density
    }

    private val trianglePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#FF5722")
        strokeWidth = 3.5f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#66FFFFFF")
    }
    private var flashUntil = 0L

    fun flash() {
        flashUntil = SystemClock.uptimeMillis() + 140
        invalidate()
        postInvalidateDelayed(145)
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setAccentColor(color: Int) {
        trianglePaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val circleRadius = (width / 2f) * 0.82f

        canvas.drawCircle(cx, cy, circleRadius, bgPaint)
        canvas.drawCircle(cx, cy, circleRadius, borderPaint)

        val r = circleRadius * 0.55f
        val path = Path().apply {
            moveTo(cx - r * 0.8f, cy)
            lineTo(cx + r * 0.4f, cy - r * 0.9f)
            lineTo(cx + r * 0.4f, cy + r * 0.9f)
            close()
        }
        canvas.drawPath(path, trianglePaint)

        if (SystemClock.uptimeMillis() < flashUntil) {
            canvas.drawCircle(cx, cy, circleRadius, flashPaint)
        }
    }
}