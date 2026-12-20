package com.chotodokan.app.ui.guide

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chotodokan.app.R
import kotlin.math.max
import kotlin.math.min

/**
 * The tips' full-screen layer (A20): darkens the screen except around the view a tip is about,
 * outlines that view, and puts the tip's card below it, or above it when there is more room
 * there. On a small phone where neither side has room, the card goes at the bottom of the screen.
 * Draws only; [GuideDialog] says what to point at.
 */
class GuideOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    /** The view the current tip is about, in this layer's coordinates; null for none. */
    private var hole: RectF? = null

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DIM }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.brand_primary_container)
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val path = Path()

    init {
        setWillNotDraw(false)
    }

    private val card: View get() = findViewById(R.id.guideCard)

    /** Points at [rect] (this layer's coordinates), or at nothing. */
    fun setHole(rect: RectF?) {
        hole = rect?.let {
            RectF(it).apply {
                inset(-dp(HOLE_PADDING_DP), -dp(HOLE_PADDING_DP))
                intersect(0f, 0f, width.toFloat(), height.toFloat())
            }
        }
        requestLayout()
        invalidate()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val card = card
        val insets = ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val gap = dp(GAP_DP)
        val safeTop = (insets?.top ?: 0) + gap
        val safeBottom = height - (insets?.bottom ?: 0) - gap
        val cardHeight = card.measuredHeight
        val hole = hole
        val cardTop = if (hole == null) {
            (height - cardHeight) / 2f
        } else {
            val below = safeBottom - (hole.bottom + gap)
            val above = (hole.top - gap) - safeTop
            when {
                cardHeight <= below -> hole.bottom + gap
                cardHeight <= above -> hole.top - gap - cardHeight
                else -> safeBottom - cardHeight
            }
        }
        val clamped = max(safeTop, min(cardTop, safeBottom - cardHeight))
        card.layout(card.left, clamped.toInt(), card.right, clamped.toInt() + cardHeight)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        val hole = hole
        if (hole != null) path.addRoundRect(hole, dp(CORNER_DP), dp(CORNER_DP), Path.Direction.CW)
        canvas.drawPath(path, dimPaint)
        if (hole != null) canvas.drawRoundRect(hole, dp(CORNER_DP), dp(CORNER_DP), ringPaint)
    }

    /** Taps on the dark part do nothing: the tip's own buttons move on or close it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    private companion object {
        const val DIM = 0xB3000000.toInt()
        const val HOLE_PADDING_DP = 6f
        const val CORNER_DP = 12f
        const val GAP_DP = 12f
    }
}
