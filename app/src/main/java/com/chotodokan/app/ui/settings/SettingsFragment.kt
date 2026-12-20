package com.chotodokan.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentSettingsBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * সেটিংস: shop details, the way to ইনভয়েস PDF, the ধাপে ধাপে টিপ switch (A20), offline voice note,
 * version and logout. Renders [SettingsViewModel] only.
 */
class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private val viewModel: SettingsViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            val store = appContainer.settingsStore
            SettingsViewModel(
                store, store, appContainer.guideStore, appVersion(requireContext()), handle,
                send = appContainer.sendSettings,
            )
        }
    }

    private var binding: FragmentSettingsBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentSettingsBinding.bind(view)
        binding = b

        b.shopNameInput.doAfterTextChanged { viewModel.onNameEdited() }
        b.shopAddressInput.doAfterTextChanged { viewModel.onAddressEdited() }
        b.shopPhoneInput.doAfterTextChanged { viewModel.onPhoneEdited() }
        b.saveShopButton.setOnClickListener {
            viewModel.onSaveShopClicked(
                name = b.shopNameInput.text?.toString().orEmpty(),
                address = b.shopAddressInput.text?.toString().orEmpty(),
                phone = b.shopPhoneInput.text?.toString().orEmpty(),
            )
        }
        b.pdfSettingsButton.setOnClickListener {
            // A quick second tap would navigate from the new page and crash; ignore it.
            val nav = findNavController()
            if (nav.currentDestination?.id == R.id.settingsFragment) nav.navigate(R.id.action_settings_to_pdf_settings)
        }
        b.guideSwitch.setOnCheckedChangeListener { _, on -> viewModel.onGuideSwitched(on) }
        b.smsSwitch.setOnCheckedChangeListener { _, on -> viewModel.onSmsSwitched(on) }
        b.voiceSettingsButton.setOnClickListener { viewModel.onVoiceSettingsClicked() }
        b.logoutButton.setOnClickListener { confirmLogout() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::handle) }
            }
        }
    }

    private fun render(state: SettingsUiState) {
        val b = binding ?: return
        b.shopNameLayout.error = state.nameError?.let(::getString)
        b.shopAddressLayout.error = state.addressError?.let(::getString)
        b.shopPhoneLayout.error = state.phoneError?.let(::getString)
        b.saveShopButton.isEnabled = !state.isSaving
        b.versionText.text = getString(R.string.settings_version, state.versionText)
        // Setting the same value again does not call the listener, so this never loops.
        if (b.guideSwitch.isChecked != state.guideOn) b.guideSwitch.isChecked = state.guideOn
        if (b.smsSwitch.isChecked != state.smsOn) b.smsSwitch.isChecked = state.smsOn
    }

    private fun handle(event: SettingsEvent) {
        val b = binding ?: return
        when (event) {
            SettingsEvent.LoggedOut -> findNavController().navigate(R.id.action_global_login)
            is SettingsEvent.ShowMessage ->
                Toast.makeText(requireContext(), event.messageRes, Toast.LENGTH_LONG).show()
            is SettingsEvent.FillShopFields -> {
                b.shopNameInput.setText(event.name)
                b.shopAddressInput.setText(event.address)
                b.shopPhoneInput.setText(event.phone)
            }
            SettingsEvent.OpenVoiceSettings -> openVoiceSettings()
        }
    }

    /** The phone's language and input (keyboard and voice) settings, or its main settings page. */
    private fun openVoiceSettings() {
        for (action in listOf(Settings.ACTION_INPUT_METHOD_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                startActivity(Intent(action))
                return
            } catch (e: ActivityNotFoundException) {
                // Try the next page.
            } catch (e: SecurityException) {
                // Try the next page.
            }
        }
        Toast.makeText(requireContext(), R.string.settings_voice_open_failed, Toast.LENGTH_LONG).show()
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.logout_confirm_message)
            .setPositiveButton(R.string.logout_confirm_yes) { _, _ -> viewModel.onLogoutConfirmed() }
            .setNegativeButton(R.string.dialog_no, null)
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private companion object {
        fun appVersion(context: Context): AppVersion {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            return AppVersion(name = info.versionName.orEmpty(), code = code)
        }
    }
}
