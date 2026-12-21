package com.chotodokan.app

import android.content.Context
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.local.SettingsStore
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.chip.Chip
import com.google.android.material.internal.CheckableImageButton
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * M11 accessibility pass, the part a JVM test can prove: every layout in the app is inflated
 * with the phone's text size at 1.3× and checked against docs/04-navigation-and-ui.md 4.3:
 * - text is at least 18sp and grows with the phone's text size (so it is set in sp, not dp);
 * - everything that can be tapped or typed in is at least 56dp high;
 * - everything that can be tapped says what it does, for TalkBack, in Bengali;
 * - pictures have a description or are hidden from TalkBack.
 * Whether the screens still fit at 1.3× on a small phone is checked on the emulator (CI job
 * "accessibility", .github/scripts/accessibility-tour.sh).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class LayoutAccessibilityTest {

    private val app: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyLayout_andTheMainScreen_meetSizeAndLabelRules_atLargeText() {
        withLargeTextActivity { activity ->
            val minTextPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, MIN_TEXT_SP, activity.resources.displayMetrics,
            )
            val minTextAtNormalSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, MIN_TEXT_SP, activity.resources.displayMetrics,
            )
            // Android 14 and newer grow large text less than small text (non-linear font scaling),
            // so 18sp at 1.3× is less than 1.3 times as big there; it must still grow.
            assertTrue("font scale 1.3 is not in effect", minTextPx > minTextAtNormalSizePx * 1.1f)

            val layouts = appLayouts()
            assertTrue("found only ${layouts.size} layouts", layouts.size >= 25)

            val problems = mutableListOf<String>()
            for ((name, id) in layouts) {
                if (name == "activity_main") continue // holds the NavHostFragment; checked below
                val root = activity.layoutInflater.inflate(id, FrameLayout(activity), false)
                Checker(activity, name, minTextPx, problems).check(root)
            }

            // The running main screen: toolbar, tabs and হোম.
            Checker(activity, "activity_main", minTextPx, problems)
                .check(activity.findViewById(android.R.id.content))
            val bottomNav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
            if (bottomNav.minimumHeight < dp(activity, MIN_TOUCH_DP)) {
                problems += "activity_main/bottomNav: lower than ${MIN_TOUCH_DP}dp"
            }
            for (i in 0 until bottomNav.menu.size()) {
                val title = bottomNav.menu.getItem(i).title?.toString().orEmpty()
                if (title.isBlank() || LATIN.containsMatchIn(title)) {
                    problems += "activity_main/bottomNav item $i: label \"$title\""
                }
            }
            assertEquals(problems.joinToString("\n"), emptyList<String>(), problems)
        }
    }

    @Test
    fun passwordEyeButton_isLargeAndSaysWhatItDoes() {
        withLargeTextActivity { activity ->
            val root = activity.layoutInflater.inflate(R.layout.fragment_login, FrameLayout(activity), false)
            val eye = root.allViews().filterIsInstance<CheckableImageButton>()
                .single { it.visibility == View.VISIBLE }

            assertEquals("পাসওয়ার্ড দেখান বা লুকান", eye.contentDescription?.toString())
            assertTrue(eye.minimumHeight >= dp(activity, MIN_TOUCH_DP))
        }
    }

    /** Opens the app logged in, with the phone's text size set to 1.3×. */
    private fun withLargeTextActivity(block: (MainActivity) -> Unit) {
        RuntimeEnvironment.setFontScale(FONT_SCALE)
        runBlocking { SettingsStore(app).setLoggedIn(true) }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            shadowOf(Looper.getMainLooper()).idle()
            scenario.onActivity(block)
        } finally {
            scenario.close()
        }
    }

    /** Every layout of the app (with nonTransitiveRClass, R.layout holds only the app's own). */
    private fun appLayouts(): List<Pair<String, Int>> =
        R.layout::class.java.fields.map { it.name to it.getInt(null) }.sortedBy { it.first }

    private class Checker(
        private val context: Context,
        private val layout: String,
        private val minTextPx: Float,
        private val problems: MutableList<String>,
    ) {
        private val minTouchPx = dp(context, MIN_TOUCH_DP)

        fun check(root: View) {
            visit(root, isRoot = true)
        }

        private fun visit(view: View, isRoot: Boolean) {
            if (view is BottomNavigationView) return // checked by its menu, see the test above
            if (isOurs(view)) checkView(view, isRoot)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i), isRoot = false)
            }
        }

        /**
         * Our own views are the ones our layouts name with an id; anything else counts only when
         * it shows (library parts such as an unused prefix text in a text box stay hidden).
         */
        private fun isOurs(view: View): Boolean =
            view.id in declaredIds(context) || view.visibility != View.GONE

        private fun checkView(view: View, isRoot: Boolean) {
            val where = "$layout/${idName(view)}"

            if (view is TextView) {
                val autoSize = TextViewCompat.getAutoSizeTextType(view) != TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE
                val smallest = if (autoSize) TextViewCompat.getAutoSizeMinTextSize(view).toFloat() else view.textSize
                if (smallest < minTextPx - 0.5f) {
                    problems += "$where: text ${smallest.toInt()}px is smaller than ${MIN_TEXT_SP}sp at 1.3×"
                }
            }

            val tappable = view.isClickable || view is EditText || view is Chip
            if (tappable) {
                val height = maxOf(view.minimumHeight.toFloat(), (view as? Chip)?.chipMinHeight ?: 0f)
                if (height < minTouchPx - 0.5f) {
                    problems += "$where: tap area ${height.toInt()}px is lower than ${MIN_TOUCH_DP}dp"
                }
                if (!hasLabel(view) && "$layout/${if (isRoot) "root" else idName(view)}" !in RUNTIME_LABELS) {
                    problems += "$where: nothing for TalkBack to read"
                }
            } else if (view is ImageView) {
                if (view.contentDescription.isNullOrBlank() &&
                    view.importantForAccessibility != View.IMPORTANT_FOR_ACCESSIBILITY_NO
                ) {
                    problems += "$where: picture without a description"
                }
            }

            val description = view.contentDescription?.toString().orEmpty()
            if (LATIN.containsMatchIn(description)) {
                problems += "$where: description \"$description\" is not in Bengali"
            }
        }

        private fun hasLabel(view: View): Boolean = when {
            !view.contentDescription.isNullOrBlank() -> true
            view is EditText -> !view.hint.isNullOrBlank()
            view is TextView -> view.text.isNotBlank()
            view is ViewGroup -> view.allViews().any { it is TextView && it !== view }
            else -> false
        }

        private fun idName(view: View): String =
            if (view.id == View.NO_ID) view.javaClass.simpleName
            else runCatching { context.resources.getResourceEntryName(view.id) }.getOrDefault("${view.id}")
    }

    private companion object {
        const val FONT_SCALE = 1.3f
        const val MIN_TEXT_SP = 18f
        const val MIN_TOUCH_DP = 56f
        val LATIN = Regex("[A-Za-z]")

        /** Tappable views whose words are set when the screen opens (the date, the quantity, the unit, the dialog's field, the picker's search box). */
        val RUNTIME_LABELS = setOf(
            "fragment_report/startDateButton",
            "fragment_home/chartStartButton",
            "fragment_home/chartEndButton",
            "item_invoice_list_header/invoiceStartButton",
            "item_invoice_list_header/invoiceEndButton",
            "fragment_report/endDateButton",
            "item_invoice_line/quantityButton",
            "item_unit_chip/root",
            "dialog_text_input/dialogInput",
            "fragment_pick_list/searchInput",
        )

        private var ids: Set<Int>? = null

        /** Ids that our own layout files declare (read from the source, the test runs in app/). */
        fun declaredIds(context: Context): Set<Int> = ids ?: run {
            val dir = File("src/main/res/layout")
            check(dir.isDirectory) { "layout sources not found from ${File(".").absolutePath}" }
            val names = dir.listFiles().orEmpty().flatMap { file ->
                Regex("""@\+id/(\w+)""").findAll(file.readText()).map { it.groupValues[1] }.toList()
            }.toSet()
            names.map { context.resources.getIdentifier(it, "id", context.packageName) }
                .filter { it != 0 }.toSet().also { ids = it }
        }

        fun dp(context: Context, value: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)

        fun View.allViews(): List<View> {
            val out = mutableListOf<View>()
            fun walk(v: View) {
                out += v
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(this)
            return out
        }
    }
}
