package com.chotodokan.app.ui.backup

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.backup.AutoBackupScheduler
import com.chotodokan.app.data.drive.DriveToken
import com.chotodokan.app.data.local.AutoBackupProblem
import com.chotodokan.app.data.local.AutoBackupSettings
import com.chotodokan.app.data.local.AutoBackupStore
import com.chotodokan.app.domain.BanglaDates
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

data class AutoBackupUiState(
    val enabled: Boolean = false,
    val account: String? = null,
    val lastDaily: String? = null,
    val lastMonthly: String? = null,
    @StringRes val problem: Int? = null,
    val problemAt: String? = null,
    val running: Boolean = false,
    val connecting: Boolean = false,
    @StringRes val message: Int? = null,
    val messageIsError: Boolean = false,
    /** Google's status code for a failed "allow Drive", so the owner can report or look it up. */
    val googleCode: Int? = null,
)

sealed interface AutoBackupEvent {
    /** Open Android's account chooser (Google accounts), with [current] already marked. */
    data class PickAccount(val current: String?) : AutoBackupEvent

    /** Ask Google for Drive access for [account] (may show Google's own screen). */
    data class Authorize(val account: String) : AutoBackupEvent
}

/**
 * Drive-এ অটো ব্যাকআপ (ADR-19). Turning on = pick a Google account, allow Drive access, then the
 * midnight plan is set. The screen shows what the background runs wrote to [AutoBackupStore].
 */
class AutoBackupViewModel(
    private val store: AutoBackupStore,
    private val scheduler: AutoBackupScheduler,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private data class Local(
        val connecting: Boolean = false,
        @StringRes val message: Int? = null,
        val isError: Boolean = false,
        val googleCode: Int? = null,
    )

    private val local = MutableStateFlow(Local())
    private val _events = Channel<AutoBackupEvent>(Channel.BUFFERED)
    val events: Flow<AutoBackupEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<AutoBackupUiState> = combine(store.changes(), local) { settings, l -> render(settings, l) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), render(store.read(), Local()))

    /** The account being allowed right now, kept if Android recreates the screen meanwhile. */
    private var pendingAccount: String?
        get() = savedState[KEY_PENDING]
        set(value) {
            savedState[KEY_PENDING] = value
        }

    fun onChooseAccountClicked() {
        if (local.value.connecting) return
        local.update { it.copy(message = null) }
        _events.trySend(AutoBackupEvent.PickAccount(store.read().accountName))
    }

    fun onAccountPicked(accountName: String?) {
        if (accountName.isNullOrBlank()) return // chooser closed
        pendingAccount = accountName
        local.update { Local(connecting = true) }
        _events.trySend(AutoBackupEvent.Authorize(accountName))
    }

    /**
     * The answer from Google, after its own screen if it showed one. [googleCode] is Google's
     * status code when it refused, shown under the message.
     */
    fun onAuthorizationResult(result: DriveToken, googleCode: Int? = null) {
        val account = pendingAccount
        pendingAccount = null
        if (account == null) {
            local.update { it.copy(connecting = false) }
            return
        }
        when (result) {
            is DriveToken.Ready -> viewModelScope.launch {
                withContext(ioDispatcher) { store.turnOn(account, clock()) }
                scheduler.ensureScheduled()
                local.value = Local(message = R.string.auto_backup_turned_on)
            }
            DriveToken.NeedsOwner -> local.value = Local(message = R.string.auto_backup_declined, isError = true, googleCode = googleCode)
            DriveToken.NotSetUp -> local.value = Local(message = R.string.auto_backup_problem_not_set_up, isError = true, googleCode = googleCode)
            DriveToken.NoPlayServices -> local.value = Local(message = R.string.auto_backup_problem_no_play_services, isError = true, googleCode = googleCode)
            DriveToken.Unreachable -> local.value = Local(message = R.string.auto_backup_problem_no_internet, isError = true, googleCode = googleCode)
            is DriveToken.Failed -> local.value = Local(message = R.string.auto_backup_auth_failed, isError = true, googleCode = result.code)
        }
    }

    fun onBackupNowClicked() {
        if (!store.read().enabled) return
        scheduler.backupNow()
        local.value = Local(message = R.string.auto_backup_queued)
    }

    fun onTurnOffClicked() {
        viewModelScope.launch {
            withContext(ioDispatcher) { store.turnOff() }
            scheduler.cancelAll()
            local.value = Local(message = R.string.auto_backup_turned_off)
        }
    }

    private fun render(s: AutoBackupSettings, l: Local): AutoBackupUiState {
        val now = clock()
        val showProblem = s.enabled && s.problem != null &&
            (s.problemAt ?: 0L) >= maxOf(s.lastDailyAt ?: 0L, s.lastMonthlyAt ?: 0L)
        return AutoBackupUiState(
            enabled = s.enabled,
            account = s.accountName,
            lastDaily = s.lastDailyAt?.let { BanglaDates.dateTime(it, zone()) },
            lastMonthly = s.lastMonthlyAt?.let { BanglaDates.dateTime(it, zone()) },
            problem = if (showProblem) problemText(s.problem!!) else null,
            problemAt = if (showProblem) s.problemAt?.let { BanglaDates.dateTime(it, zone()) } else null,
            // A run cut off by Android leaves its start time behind; after 30 minutes it is over.
            running = s.enabled && s.runningSince != null && now - s.runningSince < RUN_TIMEOUT_MILLIS,
            connecting = l.connecting,
            message = l.message,
            messageIsError = l.isError,
            googleCode = l.googleCode,
        )
    }

    companion object {
        private const val KEY_PENDING = "pendingAccount"
        private const val RUN_TIMEOUT_MILLIS = 30 * 60 * 1000L

        @StringRes
        fun problemText(problem: AutoBackupProblem): Int = when (problem) {
            AutoBackupProblem.NEEDS_OWNER -> R.string.auto_backup_problem_needs_owner
            AutoBackupProblem.NOT_SET_UP -> R.string.auto_backup_problem_not_set_up
            AutoBackupProblem.NO_PLAY_SERVICES -> R.string.auto_backup_problem_no_play_services
            AutoBackupProblem.NO_INTERNET -> R.string.auto_backup_problem_no_internet
            AutoBackupProblem.DRIVE_FULL -> R.string.auto_backup_problem_drive_full
            AutoBackupProblem.DRIVE_ERROR -> R.string.auto_backup_problem_drive_error
            AutoBackupProblem.PHONE_STORAGE_FULL -> R.string.auto_backup_problem_phone_full
            AutoBackupProblem.BACKUP_FAILED -> R.string.auto_backup_problem_backup_failed
        }
    }
}
