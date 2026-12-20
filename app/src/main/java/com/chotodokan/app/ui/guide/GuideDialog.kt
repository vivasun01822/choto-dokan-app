package com.chotodokan.app.ui.guide

import android.app.Activity
import android.app.Dialog
import android.graphics.Rect
import android.graphics.RectF
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.chotodokan.app.R
import com.chotodokan.app.domain.BanglaDigits

/** How a screen's tips ended. */
enum class GuideEnd {
    /** The owner went through every tip. */
    FINISHED,

    /** Back closed the tips. */
    CLOSED,

    /** "টিপ আর দেখাবেন না": the tips are turned off everywhere. */
    TURNED_OFF,

    /** The screen went away first (the app went to the background, for example); shown again later. */
    INTERRUPTED,
}

/**
 * Shows one screen's tips one after the other (A20) in a full-screen window over the app. Each
 * tip scrolls its view into sight, darkens the rest and says what the view is for. A tip whose
 * view has gone by then is skipped. The window does nothing to the screen under it.
 */
class GuideDialog(
    activity: Activity,
    private val steps: List<GuideStep>,
    private val findTarget: (Int) -> View?,
    private val onEnd: (GuideEnd) -> Unit,
) {
    private val dialog = Dialog(activity, R.style.Theme_ChotoDokan_Guide)
    private val overlay = LayoutInflater.from(dialog.context)
        .inflate(R.layout.view_guide_tip, FrameLayout(dialog.context), false) as GuideOverlayView
    private val stepText: TextView = overlay.findViewById(R.id.guideStepText)
    private val tipText: TextView = overlay.findViewById(R.id.guideText)
    private val nextButton: TextView = overlay.findViewById(R.id.guideNextButton)
    private val activityDecor: View = activity.window.decorView
    private var index = -1
    private var ended = false

    init {
        dialog.setContentView(overlay)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.window?.setTitle(activity.getString(R.string.guide_window_title))
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnCancelListener { end(GuideEnd.CLOSED) }
        nextButton.setOnClickListener { showFrom(index + 1) }
        overlay.findViewById<View>(R.id.guideOffButton).setOnClickListener { end(GuideEnd.TURNED_OFF) }
    }

    val isShowing: Boolean get() = dialog.isShowing && !ended

    fun show() {
        dialog.show()
        showFrom(0)
    }

    /** Closes the tips without counting them as seen (the screen went away). */
    fun interrupt() = end(GuideEnd.INTERRUPTED)

    private fun showFrom(start: Int) {
        if (ended) return
        var next = start
        while (next < steps.size && findTarget(steps[next].target)?.let(::isUsable) != true) next++
        if (next >= steps.size) {
            end(GuideEnd.FINISHED)
            return
        }
        index = next
        val target = findTarget(steps[next].target) ?: return
        val count = BanglaDigits.toBangla(steps.size)
        stepText.text = dialog.context.getString(R.string.guide_step_count, BanglaDigits.toBangla(next + 1), count)
        tipText.setText(steps[next].text)
        nextButton.setText(if (isLast(next)) R.string.guide_done_button else R.string.guide_next_button)
        // Scroll the view into sight first, then point at where it ended up.
        target.requestRectangleOnScreen(Rect(0, 0, target.width, target.height), true)
        overlay.setHole(null)
        overlay.postDelayed({ if (!ended && index == next) overlay.setHole(rectOf(target)) }, SCROLL_SETTLE_MS)
    }

    /** True when no later tip has a view to point at. */
    private fun isLast(at: Int): Boolean =
        (at + 1 until steps.size).none { findTarget(steps[it].target)?.let(::isUsable) == true }

    /** The visible part of [target], in the overlay's coordinates. */
    private fun rectOf(target: View): RectF? {
        val visible = Rect()
        if (!target.isAttachedToWindow || !target.getGlobalVisibleRect(visible)) return null
        val decor = IntArray(2).also(activityDecor::getLocationOnScreen)
        val layer = IntArray(2).also(overlay::getLocationOnScreen)
        visible.offset(decor[0] - layer[0], decor[1] - layer[1])
        return RectF(visible)
    }

    private fun end(how: GuideEnd) {
        if (ended) return
        ended = true
        if (dialog.isShowing) dialog.dismiss()
        onEnd(how)
    }

    companion object {
        private const val SCROLL_SETTLE_MS = 250L

        /** A view a tip can point at: on screen (or scrollable to) and laid out. */
        fun isUsable(view: View): Boolean = view.isAttachedToWindow && view.isShown && view.width > 0 && view.height > 0
    }
}
