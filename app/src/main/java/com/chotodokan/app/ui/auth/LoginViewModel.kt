package com.chotodokan.app.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.domain.auth.AuthResult
import com.chotodokan.app.domain.auth.AuthValidator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    @StringRes val usernameError: Int? = null,
    @StringRes val passwordError: Int? = null,
    @StringRes val formError: Int? = null,
    val isSubmitting: Boolean = false,
)

sealed interface LoginEvent {
    data object LoggedIn : LoginEvent
}

class LoginViewModel(
    private val authValidator: AuthValidator,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    fun onLoginClicked(username: String, password: String) {
        if (_uiState.value.isSubmitting) return

        when (authValidator.validate(username, password)) {
            AuthResult.EMPTY_BOTH -> showErrors(
                usernameError = R.string.login_error_username_empty,
                passwordError = R.string.login_error_password_empty,
            )
            AuthResult.EMPTY_USERNAME -> showErrors(usernameError = R.string.login_error_username_empty)
            AuthResult.EMPTY_PASSWORD -> showErrors(passwordError = R.string.login_error_password_empty)
            AuthResult.INVALID_CREDENTIALS -> showErrors(formError = R.string.login_error_invalid)
            AuthResult.SUCCESS -> saveSession()
        }
    }

    /** Clears an old error as soon as the user starts correcting the form. */
    fun onInputChanged() {
        _uiState.update { it.copy(usernameError = null, passwordError = null, formError = null) }
    }

    private fun showErrors(
        @StringRes usernameError: Int? = null,
        @StringRes passwordError: Int? = null,
        @StringRes formError: Int? = null,
    ) {
        _uiState.value = LoginUiState(usernameError, passwordError, formError)
    }

    private fun saveSession() {
        _uiState.value = LoginUiState(isSubmitting = true)
        viewModelScope.launch {
            val saved = try {
                settingsStore.setLoggedIn(true)
            } catch (e: Exception) {
                false
            }
            if (saved) {
                _uiState.value = LoginUiState()
                _events.send(LoginEvent.LoggedIn)
            } else {
                _uiState.value = LoginUiState(formError = R.string.error_save_failed)
            }
        }
    }
}
