package com.chotodokan.app.ui.guide

import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import com.chotodokan.app.R
import com.chotodokan.app.data.local.GuidePreferences
import java.lang.ref.WeakReference

/**
 * Starts a screen's tips the first time it opens while the tips are on (A20). It watches the
 * activity's screens, so the screens themselves need no tip code: [GuideTours] says what each
 * one's tips point at. The tips wait for a screen to finish loading and to settle, and close
 * (to show again later) when the screen goes away.
 */
class GuideController(
    private val activity: FragmentActivity,
    private val prefs: GuidePreferences,
) {
    private var current: WeakReference<Fragment>? = null
    private var pending: Runnable? = null
    private var pendingView: View? = null
    private var dialog: GuideDialog? = null

    /** While true no tips start, for example while the restore notice is showing. */
    var paused: Boolean = false
        set(value) {
            field = value
            if (!value) current?.get()?.let(::schedule)
        }

    private val callbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
            if (GuideTours.forFragment(f) == null) return
            current = WeakReference(f)
            schedule(f)
        }

        override fun onFragmentPaused(fm: FragmentManager, f: Fragment) {
            if (current?.get() !== f) return
            cancelPending()
            dialog?.interrupt()
        }

        override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) {
            if (current?.get() === f) cancelPending()
        }
    }

    fun attach() {
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(callbacks, true)
    }

    private fun schedule(fragment: Fragment) {
        cancelPending()
        val tour = GuideTours.forFragment(fragment) ?: return
        if (paused || dialog?.isShowing == true || !prefs.enabled.value || prefs.isSeen(tour.key)) return
        val root = fragment.view ?: return
        val startedAt = System.currentTimeMillis()
        val check = object : Runnable {
            override fun run() {
                pending = null
                if (!fragment.isResumed || fragment.view == null) return
                val ready = tour.readyId?.let { id -> root.findViewById<View>(id)?.isShown } ?: true
                if (!ready && System.currentTimeMillis() - startedAt < MAX_WAIT_MS) {
                    pending = this
                    root.postDelayed(this, POLL_MS)
                    return
                }
                start(fragment, tour)
            }
        }
        pending = check
        pendingView = root
        root.postDelayed(check, FIRST_DELAY_MS)
    }

    private fun cancelPending() {
        pending?.let { pendingView?.removeCallbacks(it) }
        pending = null
        pendingView = null
    }

    private fun start(fragment: Fragment, tour: GuideTour) {
        if (paused || !prefs.enabled.value || prefs.isSeen(tour.key) || dialog?.isShowing == true) return
        val find = { id: Int -> fragment.view?.findViewById<View>(id) ?: activity.findViewById<View>(id) }
        if (tour.steps.none { step -> find(step.target)?.let(GuideDialog::isUsable) == true }) return
        val guide = GuideDialog(activity, tour.steps, find) { end -> onEnd(tour, end) }
        dialog = guide
        guide.show()
    }

    private fun onEnd(tour: GuideTour, end: GuideEnd) {
        dialog = null
        when (end) {
            GuideEnd.FINISHED, GuideEnd.CLOSED -> prefs.markSeen(tour.key)
            GuideEnd.TURNED_OFF -> {
                prefs.markSeen(tour.key)
                prefs.setEnabled(false)
                Toast.makeText(activity, R.string.guide_turned_off, Toast.LENGTH_LONG).show()
            }
            GuideEnd.INTERRUPTED -> Unit
        }
    }

    private companion object {
        /** Lets the screen draw and its first data arrive before the first tip. */
        const val FIRST_DELAY_MS = 600L
        const val POLL_MS = 250L
        const val MAX_WAIT_MS = 5_000L
    }
}
