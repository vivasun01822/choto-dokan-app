package com.chotodokan.app.ui.auth

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentLoginBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.launch

class LoginFragment : Fragment(R.layout.fragment_login) {

    private val viewModel: LoginViewModel by viewModels {
        viewModelFactory {
            LoginViewModel(appContainer.authValidator, appContainer.settingsStore)
        }
    }

    private var binding: FragmentLoginBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentLoginBinding.bind(view)
        binding = b

        b.usernameInput.doAfterTextChanged { viewModel.onInputChanged() }
        b.passwordInput.doAfterTextChanged { viewModel.onInputChanged() }
        b.passwordInput.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_DONE || isEnter) {
                submit()
                true
            } else {
                false
            }
        }
        b.loginButton.setOnClickListener { submit() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            LoginEvent.LoggedIn ->
                                findNavController().navigate(R.id.action_login_to_home)
                        }
                    }
                }
            }
        }
    }

    private fun submit() {
        val b = binding ?: return
        viewModel.onLoginClicked(
            username = b.usernameInput.text?.toString().orEmpty(),
            password = b.passwordInput.text?.toString().orEmpty(),
        )
    }

    private fun render(state: LoginUiState) {
        val b = binding ?: return
        b.usernameLayout.error = state.usernameError?.let(::getString)
        b.passwordLayout.error = state.passwordError?.let(::getString)
        b.loginError.isVisible = state.formError != null
        state.formError?.let { b.loginError.setText(it) }
        b.loginButton.isEnabled = !state.isSubmitting
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
