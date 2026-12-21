package com.chotodokan.app.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.local.GuidePreferences
import com.chotodokan.app.data.local.MemorySendPreferences
import com.chotodokan.app.data.local.SendPreferences
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.local.ShopInfoStore
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.settings.ShopFieldError
import com.chotodokan.app.domain.settings.ShopInfoInput
import com.chotodokan.app.domain.settings.ShopInfoResult
import com.chotodokan.app.domain.settings.ShopInfoValidator
import com.chotodokan.app.domain.settings.ValidShopInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The installed app's version, read from the package by the screen (M11). */
data class AppVersion(val name: String, val code: Long)

data class SettingsUiState(
    @StringRes val nameError: Int? = null,
    @StringRes val addressError: Int? = null,
    @StringRes val phoneError: Int? = null,
    val isSaving: Boolean = false,
    /** "১.০ (১)": version name and code with Bengali digits. */
    val versionText: String = "",
    /** ধাপে ধাপে টিপ is on (A20). */
    val guideOn: Boolean = true,
    /** "SMS-এ হিসাব পাঠানো" is on (ADR-20); off by default. */
    val smsOn: Boolean = false,
)

sealed interface SettingsEvent {
    data object LoggedOut : SettingsEvent

    data class ShowMessage(@StringRes val messageRes: Int) : SettingsEvent

    /** Put the saved shop details into the fields (when the screen opens, and after a save). */
    data class FillShopFields(val name: String, val address: String, val phone: String) : SettingsEvent

    /** Open the phone's own language and input settings, where the offline Bengali voice pack is (R1). */
    data object OpenVoiceSettings : SettingsEvent
}

/**
 * সেটিংস (Milestone 11): the shop details printed on the invoice PDF (A17), the switch for the
 * step-by-step tips (A20), a note on Bengali voice entry without the internet (R1), the app's
 * version, and logout (Milestone 1).
 */
class SettingsViewModel(
    private val settingsStore: SettingsStore,
    private val shopStore: ShopInfoStore,
    private val guide: GuidePreferences,
    appVersion: AppVersion,
    private val savedState: SavedStateHandle,
    private val send: SendPreferences = MemorySendPreferences(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(versionText = BanglaDigits.toBangla("${appVersion.name} (${appVersion.code})")),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    init {
        // The switch follows the setting, also when a tip's own "টিপ আর দেখাবেন না" turns it off.
        viewModelScope.launch { guide.enabled.collect { on -> _uiState.update { it.copy(guideOn = on) } } }
        viewModelScope.launch { send.smsEnabled.collect { on -> _uiState.update { it.copy(smsOn = on) } } }
        // Once per screen: after a rotation or process death the fields keep what was typed.
        if (savedState.get<Boolean>(KEY_LOADED) != true) {
            savedState[KEY_LOADED] = true
            val saved = try {
                shopStore.shopInfo()
            } catch (e: Exception) {
                ShopInfo()
            }
            _events.trySend(fillEvent(saved.name, saved.address, saved.phone))
        }
    }

    fun onNameEdited() = _uiState.update { it.copy(nameError = null) }

    fun onAddressEdited() = _uiState.update { it.copy(addressError = null) }

    fun onPhoneEdited() = _uiState.update { it.copy(phoneError = null) }

    fun onSaveShopClicked(name: String, address: String, phone: String) {
        if (_uiState.value.isSaving) return
        when (val result = ShopInfoValidator.validate(ShopInfoInput(name, address, phone))) {
            is ShopInfoResult.Invalid -> _uiState.update {
                it.copy(
                    nameError = result.errors.name?.let(::fieldMessage),
                    addressError = result.errors.address?.let(::fieldMessage),
                    phoneError = result.errors.phone?.let(::fieldMessage),
                )
            }
            is ShopInfoResult.Valid -> save(result.info)
        }
    }

    private fun save(info: ValidShopInfo) {
        _uiState.update { it.copy(isSaving = true, nameError = null, addressError = null, phoneError = null) }
        viewModelScope.launch {
            val saved = try {
                shopStore.setShopInfo(ShopInfo(info.name, info.address, info.phone))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                false
            }
            _uiState.update { it.copy(isSaving = false) }
            if (saved) {
                // Show the details as they were saved (trimmed, phone in Bengali digits).
                _events.send(fillEvent(info.name, info.address, info.phone))
                _events.send(SettingsEvent.ShowMessage(R.string.settings_shop_saved))
            } else {
                _events.send(SettingsEvent.ShowMessage(R.string.error_save_failed))
            }
        }
    }

    /** The ধাপে ধাপে টিপ switch. Turning it on shows every screen's tips again, once each. */
    fun onGuideSwitched(on: Boolean) {
        if (on == guide.enabled.value) return
        guide.setEnabled(on)
        _events.trySend(SettingsEvent.ShowMessage(if (on) R.string.settings_guide_on else R.string.settings_guide_off))
    }

    /** The "SMS-এ হিসাব পাঠানো" switch (ADR-20): whether the send list on an invoice offers SMS. */
    fun onSmsSwitched(on: Boolean) {
        if (on == send.smsEnabled.value) return
        send.setSmsEnabled(on)
        _events.trySend(SettingsEvent.ShowMessage(if (on) R.string.settings_send_sms_on else R.string.settings_send_sms_off))
    }

    fun onVoiceSettingsClicked() {
        _events.trySend(SettingsEvent.OpenVoiceSettings)
    }

    fun onLogoutConfirmed() {
        viewModelScope.launch {
            val saved = try {
                settingsStore.setLoggedIn(false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                false
            }
            _events.send(
                if (saved) SettingsEvent.LoggedOut else SettingsEvent.ShowMessage(R.string.error_save_failed),
            )
        }
    }

    private fun fillEvent(name: String?, address: String?, phone: String?) = SettingsEvent.FillShopFields(
        name = name.orEmpty(),
        address = address.orEmpty(),
        phone = phone?.let(BanglaDigits::toBangla).orEmpty(),
    )

    private fun fieldMessage(error: ShopFieldError): Int = when (error) {
        ShopFieldError.NAME_TOO_LONG -> R.string.settings_shop_error_name_too_long
        ShopFieldError.ADDRESS_TOO_LONG -> R.string.settings_shop_error_address_too_long
        ShopFieldError.PHONE_INVALID -> R.string.customer_error_phone_invalid
    }

    private companion object {
        const val KEY_LOADED = "shopLoaded"
    }
}
