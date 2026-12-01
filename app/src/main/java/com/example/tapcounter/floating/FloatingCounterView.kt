package com.example.tapcounter.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.min

/**
 * The floating pad: a round button or a tall strip. One touch = one count.
 * Dragging moves it (unless [positionLocked]; then every touch counts the moment it lands).
 */
class FloatingCounterView(context: Context) : View(context) {

    var strip: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var showNumber: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var positionLocked: Boolean = false

    var onTap: (() -> Unit)? = null
    /** Gets how many pixels the finger moved since the last call (dx, dy). */
    var onDrag: ((Int, Int) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null

    private var number = 0
    private var progress = 0f
    private var pressedNow = false

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    private var extraFinger = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0x40FFFFFF
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFF4BA591.toInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()

    /** Shows the number inside the ring and the ring progress (0f..1f). */
    fun show(number: Int, progress: Float) {
        this.number = number
        this.progress = progress.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        bgPaint.color = if (pressedNow) COLOR_PRESSED else COLOR_NORMAL
        if (strip) drawStrip(canvas, w, h) else drawBubble(canvas, w, h)
    }

    private fun drawBubble(canvas: Canvas, w: Float, h: Float) {
        val r = min(w, h) / 2f
        canvas.drawCircle(w / 2f, h / 2f, r, bgPaint)
        val stroke = r * 0.16f
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        val inset = stroke / 2f + r * 0.05f
        rect.set(inset, inset, w - inset, h - inset)
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (progress > 0f) canvas.drawArc(rect, -90f, 360f * progress, false, arcPaint)
        if (showNumber) {
            val text = number.toString()
            val size = if (text.length >= 3) r * 0.62f else r * 0.85f
            drawCentered(canvas, text, w / 2f, h / 2f, size)
        }
    }

    private fun drawStrip(canvas: Canvas, w: Float, h: Float) {
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, w / 2f, w / 2f, bgPaint)
        val pad = w * 0.5f
        val top = if (showNumber) w * 1.25f else pad
        val bottom = h - pad
        val x = w / 2f
        val stroke = w * 0.14f
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke
        if (bottom > top) {
            canvas.drawLine(x, top, x, bottom, trackPaint)
            if (progress > 0f) {
                val fillTop = bottom - (bottom - top) * progress
                canvas.drawLine(x, fillTop, x, bottom, arcPaint)
            }
        }
        if (showNumber) {
            val text = number.toString()
            val size = if (text.length >= 3) w * 0.36f else w * 0.5f
            drawCentered(canvas, text, w / 2f, w * 0.7f, size)
        }
    }

    private fun drawCentered(canvas: Canvas, text: String, cx: Float, cy: Float, size: Float) {
        textPaint.textSize = size
        val fm = textPaint.fontMetrics
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                lastX = e.rawX
                lastY = e.rawY
                moved = false
                extraFinger = false
                pressedNow = true
                invalidate()
                if (positionLocked) onTap?.invoke() // fastest: count on touch-down
            }
            MotionEvent.ACTION_MOVE -> {
                if (!positionLocked && !extraFinger) {
                    if (!moved && hypot(e.rawX - downX, e.rawY - downY) > slop) moved = true
                    if (moved) {
                        onDrag?.invoke((e.rawX - lastX).toInt(), (e.rawY - lastY).toInt())
                        lastX = e.rawX
                        lastY = e.rawY
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger on the pad: count it too, and never treat this touch as a drag.
                extraFinger = true
                onTap?.invoke()
            }
            MotionEvent.ACTION_UP -> {
                pressedNow = false
                invalidate()
                if (!positionLocked && !extraFinger) {
                    if (moved) onDragEnd?.invoke() else onTap?.invoke()
                } else if (moved) {
                    onDragEnd?.invoke()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedNow = false
                invalidate()
                if (moved) onDragEnd?.invoke()
            }
        }
        return true
    }

    private companion object {
        val COLOR_NORMAL = 0xE6141C26.toInt()
        val COLOR_PRESSED = 0xE62E3E52.toInt()
    }
}
