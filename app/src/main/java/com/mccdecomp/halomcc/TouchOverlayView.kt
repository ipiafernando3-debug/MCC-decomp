package com.mccdecomp.halomcc

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

class TouchOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface TouchControlListener {
        fun onMoveChanged(x: Float, y: Float)
        fun onCameraDelta(dx: Float, dy: Float)
        fun onActionButton(actionName: String, pressed: Boolean)
    }

    var listener: TouchControlListener? = null

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 20, 30, 45)
        style = Paint.Style.FILL
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 90, 190, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val stickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 90, 190, 255)
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var leftCenterX = 0f
    private var leftCenterY = 0f
    private var leftRadius = 135f
    private var stickX = 0f
    private var stickY = 0f
    private var leftPointerId = -1

    private var cameraPointerId = -1
    private var lastCamX = 0f
    private var lastCamY = 0f

    private data class ActionBtn(
        val id: String,
        val label: String,
        val rect: RectF,
        var pressed: Boolean = false,
        var pointerId: Int = -1
    )

    private val buttons = mutableListOf<ActionBtn>()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()

        leftRadius = min(wf, hf) * 0.17f
        leftCenterX = wf * 0.16f
        leftCenterY = hf * 0.72f
        stickX = leftCenterX
        stickY = leftCenterY

        val btnSize = min(wf, hf) * 0.11f
        val gap = btnSize * 0.25f
        val rightBaseX = wf * 0.88f
        val rightBaseY = hf * 0.76f

        buttons.clear()
        // Disparar (grande, abajo-derecha)
        buttons.add(
            ActionBtn(
                "FIRE", "DISPARAR",
                RectF(
                    rightBaseX - btnSize * 1.4f,
                    rightBaseY - btnSize * 0.6f,
                    rightBaseX + btnSize * 0.3f,
                    rightBaseY + btnSize * 1.1f
                )
            )
        )
        // Saltar
        buttons.add(
            ActionBtn(
                "JUMP", "SALTAR",
                RectF(
                    rightBaseX - btnSize * 2.5f - gap,
                    rightBaseY + btnSize * 0.1f,
                    rightBaseX - btnSize * 1.5f - gap,
                    rightBaseY + btnSize * 1.1f
                )
            )
        )
        // Recargar
        buttons.add(
            ActionBtn(
                "RELOAD", "RECARGA",
                RectF(
                    rightBaseX - btnSize * 2.5f - gap,
                    rightBaseY - btnSize * 1.0f - gap,
                    rightBaseX - btnSize * 1.5f - gap,
                    rightBaseY - gap
                )
            )
        )
        // Cambiar arma
        buttons.add(
            ActionBtn(
                "SWAP_WEAPON", "ARMA",
                RectF(
                    rightBaseX - btnSize * 1.3f,
                    rightBaseY - btnSize * 1.8f - gap,
                    rightBaseX - btnSize * 0.3f,
                    rightBaseY - btnSize * 0.8f - gap
                )
            )
        )
        // Granadas
        buttons.add(
            ActionBtn(
                "GRENADE", "GRANADA",
                RectF(
                    wf * 0.12f,
                    hf * 0.34f,
                    wf * 0.12f + btnSize * 1.1f,
                    hf * 0.34f + btnSize * 0.9f
                )
            )
        )
        // Acción / Linterna
        buttons.add(
            ActionBtn(
                "ACTION", "ACCIÓN",
                RectF(
                    wf * 0.25f,
                    hf * 0.34f,
                    wf * 0.25f + btnSize * 1.1f,
                    hf * 0.34f + btnSize * 0.9f
                )
            )
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Joystick izquierdo
        canvas.drawCircle(leftCenterX, leftCenterY, leftRadius, basePaint)
        canvas.drawCircle(leftCenterX, leftCenterY, leftRadius, strokePaint)
        canvas.drawCircle(stickX, stickY, leftRadius * 0.38f, stickPaint)

        // Botones de acción
        for (btn in buttons) {
            val fill = if (btn.pressed) {
                Paint(basePaint).apply { color = Color.argb(170, 90, 190, 255) }
            } else {
                basePaint
            }
            canvas.drawRoundRect(btn.rect, 24f, 24f, fill)
            canvas.drawRoundRect(btn.rect, 24f, 24f, strokePaint)
            canvas.drawText(
                btn.label,
                btn.rect.centerX(),
                btn.rect.centerY() + (textPaint.textSize * 0.35f),
                textPaint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)
        val x = event.getX(index)
        val y = event.getY(index)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val hitBtn = buttons.firstOrNull { it.rect.contains(x, y) && it.pointerId == -1 }
                if (hitBtn != null) {
                    hitBtn.pointerId = pointerId
                    hitBtn.pressed = true
                    listener?.onActionButton(hitBtn.id, true)
                    invalidate()
                    return true
                }

                if (leftPointerId == -1 && hypot(x - leftCenterX, y - leftCenterY) <= leftRadius * 1.35f) {
                    leftPointerId = pointerId
                    updateStick(x, y)
                    invalidate()
                    return true
                }

                if (cameraPointerId == -1 && x > width * 0.35f) {
                    cameraPointerId = pointerId
                    lastCamX = x
                    lastCamY = y
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val px = event.getX(i)
                    val py = event.getY(i)

                    if (pid == leftPointerId) {
                        updateStick(px, py)
                    } else if (pid == cameraPointerId) {
                        val dx = px - lastCamX
                        val dy = py - lastCamY
                        lastCamX = px
                        lastCamY = py
                        listener?.onCameraDelta(dx, dy)
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val releasedBtn = buttons.firstOrNull { it.pointerId == pointerId }
                if (releasedBtn != null) {
                    releasedBtn.pointerId = -1
                    releasedBtn.pressed = false
                    listener?.onActionButton(releasedBtn.id, false)
                    invalidate()
                }

                if (pointerId == leftPointerId) {
                    leftPointerId = -1
                    stickX = leftCenterX
                    stickY = leftCenterY
                    listener?.onMoveChanged(0f, 0f)
                    invalidate()
                }

                if (pointerId == cameraPointerId) {
                    cameraPointerId = -1
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateStick(px: Float, py: Float) {
        val dx = px - leftCenterX
        val dy = py - leftCenterY
        val dist = hypot(dx, dy)
        val maxR = leftRadius * 0.75f

        if (dist > maxR && dist > 0f) {
            stickX = leftCenterX + (dx / dist) * maxR
            stickY = leftCenterY + (dy / dist) * maxR
        } else {
            stickX = px
            stickY = py
        }

        val normX = ((stickX - leftCenterX) / maxR).coerceIn(-1f, 1f)
        val normY = ((stickY - leftCenterY) / maxR).coerceIn(-1f, 1f)
        listener?.onMoveChanged(normX, normY)
    }
}
