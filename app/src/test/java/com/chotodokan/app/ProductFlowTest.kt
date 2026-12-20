package com.chotodokan.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.DialogInterface
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.local.ImageImportResult
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.value
import com.chotodokan.app.testutil.TestImages
import com.chotodokan.app.ui.product.VoiceInput
import com.chotodokan.app.ui.product.VoiceInputTest
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * Milestone 3 acceptance flows on the JVM, on API 26 and 35, with the app's real file database
 * and photo folder. Camera and gallery apps cannot run here: photos are put in place through
 * [ImageStore] the way the form does. See docs/05-milestones.md for what this does not cover.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun addProductThroughForm_isListed_andSurvivesRestart() {
        val activity = launch()
        activity.openProductsTab()
        assertEquals(context.getString(R.string.product_list_empty), activity.text(R.id.emptyText))

        activity.findViewById<View>(R.id.newProductButton).performClick()
        idle()
        assertEquals(R.id.productFormFragment, activity.navController().currentDestination?.id)
        activity.input(R.id.nameInput, "চায়ের কাপ")
        activity.input(R.id.salePriceInput, "১২০")
        activity.input(R.id.costPriceInput, "৯০")
        activity.findViewById<View>(R.id.saveButton).performClick()

        waitUntil { activity.navController().currentDestination?.id == R.id.productListFragment }
        waitUntil { activity.rows().isNotEmpty() }
        assertEquals("চায়ের কাপ", activity.rows().single().text(R.id.productName))
        assertEquals("৳১২০ / পিস", activity.rows().single().text(R.id.productPrice))

        scenario?.close()
        val reopened = launch()
        reopened.openProductsTab()
        waitUntil { reopened.rows().isNotEmpty() }
        assertEquals("চায়ের কাপ", reopened.rows().single().text(R.id.productName))
    }

    @Test
    fun productWithPhoto_showsPhotoAfterRestart_andPlaceholderWhenFileIsDeleted() {
        val photo = runBlocking {
            (container.imageStore.importPhoto(TestImages.jpeg(context, 1200, 900)) as ImageImportResult.Saved).fileName
        }
        runBlocking { container.productRepository.add("প্লেট", 8_000, 6_000, imageFile = photo).value() }

        val activity = launch()
        activity.openProductsTab()
        waitUntil { activity.rows().isNotEmpty() }
        val thumbnail = activity.rows().single().findViewById<ImageView>(R.id.productPhoto)
        waitUntil { thumbnail.drawable is BitmapDrawable }
        assertEquals(context.getString(R.string.product_photo_description), thumbnail.contentDescription)

        // Delete the photo file by hand, then open the app again: placeholder, no crash.
        scenario?.close()
        assertTrue(File(File(context.filesDir, ImageStore.DIRECTORY), photo).delete())
        val reopened = launch()
        reopened.openProductsTab()
        waitUntil { reopened.rows().isNotEmpty() }
        val row = reopened.rows().single()
        idle()
        val placeholder = row.findViewById<ImageView>(R.id.productPhoto)
        assertFalse(placeholder.drawable is BitmapDrawable)
        assertEquals(context.getString(R.string.product_no_photo_description), placeholder.contentDescription)

        // The form shows the placeholder and says the photo was not found.
        row.performClick()
        idle()
        waitUntil { reopened.findViewById<View>(R.id.photoMissingText).visibility == View.VISIBLE }
        assertEquals(context.getString(R.string.product_photo_missing), reopened.text(R.id.photoMissingText))
        assertFalse(reopened.findViewById<ImageView>(R.id.photoView).drawable is BitmapDrawable)
    }

    @Test
    fun search_filtersByName() {
        runBlocking {
            container.productRepository.add("চায়ের কাপ", 12_000, 9_000).value()
            container.productRepository.add("প্লেট", 8_000, 6_000).value()
        }
        val activity = launch()
        activity.openProductsTab()
        waitUntil { activity.rows().size == 2 }

        activity.input(R.id.searchInput, "কাপ")
        waitUntil { activity.rows().size == 1 }
        assertEquals("চায়ের কাপ", activity.rows().single().text(R.id.productName))

        activity.input(R.id.searchInput, "চামচ")
        waitUntil { activity.rows().isEmpty() }
        assertEquals(context.getString(R.string.product_list_no_match), activity.text(R.id.emptyText))
    }

    @Test
    fun archive_movesProductToArchivedList_andRestoreBringsItBack() {
        runBlocking { container.productRepository.add("প্লেট", 8_000, 6_000).value() }
        val activity = launch()
        activity.openProductsTab()
        waitUntil { activity.rows().size == 1 }

        activity.rows().single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.archiveButton).visibility == View.VISIBLE }
        activity.findViewById<View>(R.id.archiveButton).performClick()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.productListFragment }
        waitUntil { activity.rows().isEmpty() }

        activity.findViewById<View>(R.id.showArchivedButton).performClick()
        idle()
        assertEquals(R.id.archivedProductsFragment, activity.navController().currentDestination?.id)
        waitUntil { activity.rows().size == 1 }
        activity.rows().single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.restoreButton).visibility == View.VISIBLE }
        activity.findViewById<View>(R.id.restoreButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.archivedProductsFragment }
        waitUntil { activity.rows().isEmpty() }

        activity.navController().popBackStack()
        idle()
        waitUntil { activity.rows().size == 1 }
    }

    // --- voice entry (Milestone 7) ---

    @Test
    fun voiceEntry_fillsNameAndSalePrice_andTheUserSaves() {
        VoiceInputTest.installRecognizer(context)
        val activity = launch()
        activity.openProductsTab()
        activity.findViewById<View>(R.id.newProductButton).performClick()
        idle()
        assertEquals(context.getString(R.string.product_voice_button), activity.text(R.id.voiceButton))

        activity.findViewById<View>(R.id.voiceButton).performClick()
        idle()
        val request = shadowOf(activity).nextStartedActivityForResult
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, request.intent.action)
        assertEquals(VoiceInput.LANGUAGE, request.intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(context.getString(R.string.product_voice_prompt), request.intent.getStringExtra(RecognizerIntent.EXTRA_PROMPT))

        val answer = Intent().putStringArrayListExtra(
            RecognizerIntent.EXTRA_RESULTS,
            arrayListOf("লাল বালতি একশো বিশ টাকা", "লাল বালতি ১২০ টাকা"),
        )
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_OK, answer)
        waitUntil { activity.text(R.id.nameInput) == "লাল বালতি" }

        // Filled, shown, not saved: the user checks and confirms.
        assertEquals("১২০", activity.text(R.id.salePriceInput))
        assertEquals("", activity.text(R.id.costPriceInput))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.voiceResultBox).visibility)
        assertEquals("শুনেছি: “লাল বালতি একশো বিশ টাকা”", activity.text(R.id.voiceHeardText))
        assertEquals(
            "বসানো হয়েছে: নাম আর বিক্রি দাম। দেখে নিন, বাকিটা হাতে লিখুন, ঠিক থাকলে সংরক্ষণ করুন।",
            activity.text(R.id.voiceMessageText),
        )
        assertEquals(R.id.productFormFragment, activity.navController().currentDestination?.id)
        assertTrue(runBlocking { container.productRepository.getById(1) } == null)

        activity.input(R.id.costPriceInput, "৯০")
        activity.findViewById<View>(R.id.saveButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.productListFragment }
        waitUntil { activity.rows().isNotEmpty() }
        assertEquals("লাল বালতি", activity.rows().single().text(R.id.productName))
        assertEquals("৳১২০ / পিস", activity.rows().single().text(R.id.productPrice))
    }

    @Test
    fun voiceEntry_fillsCostPriceAndUnitToo_whenSpoken() {
        VoiceInputTest.installRecognizer(context)
        val activity = launch()
        activity.openProductsTab()
        activity.findViewById<View>(R.id.newProductButton).performClick()
        idle()

        activity.findViewById<View>(R.id.voiceButton).performClick()
        idle()
        val request = shadowOf(activity).nextStartedActivityForResult
        val answer = Intent().putStringArrayListExtra(
            RecognizerIntent.EXTRA_RESULTS,
            arrayListOf("লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন"),
        )
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_OK, answer)
        waitUntil { activity.text(R.id.nameInput) == "লাল বালতি" }

        assertEquals("১২০", activity.text(R.id.salePriceInput))
        assertEquals("৯০", activity.text(R.id.costPriceInput))
        assertEquals(
            "বসানো হয়েছে: নাম, বিক্রি দাম, কেনা দাম আর একক (ডজন)। দেখে নিন, ঠিক থাকলে সংরক্ষণ করুন।",
            activity.text(R.id.voiceMessageText),
        )
        assertTrue(runBlocking { container.productRepository.getById(1) } == null)

        activity.findViewById<View>(R.id.saveButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.productListFragment }
        waitUntil { activity.rows().isNotEmpty() }
        assertEquals("৳১২০ / ডজন", activity.rows().single().text(R.id.productPrice))
        val saved = runBlocking { container.productRepository.getById(1)!! }
        assertEquals(9_000, saved.costPricePaisa)
        assertEquals("ডজন", saved.unit)
    }

    @Test
    fun voiceEntry_withoutARecognizer_saysSo_andTypingStillWorks() {
        val activity = launch()
        activity.openProductsTab()
        activity.findViewById<View>(R.id.newProductButton).performClick()
        idle()

        activity.findViewById<View>(R.id.voiceButton).performClick()
        idle()

        assertTrue(shadowOf(activity).nextStartedActivityForResult == null)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.voiceResultBox).visibility)
        assertEquals("এই ফোনে ভয়েস চালু নেই, হাতে লিখুন", activity.text(R.id.voiceMessageText))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.voiceHeardText).visibility)

        activity.input(R.id.nameInput, "প্লেট")
        activity.input(R.id.salePriceInput, "৮০")
        activity.input(R.id.costPriceInput, "৬০")
        activity.findViewById<View>(R.id.saveButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.productListFragment }
        waitUntil { activity.rows().isNotEmpty() }
        assertEquals("প্লেট", activity.rows().single().text(R.id.productName))
    }

    @Test
    fun voiceEntry_closedWithoutText_leavesTypedTextAlone_andSaysWhatToTry() {
        VoiceInputTest.installRecognizer(context)
        val activity = launch()
        activity.openProductsTab()
        activity.findViewById<View>(R.id.newProductButton).performClick()
        idle()
        activity.input(R.id.nameInput, "প্লেট")

        activity.findViewById<View>(R.id.voiceButton).performClick()
        idle()
        val request = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(request.intent, Activity.RESULT_CANCELED, null)
        idle()

        assertEquals("প্লেট", activity.text(R.id.nameInput))
        // Google's "Voice search isn't available" also comes back as a plain close.
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.voiceResultBox).visibility)
        assertEquals(context.getString(R.string.product_voice_closed), activity.text(R.id.voiceMessageText))
    }

    // --- helpers ---

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        return activity
    }

    private fun MainActivity.openProductsTab() {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.productListFragment
        idle()
        assertEquals(R.id.productListFragment, navController().currentDestination?.id)
        waitUntil { findViewById<View>(R.id.emptyText).visibility == View.VISIBLE || rows().isNotEmpty() }
    }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    /** Product rows on the screen shown now. */
    private fun MainActivity.rows(): List<View> {
        val list = findViewById<RecyclerView>(R.id.productList) ?: return emptyList()
        if (list.visibility != View.VISIBLE) return emptyList()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 1080, 1920)
        return (0 until list.childCount).map { list.getChildAt(it) }
    }

    private fun MainActivity.input(id: Int, text: String) {
        findViewById<TextInputEditText>(id).setText(text)
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun View.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Database and photo work runs on background threads; keep the main looper moving until done. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
