package com.chotodokan.app.ui.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.domain.auth.AuthValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LoginViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var store: SettingsStore
    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = SettingsStore(context, dispatcher)
        viewModel = LoginViewModel(
            AuthValidator("dokan", AuthValidator.sha256Hex("secret12")),
            store,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun wrongPassword_showsBengaliError_andStaysLoggedOut() {
        viewModel.onLoginClicked("dokan", "wrong")

        assertEquals(R.string.login_error_invalid, viewModel.uiState.value.formError)
        assertEquals(
            "ইউজারনেম বা পাসওয়ার্ড ভুল হয়েছে",
            context.getString(viewModel.uiState.value.formError!!),
        )
        assertFalse(store.isLoggedIn())
    }

    @Test
    fun emptyFields_showFieldErrors() {
        viewModel.onLoginClicked("", "")

        val state = viewModel.uiState.value
        assertEquals(R.string.login_error_username_empty, state.usernameError)
        assertEquals(R.string.login_error_password_empty, state.passwordError)
        assertNull(state.formError)
    }

    @Test
    fun emptyPasswordOnly_showsPasswordError() {
        viewModel.onLoginClicked("dokan", "")

        val state = viewModel.uiState.value
        assertNull(state.usernameError)
        assertEquals(R.string.login_error_password_empty, state.passwordError)
    }

    @Test
    fun editingInput_clearsErrors() {
        viewModel.onLoginClicked("dokan", "wrong")

        viewModel.onInputChanged()

        assertEquals(LoginUiState(), viewModel.uiState.value)
    }

    @Test
    fun correctLogin_savesSession_andSendsEvent() = runTest(dispatcher) {
        viewModel.onLoginClicked("dokan", "secret12")

        assertEquals(LoginEvent.LoggedIn, viewModel.events.first())
        assertTrue(store.isLoggedIn())
        assertEquals(LoginUiState(), viewModel.uiState.value)
    }
}
