package com.chotodokan.app.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.local.SettingsStore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface SettingsEvent {
    data object LoggedOut : SettingsEvent
    data class ShowMessage(@StringRes val messageRes: Int) : SettingsEvent
}

/** Milestone 1 holds only logout. Shop details are added in Milestone 11. */
class SettingsViewModel(
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    fun onLogoutConfirmed() {
        viewModelScope.launch {
            val saved = try {
                settingsStore.setLoggedIn(false)
            } catch (e: Exception) {
                false
            }
            _events.send(
                if (saved) SettingsEvent.LoggedOut else SettingsEvent.ShowMessage(R.string.error_save_failed),
            )
        }
    }
}
