package com.chotodokan.app.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.chotodokan.app.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The home graph (A20): one bar a day (or a week, or a month), oldest on the left. It fills the
 * width it is given, on any phone, and keeps its height to a share of the screen so the graph
 * and the buttons under it stay in view. The picked bar is solid with its label in bold; the
 * others are light bars with a dark outline. Labels that do not fit side by side are thinned
 * out from the newest bar back. A tap on a bar picks it ([onBarSelected]).
 * Draws only; what to show comes from [HomeViewModel] through [setBars].
 */
class SalesChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Called with the index of the bar the owner tapped. */
    var onBarSelected: ((Int) -> Unit)? = null

    private var bars: List<GraphBar> = emptyList()
    private var selected = -1

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val regular = ResourcesCompat.getFont(context, R.font.noto_sans_bengali_regular)
    private val bold = ResourcesCompat.getFont(context, R.font.noto_sans_bengali_bold) ?: Typeface.DEFAULT_BOLD

    private val primary = ContextCompat.getColor(context, R.color.brand_primary)
    private val light = ContextCompat.getColor(context, R.color.brand_primary_container)

    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary }
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = light }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = primary
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.outline)
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textAlign = Paint.Align.CENTER
        // 18sp (docs/04 §4.3), so it grows with the phone's text size like every other text.
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SP, resources.displayMetrics)
        typeface = regular
    }
    private val rect = RectF()

    init {
        isFocusable = false
    }

    fun setBars(newBars: List<GraphBar>, newSelected: Int) {
        val sizeChanged = newBars.size != bars.size
        bars = newBars
        selected = newSelected
        if (sizeChanged) requestLayout()
        invalidate()
    }

    private fun labelHeight(): Float {
        val metrics = labelPaint.fontMetrics
        return metrics.descent - metrics.ascent
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        // Bars take about 42% of the width, kept between 96dp and 200dp and to at most a fifth of
        // the screen's height, so a small phone in landscape still shows the whole graph.
        val screenCap = resources.displayMetrics.heightPixels * MAX_SCREEN_SHARE
        val barArea = (width * WIDTH_RATIO).coerceIn(dp(MIN_BAR_AREA_DP), dp(MAX_BAR_AREA_DP))
            .let { min(it, max(screenCap, dp(MIN_BAR_AREA_DP))) }
        val wanted = (barArea + dp(LABEL_GAP_DP) + labelHeight() + dp(TOP_ROOM_DP)).roundToInt() + paddingTop + paddingBottom
        setMeasuredDimension(width, resolveSize(wanted, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty()) return
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val slot = (right - left) / bars.size
        val labelHeight = labelHeight()
        val baseline = height - paddingBottom - labelHeight - dp(LABEL_GAP_DP)
        val top = paddingTop + dp(TOP_ROOM_DP)
        val barArea = max(baseline - top, 0f)
        val maxSales = bars.maxOf { it.salesPaisa }.coerceAtLeast(1L)
        val barWidth = min(slot * BAR_SHARE, dp(MAX_BAR_WIDTH_DP))
        val radius = min(barWidth / 4, dp(6f))
        outlinePaint.strokeWidth = min(dp(1.5f), barWidth / 4)

        // Labels that do not fit side by side (many bars, or large text on a narrow phone) show
        // every [every]th bar, counted back from the newest; the picked bar's label always shows,
        // and the thinned-out labels next to it make room for it.
        labelPaint.typeface = bold
        val widest = bars.maxOf { labelPaint.measureText(it.label) } + dp(LABEL_GAP_DP)
        val every = ceil(widest / slot).toInt().coerceAtLeast(1)

        canvas.drawLine(left, baseline, right, baseline, baselinePaint)
        bars.forEachIndexed { i, bar ->
            val center = left + slot * (i + 0.5f)
            val share = bar.salesPaisa.toFloat() / maxSales
            val barHeight = max(barArea * share, if (bar.salesPaisa > 0) dp(MIN_SALE_BAR_DP) else dp(ZERO_BAR_DP))
            rect.set(center - barWidth / 2, baseline - barHeight, center + barWidth / 2, baseline)
            if (i == selected) {
                canvas.drawRoundRect(rect, radius, radius, selectedPaint)
            } else {
                canvas.drawRoundRect(rect, radius, radius, lightPaint)
                rect.inset(outlinePaint.strokeWidth / 2, outlinePaint.strokeWidth / 2)
                canvas.drawRoundRect(rect, radius, radius, outlinePaint)
            }
            val onGrid = (bars.lastIndex - i) % every == 0
            val showLabel = i == selected || (onGrid && abs(i - selected) >= every)
            if (showLabel) {
                val isPicked = i == selected
                labelPaint.typeface = if (isPicked) bold else regular
                labelPaint.color = if (isPicked) primary else ContextCompat.getColor(context, R.color.text_secondary)
                // Kept inside the graph, so the first and last labels ("আজ") are never cut at the edge.
                val half = labelPaint.measureText(bar.label) / 2
                val x = center.coerceIn(left + half, max(left + half, right - half))
                canvas.drawText(bar.label, x, baseline + dp(LABEL_GAP_DP) - labelPaint.fontMetrics.ascent, labelPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bars.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val slot = (width - paddingLeft - paddingRight).toFloat() / bars.size
                val index = ((event.x - paddingLeft) / slot).toInt().coerceIn(0, bars.lastIndex)
                performClick()
                onBarSelected?.invoke(index)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private companion object {
        const val LABEL_SP = 18f
        const val WIDTH_RATIO = 0.42f
        const val MIN_BAR_AREA_DP = 96f
        const val MAX_BAR_AREA_DP = 200f
        const val MAX_SCREEN_SHARE = 0.2f
        const val LABEL_GAP_DP = 6f
        const val TOP_ROOM_DP = 4f
        const val BAR_SHARE = 0.62f
        const val MAX_BAR_WIDTH_DP = 44f
        const val MIN_SALE_BAR_DP = 6f
        const val ZERO_BAR_DP = 2f
    }
}
