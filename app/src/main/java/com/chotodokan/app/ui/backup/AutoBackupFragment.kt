package com.chotodokan.app.ui.backup

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.os.Bundle
import android.view.View
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chotodokan.app.R
import com.chotodokan.app.data.drive.DriveToken
import com.chotodokan.app.data.drive.GoogleDriveAuthorizer
import com.chotodokan.app.databinding.FragmentAutoBackupBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch

/**
 * Drive-এ অটো ব্যাকআপ (ADR-19). The account is picked with Android's own account chooser, and
 * Drive access is allowed on Google's own screen, so the app never sees a password.
 */
class AutoBackupFragment : Fragment(R.layout.fragment_auto_backup) {

    private val viewModel: AutoBackupViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            AutoBackupViewModel(appContainer.autoBackupStore, appContainer.autoBackupScheduler, handle)
        }
    }

    private val pickAccount = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val name = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        } else {
            null
        }
        viewModel.onAccountPicked(name)
    }

    private val allowDrive = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val token = if (result.resultCode == Activity.RESULT_OK) {
            try {
                GoogleDriveAuthorizer.fromResult(
                    Identity.getAuthorizationClient(requireActivity()).getAuthorizationResultFromIntent(result.data),
                )
            } catch (e: Exception) {
                GoogleDriveAuthorizer.fromError(e)
            }
        } else {
            DriveToken.NeedsOwner // the owner closed Google's screen or said no
        }
        viewModel.onAuthorizationResult(token)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentAutoBackupBinding.bind(view)
        b.autoTurnOnButton.setOnClickListener { viewModel.onChooseAccountClicked() }
        b.autoChangeAccountButton.setOnClickListener { viewModel.onChooseAccountClicked() }
        b.autoBackupNowButton.setOnClickListener { viewModel.onBackupNowClicked() }
        b.autoTurnOffButton.setOnClickListener { viewModel.onTurnOffClicked() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { render(b, it) } }
                viewModel.events.collect { event ->
                    when (event) {
                        is AutoBackupEvent.PickAccount -> openAccountChooser(event.current)
                        is AutoBackupEvent.Authorize -> authorize(event.account)
                    }
                }
            }
        }
    }

    private fun openAccountChooser(current: String?) {
        val intent = AccountManager.newChooseAccountIntent(
            current?.let { Account(it, GOOGLE_ACCOUNT_TYPE) },
            null,
            arrayOf(GOOGLE_ACCOUNT_TYPE),
            null,
            null,
            null,
            null,
        )
        try {
            pickAccount.launch(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            viewModel.onAccountPicked(null)
        }
    }

    private fun authorize(account: String) {
        val activity = requireActivity()
        if (!GoogleDriveAuthorizer.hasPlayServices(activity)) {
            viewModel.onAuthorizationResult(DriveToken.NoPlayServices)
            return
        }
        Identity.getAuthorizationClient(activity)
            .authorize(GoogleDriveAuthorizer.request(account))
            .addOnSuccessListener(activity) { result ->
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    allowDrive.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    viewModel.onAuthorizationResult(GoogleDriveAuthorizer.fromResult(result))
                }
            }
            .addOnFailureListener(activity) { error ->
                viewModel.onAuthorizationResult(GoogleDriveAuthorizer.fromError(error))
            }
    }

    private fun render(b: FragmentAutoBackupBinding, state: AutoBackupUiState) {
        b.autoStatusText.setText(if (state.enabled) R.string.auto_backup_status_on else R.string.auto_backup_status_off)
        b.autoAccountText.text = state.account?.let { getString(R.string.auto_backup_account, it) }
            ?: getString(R.string.auto_backup_no_account)

        b.autoLastDailyText.text = state.lastDaily?.let { getString(R.string.auto_backup_last_daily, it) }
            ?: if (state.lastMonthly == null) getString(R.string.auto_backup_none_yet) else ""
        b.autoLastDailyText.isVisible = state.lastDaily != null || state.lastMonthly == null
        b.autoLastMonthlyText.isVisible = state.lastMonthly != null
        b.autoLastMonthlyText.text = state.lastMonthly?.let { getString(R.string.auto_backup_last_monthly, it) }

        b.autoProblemText.isVisible = state.problem != null
        b.autoProblemText.text = state.problem?.let { getString(R.string.auto_backup_problem, state.problemAt.orEmpty(), getString(it)) }

        val idle = !state.connecting && !state.running
        b.autoTurnOnButton.isVisible = !state.enabled
        b.autoBackupNowButton.isVisible = state.enabled
        b.autoChangeAccountButton.isVisible = state.enabled
        b.autoTurnOffButton.isVisible = state.enabled
        b.autoTurnOnButton.isEnabled = idle
        b.autoBackupNowButton.isEnabled = idle
        b.autoChangeAccountButton.isEnabled = idle
        b.autoTurnOffButton.isEnabled = !state.connecting

        b.autoProgressRow.isVisible = !idle
        b.autoProgressText.setText(if (state.connecting) R.string.auto_backup_connecting else R.string.auto_backup_running)

        b.autoMessageText.isVisible = state.message != null
        state.message?.let { b.autoMessageText.setText(it) }
        b.autoMessageText.setTextColor(
            ContextCompat.getColor(requireContext(), if (state.messageIsError) R.color.error_red else R.color.brand_primary),
        )
    }

    private companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}
