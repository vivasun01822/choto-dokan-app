package com.chotodokan.app.ui.product

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.product.ProductUnits
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** "বলে লিখুন" on the product form (Milestone 7, A13): what is filled, what is shown, nothing saved. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ProductFormVoiceTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val collectors = CoroutineScope(dispatcher + Job())
    private lateinit var db: AppDatabase
    private lateinit var repository: ProductRepository
    private val store = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = directInMemoryDatabase()
        repository = ProductRepository(db.productDao(), ImageStore(context, dispatcher))
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private class Form(val viewModel: ProductFormViewModel, val events: MutableList<ProductFormEvent>) {
        val state get() = viewModel.uiState.value
        val fills get() = events.filterIsInstance<ProductFormEvent.FillFromVoice>()
    }

    private fun open(handle: SavedStateHandle = SavedStateHandle(mapOf(ProductFormViewModel.ARG_PRODUCT_ID to 0L))): Form {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { ProductFormViewModel(repository, ImageStore(context, dispatcher), handle) },
        )["form-${System.nanoTime()}", ProductFormViewModel::class.java]
        val events = mutableListOf<ProductFormEvent>()
        collectors.launch { viewModel.events.collect { events += it } }
        return Form(viewModel, events)
    }

    private fun heard(vararg texts: String) = VoiceResult.Heard(texts.toList())

    @Test
    fun nameAndPrice_fillTheFields_andNothingIsSaved() {
        val form = open()

        form.viewModel.onVoiceResult(heard("লাল বালতি একশো বিশ টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice(name = "লাল বালতি", salePriceText = "১২০"), form.fills.single())
        assertEquals(VoiceStatus.FILLED, form.state.voiceStatus)
        assertEquals(listOf(VoiceField.NAME, VoiceField.SALE_PRICE), form.state.voiceFilled)
        assertEquals("লাল বালতি একশো বিশ টাকা", form.state.voiceHeard)
        assertEquals(ProductUnits.DEFAULT, form.state.selectedUnit) // no unit heard: left as it was
        assertEquals(0, db.countRows("products"))
        assertTrue(form.events.none { it is ProductFormEvent.Finished })
    }

    @Test
    fun costPriceAndUnit_areFilledWhenSpoken() {
        val form = open()

        form.viewModel.onVoiceResult(heard("লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন"))

        assertEquals(ProductFormEvent.FillFromVoice("লাল বালতি", "১২০", "৯০"), form.fills.single())
        assertEquals("ডজন", form.state.selectedUnit)
        assertEquals(
            listOf(VoiceField.NAME, VoiceField.SALE_PRICE, VoiceField.COST_PRICE, VoiceField.UNIT),
            form.state.voiceFilled,
        )
        assertEquals(0, db.countRows("products"))

        // The fragment puts the text in the fields; the user checks them and saves.
        form.viewModel.onSaveClicked("লাল বালতি", "১২০", "৯০")
        val saved = runBlocking { repository.getById(1)!! }
        assertEquals(12_000, saved.salePricePaisa)
        assertEquals(9_000, saved.costPricePaisa)
        assertEquals("ডজন", saved.unit)
    }

    @Test
    fun onlyTheCostPrice_leavesTheOtherFieldsAlone() {
        val form = open()
        form.viewModel.onUnitSelected("সেট")

        form.viewModel.onVoiceResult(heard("কেনা দাম নব্বই টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice(name = null, salePriceText = null, costPriceText = "৯০"), form.fills.single())
        assertEquals(listOf(VoiceField.COST_PRICE), form.state.voiceFilled)
        assertEquals("সেট", form.state.selectedUnit)
    }

    @Test
    fun filledMessages() {
        assertEquals(
            "বসানো হয়েছে: নাম, বিক্রি দাম আর কেনা দাম। দেখে নিন, ঠিক থাকলে সংরক্ষণ করুন।",
            context.getString(
                R.string.product_voice_filled_all,
                context.getString(R.string.product_voice_list_and, "নাম, বিক্রি দাম", "কেনা দাম"),
            ),
        )
        assertEquals(
            "বসানো হয়েছে: নাম। দেখে নিন, বাকিটা হাতে লিখুন, ঠিক থাকলে সংরক্ষণ করুন।",
            context.getString(R.string.product_voice_filled, "নাম"),
        )
        assertEquals("একক (কেজি)", context.getString(R.string.product_voice_field_unit, "কেজি"))
    }

    @Test
    fun theUserConfirmsBySaving_withTheCostPriceTyped() {
        val form = open()
        form.viewModel.onVoiceResult(heard("লাল বালতি ১২০ টাকা ৫০ পয়সা"))
        val fill = form.fills.single()
        assertEquals("১২০.৫০", fill.salePriceText)

        // The fragment puts the text in the fields; the user types the cost price and saves.
        form.viewModel.onSaveClicked(fill.name!!, fill.salePriceText!!, "৯০")

        val saved = runBlocking { repository.getById(1)!! }
        assertEquals("লাল বালতি", saved.name)
        assertEquals(12_050, saved.salePricePaisa)
        assertEquals(9_000, saved.costPricePaisa)
    }

    @Test
    fun onlyTheName_leavesThePriceFieldAlone() {
        val form = open()

        form.viewModel.onVoiceResult(heard("লাল বালতি"))

        assertEquals(ProductFormEvent.FillFromVoice(name = "লাল বালতি", salePriceText = null), form.fills.single())
        assertEquals(listOf(VoiceField.NAME), form.state.voiceFilled)
    }

    @Test
    fun onlyThePrice_leavesTheNameFieldAlone() {
        val form = open()

        form.viewModel.onVoiceResult(heard("দেড়শো টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice(name = null, salePriceText = "১৫০"), form.fills.single())
        assertEquals(listOf(VoiceField.SALE_PRICE), form.state.voiceFilled)
    }

    @Test
    fun alternatives_theOneWithNameAndPriceIsUsed() {
        val form = open()

        form.viewModel.onVoiceResult(heard("লাল বালতি", "লাল বালতি সাড়ে তিনশো টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice("লাল বালতি", "৩৫০"), form.fills.single())
        assertEquals("লাল বালতি সাড়ে তিনশো টাকা", form.state.voiceHeard)
    }

    @Test
    fun voiceClearsTheErrorsOfTheFieldsItFills() {
        val form = open()
        form.viewModel.onSaveClicked("", "", "")
        assertEquals(R.string.product_error_name_empty, form.state.nameError)

        form.viewModel.onVoiceResult(heard("লাল বালতি"))

        assertNull(form.state.nameError)
        assertEquals(R.string.product_error_sale_empty, form.state.salePriceError)
        assertEquals(R.string.product_error_cost_empty, form.state.costPriceError)

        form.viewModel.onVoiceResult(heard("লাল বালতি কেনা নব্বই টাকা"))

        assertEquals(R.string.product_error_sale_empty, form.state.salePriceError)
        assertNull(form.state.costPriceError)
    }

    @Test
    fun editingAProduct_voiceChangesOnlyTheFieldsThatWereSpoken_andSavesNothing() {
        val id = runBlocking { repository.add("পুরোনো নাম", 10_000, 8_000, "পিস", null).value() }
        val form = open(SavedStateHandle(mapOf(ProductFormViewModel.ARG_PRODUCT_ID to id)))

        form.viewModel.onVoiceResult(heard("নতুন বালতি একশো বিশ টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice("নতুন বালতি", "১২০"), form.fills.single())
        assertEquals("পিস", form.state.selectedUnit)
        val product = runBlocking { repository.getById(id)!! }
        assertEquals("পুরোনো নাম", product.name) // not saved until the user presses সংরক্ষণ

        form.viewModel.onVoiceResult(heard("কেনা দাম পঁচানব্বই টাকা"))

        assertEquals(ProductFormEvent.FillFromVoice(null, null, "৯৫"), form.fills.last())
        assertEquals(8_000, runBlocking { repository.getById(id)!! }.costPricePaisa)
    }

    @Test
    fun problems_showAMessage_andFillNothing() {
        val form = open()

        form.viewModel.onVoiceUnavailable()
        assertEquals(VoiceStatus.UNAVAILABLE, form.state.voiceStatus)
        assertEquals("এই ফোনে ভয়েস চালু নেই, হাতে লিখুন", context.getString(form.state.voiceStatus!!.messageRes))

        form.viewModel.onVoiceResult(VoiceResult.NoMatch)
        assertEquals(VoiceStatus.NOT_UNDERSTOOD, form.state.voiceStatus)
        assertNull(form.state.voiceHeard)

        form.viewModel.onVoiceResult(VoiceResult.NeedsNetwork)
        assertEquals(VoiceStatus.NEEDS_NETWORK, form.state.voiceStatus)

        form.viewModel.onVoiceResult(VoiceResult.Failed)
        assertEquals(VoiceStatus.FAILED, form.state.voiceStatus)

        form.viewModel.onVoiceResult(heard("টাকা"))
        assertEquals(VoiceStatus.NOT_UNDERSTOOD, form.state.voiceStatus)
        assertEquals("টাকা", form.state.voiceHeard)

        assertTrue(form.fills.isEmpty())
    }

    @Test
    fun cancelled_afterAResult_changesNothing() {
        val form = open()
        form.viewModel.onVoiceResult(heard("লাল বালতি একশো বিশ টাকা"))
        form.events.clear()

        form.viewModel.onVoiceResult(VoiceResult.Cancelled)

        assertTrue(form.events.isEmpty())
        assertEquals(VoiceStatus.FILLED, form.state.voiceStatus)
    }

    @Test
    fun closedWithoutText_beforeAnyResult_saysWhatToTry() {
        // Google's "Voice search isn't available" window returns a plain close (owner's phone, 2026-12-19).
        val form = open()
        form.viewModel.onVoiceResult(VoiceResult.Cancelled)

        assertTrue(form.events.isEmpty())
        assertEquals(VoiceStatus.CLOSED_EMPTY, form.state.voiceStatus)
        assertEquals(null, form.state.voiceHeard)
    }

    @Test
    fun heardTextAndMessage_surviveProcessDeath() {
        val handle = SavedStateHandle(mapOf(ProductFormViewModel.ARG_PRODUCT_ID to 0L))
        open(handle).viewModel.onVoiceResult(heard("লাল বালতি একশো বিশ টাকা কেজি"))

        val second = open(handle)

        assertEquals(VoiceStatus.FILLED, second.state.voiceStatus)
        assertEquals(listOf(VoiceField.NAME, VoiceField.SALE_PRICE, VoiceField.UNIT), second.state.voiceFilled)
        assertEquals("কেজি", second.state.selectedUnit)
        assertEquals("লাল বালতি একশো বিশ টাকা কেজি", second.state.voiceHeard)
        assertTrue(second.fills.isEmpty()) // the fields keep their own text; nothing is filled twice
    }
}
