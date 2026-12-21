package com.chotodokan.app.ui.settings

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.local.GuidePreferences
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.local.ShopInfoStore
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** সেটিংস screen logic (M11): shop details, the voice settings button, the version and logout. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsViewModelTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private val settings = SettingsStore(context, dispatcher)
    private val shop = FakeShopStore()
    private val guide = FakeGuide()
    private val send = com.chotodokan.app.data.local.MemorySendPreferences()
    private val events = mutableListOf<SettingsEvent>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        Dispatchers.resetMain()
    }

    private fun viewModel(
        handle: SavedStateHandle = SavedStateHandle(),
        version: AppVersion = AppVersion("1.0", 1),
    ): SettingsViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { SettingsViewModel(settings, shop, guide, version, handle, send) },
        )[SettingsViewModel::class.java]
        collectors.launch { viewModel.events.collect { events.add(it) } }
        return viewModel
    }

    @Test
    fun opening_fillsTheSavedDetails_withThePhoneInBengaliDigits() {
        shop.saved = ShopInfo("রহমান প্লাস্টিক", "স্টেশন রোড", "01711223344")
        viewModel()
        assertEquals(listOf(SettingsEvent.FillShopFields("রহমান প্লাস্টিক", "স্টেশন রোড", "০১৭১১২২৩৩৪৪")), events)
    }

    @Test
    fun opening_withNothingSaved_fillsEmptyFields() {
        viewModel()
        assertEquals(listOf(SettingsEvent.FillShopFields("", "", "")), events)
    }

    @Test
    fun afterProcessDeath_theFieldsAreNotOverwritten() {
        shop.saved = ShopInfo("রহমান প্লাস্টিক", null, null)
        val handle = SavedStateHandle()
        viewModel(handle)
        store.clear()
        events.clear()

        viewModel(handle)

        assertTrue("typed text must stay: $events", events.isEmpty())
    }

    @Test
    fun version_isShownWithBengaliDigits() {
        assertEquals("১.০ (১)", viewModel().uiState.value.versionText)
        store.clear()
        assertEquals("১.১২ (১৩)", viewModel(version = AppVersion("1.12", 13)).uiState.value.versionText)
    }

    @Test
    fun save_storesCleanedDetails_refillsThem_andSaysSo() {
        val viewModel = viewModel()
        events.clear()

        viewModel.onSaveShopClicked("  রহমান প্লাস্টিক ", " স্টেশন রোড\n", "০১৭১১-২২৩৩৪৪")

        assertEquals(ShopInfo("রহমান প্লাস্টিক", "স্টেশন রোড", "01711223344"), shop.saved)
        assertEquals(
            listOf(
                SettingsEvent.FillShopFields("রহমান প্লাস্টিক", "স্টেশন রোড", "০১৭১১২২৩৩৪৪"),
                SettingsEvent.ShowMessage(R.string.settings_shop_saved),
            ),
            events,
        )
        assertFalse(viewModel.uiState.value.isSaving)
    }

    @Test
    fun save_withBlankFields_clearsTheSavedDetails() {
        shop.saved = ShopInfo("পুরনো নাম", "পুরনো ঠিকানা", "01700000000")
        val viewModel = viewModel()

        viewModel.onSaveShopClicked("", " ", "")

        assertEquals(ShopInfo(null, null, null), shop.saved)
    }

    @Test
    fun invalidFields_showErrors_andSaveNothing() {
        val viewModel = viewModel()
        events.clear()

        viewModel.onSaveShopClicked("ক".repeat(101), "ক".repeat(201), "abc")

        val state = viewModel.uiState.value
        assertEquals(R.string.settings_shop_error_name_too_long, state.nameError)
        assertEquals(R.string.settings_shop_error_address_too_long, state.addressError)
        assertEquals(R.string.customer_error_phone_invalid, state.phoneError)
        assertEquals(0, shop.saves)
        assertTrue(events.isEmpty())
    }

    @Test
    fun editingAField_clearsOnlyItsError() {
        val viewModel = viewModel()
        viewModel.onSaveShopClicked("ক".repeat(101), "ক".repeat(201), "abc")

        viewModel.onPhoneEdited()
        assertNull(viewModel.uiState.value.phoneError)
        assertEquals(R.string.settings_shop_error_name_too_long, viewModel.uiState.value.nameError)

        viewModel.onNameEdited()
        viewModel.onAddressEdited()
        assertNull(viewModel.uiState.value.nameError)
        assertNull(viewModel.uiState.value.addressError)
    }

    @Test
    fun aFailedWrite_saysItCouldNotSave() {
        shop.result = false
        val viewModel = viewModel()
        events.clear()

        viewModel.onSaveShopClicked("রহমান প্লাস্টিক", "", "")

        assertEquals(listOf(SettingsEvent.ShowMessage(R.string.error_save_failed)), events)
        assertFalse(viewModel.uiState.value.isSaving)
    }

    @Test
    fun aCrashingWrite_saysItCouldNotSave() {
        shop.throwOnSave = true
        val viewModel = viewModel()
        events.clear()

        viewModel.onSaveShopClicked("রহমান প্লাস্টিক", "", "")

        assertEquals(listOf(SettingsEvent.ShowMessage(R.string.error_save_failed)), events)
    }

    @Test
    fun aSecondTapWhileSaving_isIgnored() {
        val gate = CompletableDeferred<Unit>()
        shop.gate = gate
        val viewModel = viewModel()

        viewModel.onSaveShopClicked("এক", "", "")
        assertTrue(viewModel.uiState.value.isSaving)
        viewModel.onSaveShopClicked("দুই", "", "")
        gate.complete(Unit)

        assertEquals(1, shop.saves)
        assertEquals("এক", shop.saved.name)
    }

    @Test
    fun voiceButton_asksToOpenThePhoneSettings() {
        val viewModel = viewModel()
        events.clear()
        viewModel.onVoiceSettingsClicked()
        assertEquals(listOf<SettingsEvent>(SettingsEvent.OpenVoiceSettings), events)
    }

    @Test
    fun logout_endsTheSession() {
        runBlocking { settings.setLoggedIn(true) }
        val viewModel = viewModel()
        events.clear()

        viewModel.onLogoutConfirmed()

        assertEquals(listOf<SettingsEvent>(SettingsEvent.LoggedOut), events)
        assertFalse(settings.isLoggedIn())
    }

    @Test
    fun smsSwitch_isOffByDefault_andTurnsSmsSendingOnAndOff() {
        val viewModel = viewModel()
        assertFalse(viewModel.uiState.value.smsOn)
        events.clear()

        viewModel.onSmsSwitched(true)
        assertTrue(send.smsEnabled.value)
        assertTrue(viewModel.uiState.value.smsOn)
        viewModel.onSmsSwitched(true)   // same value: nothing more
        viewModel.onSmsSwitched(false)
        assertFalse(send.smsEnabled.value)
        assertEquals(
            listOf<SettingsEvent>(
                SettingsEvent.ShowMessage(R.string.settings_send_sms_on),
                SettingsEvent.ShowMessage(R.string.settings_send_sms_off),
            ),
            events,
        )
    }

    @Test
    fun guideSwitch_followsTheSetting_alsoWhenATipTurnsItOff() {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.guideOn)
        guide.setEnabled(false)
        assertFalse(viewModel.uiState.value.guideOn)
    }

    @Test
    fun guideSwitch_off_turnsTheTipsOff_andSaysSo() {
        val viewModel = viewModel()
        events.clear()

        viewModel.onGuideSwitched(false)

        assertFalse(guide.enabled.value)
        assertEquals(listOf<SettingsEvent>(SettingsEvent.ShowMessage(R.string.settings_guide_off)), events)
    }

    @Test
    fun guideSwitch_on_showsEveryScreensTipsAgain() {
        guide.enabled.value = false
        guide.seen += "home"
        val viewModel = viewModel()
        events.clear()

        viewModel.onGuideSwitched(true)

        assertTrue(guide.enabled.value)
        assertTrue(guide.seen.isEmpty())
        assertEquals(listOf<SettingsEvent>(SettingsEvent.ShowMessage(R.string.settings_guide_on)), events)
    }

    @Test
    fun guideSwitch_sameValue_changesNothing() {
        val viewModel = viewModel()
        events.clear()
        viewModel.onGuideSwitched(true)
        assertTrue(events.isEmpty())
        assertEquals(0, guide.changes)
    }

    private class FakeGuide : GuidePreferences {
        override val enabled = MutableStateFlow(true)
        val seen = mutableSetOf<String>()
        var changes = 0

        override fun setEnabled(on: Boolean) {
            changes++
            enabled.value = on
            if (on) seen.clear()
        }

        override fun isSeen(screen: String) = screen in seen

        override fun markSeen(screen: String) {
            seen += screen
        }
    }

    private class FakeShopStore : ShopInfoStore {
        var saved = ShopInfo()
        var result = true
        var throwOnSave = false
        var saves = 0
        var gate: CompletableDeferred<Unit>? = null

        override fun shopInfo(): ShopInfo = saved

        override suspend fun setShopInfo(info: ShopInfo): Boolean {
            saves++
            gate?.await()
            if (throwOnSave) throw IllegalStateException("disk")
            if (result) saved = info
            return result
        }
    }
}
