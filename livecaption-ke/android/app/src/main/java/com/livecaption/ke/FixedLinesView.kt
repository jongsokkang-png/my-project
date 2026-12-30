package com.livecaption.ke

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.ceil

/**
 * 높이가 정확히 [lines]줄로 고정된 자막 뷰.
 * 텍스트는 아래쪽에 맞춰 그려지고, 넘치는 윗줄은 잘려서 보이지 않는다 → 내용 양과 무관하게 박스 크기가 변하지 않음.
 */
class FixedLinesView(ctx: Context) : View(ctx) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(4f, 1.5f, 1.5f, Color.BLACK)
    }
    private var layout: StaticLayout? = null
    private var lineHeightPx = 0f

    var text: String = ""
        set(v) { if (field != v) { field = v; layout = null; invalidate() } }

    var lines: Int = 2
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }

    var textSizePx: Float
        get() = paint.textSize
        set(v) {
            if (paint.textSize != v) {
                paint.textSize = v
                lineHeightPx = 0f
                layout = null
                requestLayout(); invalidate()
            }
        }

    var textColor: Int
        get() = paint.color
        set(v) { paint.color = v; invalidate() }

    private fun build(text: CharSequence, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, maxOf(1, width))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(0f, 1f)
            .build()

    fun lineHeight(): Float {
        if (lineHeightPx == 0f) {
            val l = build("가A\n가A", 10000)
            lineHeightPx = (l.getLineTop(2) - l.getLineTop(1)).toFloat().takeIf { it > 0 } ?: (paint.textSize * 1.3f)
        }
        return lineHeightPx
    }

    fun boxHeight(): Int = ceil(lineHeight() * lines).toInt() + paddingTop + paddingBottom

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), boxHeight())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { layout = null }

    override fun onDraw(canvas: Canvas) {
        val w = width - paddingLeft - paddingRight
        if (w <= 0) return
        val l = layout ?: build(text, w).also { layout = it }
        canvas.save()
        canvas.clipRect(paddingLeft, paddingTop, width - paddingRight, height - paddingBottom)
        canvas.translate(paddingLeft.toFloat(), (height - paddingBottom - l.height).toFloat())
        l.draw(canvas)
        canvas.restore()
    }
}
