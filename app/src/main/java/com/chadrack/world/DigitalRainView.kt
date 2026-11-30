package com.chadrack.world

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import java.util.Random

class DigitalRainView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent)
        typeface = Typeface.MONOSPACE
    }
    private val rnd = Random()
    private var cell = 0f
    private var drops = IntArray(0)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cell = 16f * resources.displayMetrics.density
        paint.textSize = cell
        val cols = (w / cell).toInt() + 1
        val rows = (h / cell).toInt() + 1
        drops = IntArray(cols) { rnd.nextInt(rows) }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cell <= 0f) return
        val rows = (height / cell).toInt() + 1
        for (i in drops.indices) {
            for (k in 0 until 8) {
                val row = drops[i] - k
                if (row < 0) continue
                val ch = if (((i * 31 + row * 17 + i * row) and 1) == 0) "0" else "1"
                paint.alpha = maxOf(0, 70 - k * 9)
                canvas.drawText(ch, i * cell, row * cell, paint)
            }
            drops[i]++
            if (drops[i] > rows + 8 && rnd.nextFloat() > 0.9f) drops[i] = 0
        }
        postInvalidateDelayed(90)
    }
}
