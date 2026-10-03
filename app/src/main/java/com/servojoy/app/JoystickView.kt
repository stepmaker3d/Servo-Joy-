package com.servojoy.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Joystick circular. Entrega x e y de -100 a 100 (y positivo = FRENTE).
 */
class JoystickView(context: Context) : View(context) {

    var aoMover: ((Int, Int) -> Unit)? = null

    private var kx = 0f
    private var ky = 0f
    private var tocando = false
    private val dens = resources.displayMetrics.density

    private val pBase = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF161B22.toInt() }
    private val pBorda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * dens
        color = 0xFF30363D.toInt()
    }
    private val pLinha = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * dens
        color = 0xFF30363D.toInt()
    }
    private val pTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8B949E.toInt()
        textSize = 12f * dens
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val pBola = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun raio(): Float = min(width, height) * 0.42f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = raio()
        val margem = 18f * dens
        val meioTexto = (pTexto.descent() + pTexto.ascent()) / 2f

        canvas.drawCircle(cx, cy, r, pBase)
        canvas.drawCircle(cx, cy, r, pBorda)
        canvas.drawLine(cx - r, cy, cx + r, cy, pLinha)
        canvas.drawLine(cx, cy - r, cx, cy + r, pLinha)

        canvas.drawText("FRENTE", cx, cy - r + margem - meioTexto, pTexto)
        canvas.drawText("TRÁS", cx, cy + r - margem - meioTexto, pTexto)

        canvas.save()
        canvas.rotate(-90f, cx - r + margem, cy)
        canvas.drawText("ESQ", cx - r + margem, cy - meioTexto, pTexto)
        canvas.restore()

        canvas.save()
        canvas.rotate(90f, cx + r - margem, cy)
        canvas.drawText("DIR", cx + r - margem, cy - meioTexto, pTexto)
        canvas.restore()

        pBola.color = if (tocando) 0xFF2F81F7.toInt() else 0xFF3D4651.toInt()
        canvas.drawCircle(cx + kx * r, cy + ky * r, r * 0.36f, pBola)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = raio()
        if (r <= 0f) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                var dx = (e.x - width / 2f) / r
                var dy = (e.y - height / 2f) / r
                val m = hypot(dx, dy)
                if (m > 1f) {
                    dx /= m
                    dy /= m
                }
                kx = dx
                ky = dy
                tocando = true
                parent?.requestDisallowInterceptTouchEvent(true)
                notificar()
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetar()
        }
        return true
    }

    fun resetar() {
        kx = 0f
        ky = 0f
        tocando = false
        notificar()
        invalidate()
    }

    private fun converter(v: Float): Int =
        if (abs(v) < 0.06f) 0 else (v * 100f).roundToInt().coerceIn(-100, 100)

    private fun notificar() {
        aoMover?.invoke(converter(kx), converter(-ky))   // para cima = frente (+)
    }
}
