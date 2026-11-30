package com.chadrack.world

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

class LogoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val neon = ContextCompat.getColor(context, R.color.accent)
    private val neon2 = ContextCompat.getColor(context, R.color.accent2)

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = neon
    }
    private val shieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = neon
    }
    private val lockStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = neon2
    }
    private val lockFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = neon2
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = neon
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 2f * 0.9f
        val glow = r * 0.10f
        val stroke = maxOf(2f, r * 0.045f)

        for (p in listOf(ringPaint, shieldPaint, lockStroke, lockFill)) {
            p.strokeWidth = stroke
            p.setShadowLayer(glow, 0f, 0f, p.color)
        }

        canvas.drawCircle(cx, cy, r, ringPaint)
        canvas.drawCircle(cx, cy, r * 0.66f, ringPaint)

        if (r > 80f) {
            textPaint.textSize = r * 0.17f
            textPaint.setShadowLayer(glow, 0f, 0f, neon)

            val topR = r * 0.77f
            val topPath = Path()
            topPath.addArc(RectF(cx - topR, cy - topR, cx + topR, cy + topR), 180f, 180f)
            val topLen = Math.PI.toFloat() * topR
            val topW = textPaint.measureText("CHADRACK")
            canvas.drawTextOnPath("CHADRACK", topPath, (topLen - topW) / 2f, 0f, textPaint)

            val botR = r * 0.90f
            val botPath = Path()
            botPath.addArc(RectF(cx - botR, cy - botR, cx + botR, cy + botR), 180f, -180f)
            val botLen = Math.PI.toFloat() * botR
            val botW = textPaint.measureText("WORLD")
            canvas.drawTextOnPath("WORLD", botPath, (botLen - botW) / 2f, 0f, textPaint)
        }

        val s = r * 0.5f
        val shield = Path()
        shield.moveTo(cx, cy - s)
        shield.lineTo(cx + s * 0.85f, cy - s * 0.65f)
        shield.lineTo(cx + s * 0.85f, cy + s * 0.1f)
        shield.quadTo(cx + s * 0.85f, cy + s * 0.75f, cx, cy + s)
        shield.quadTo(cx - s * 0.85f, cy + s * 0.75f, cx - s * 0.85f, cy + s * 0.1f)
        shield.lineTo(cx - s * 0.85f, cy - s * 0.65f)
        shield.close()
        canvas.drawPath(shield, shieldPaint)

        val body = RectF(cx - s * 0.32f, cy - s * 0.05f, cx + s * 0.32f, cy + s * 0.45f)
        canvas.drawRoundRect(body, s * 0.08f, s * 0.08f, lockFill)

        val shackle = RectF(cx - s * 0.2f, cy - s * 0.45f, cx + s * 0.2f, cy - s * 0.05f)
        canvas.drawArc(shackle, 180f, 180f, false, lockStroke)
        canvas.drawLine(cx - s * 0.2f, cy - s * 0.25f, cx - s * 0.2f, cy - s * 0.05f, lockStroke)
        canvas.drawLine(cx + s * 0.2f, cy - s * 0.25f, cx + s * 0.2f, cy - s * 0.05f, lockStroke)
    }
}
