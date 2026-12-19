package com.chotodokan.app.ui.backup

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.AppRestarter
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.BackupError
import com.chotodokan.app.data.repository.BackupOperations
import com.chotodokan.app.data.repository.BackupResult
import com.chotodokan.app.data.repository.RestoreApplyResult
import com.chotodokan.app.data.repository.RestoreCheckResult
import com.chotodokan.app.data.repository.RestoreError
import com.chotodokan.app.data.repository.StagedRestore
import com.chotodokan.app.domain.BanglaDates
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupFileName
import com.chotodokan.app.ui.report.ReportViewModel.Companion.countText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId

/** What the screen is doing; the buttons and Back are blocked meanwhile. */
enum class BackupBusy { BACKING_UP, CHECKING, CHECKING_SAFETY_COPY, RESTORING }

/** Counts written with Bengali digits, for "পণ্য ১২০টি, কাস্টমার ৩৫ জন, …". */
data class CountsText(val products: String, val customers: String, val invoices: String, val images: String)

/**
 * The question asked before a restore: when the backup (or the safety copy) was made and what it
 * holds. [fromSafetyCopy] asks "আগের তথ্য ফিরিয়ে আনবেন?" instead of "রিস্টোর করবেন?".
 */
data class RestoreQuestion(val createdAt: String, val counts: CountsText, val fromSafetyCopy: Boolean = false)

sealed interface BackupMessage {
    data class BackedUp(val counts: CountsText) : BackupMessage
    data class Error(@StringRes val textRes: Int) : BackupMessage
}

data class BackupUiState(
    /** "১৭/১২/২০২৬, ১৬:৩০", or null when no backup was ever made on this phone. */
    val lastBackup: String? = null,
    val busy: BackupBusy? = null,
    val message: BackupMessage? = null,
    val question: RestoreQuestion? = null,
    /** When the safety copy kept before the last restore was made, or null when there is none. */
    val safetyCopy: String? = null,
)

sealed interface BackupEvent {
    /** Open the system save screen with this file name. */
    data class PickSaveLocation(val fileName: String) : BackupEvent

    /** Open the system file picker for a backup file. */
    data object PickBackupFile : BackupEvent
}

/**
 * ব্যাকআপ (Milestone 10): "ব্যাকআপ নিন" saves a zip where the owner chooses; "রিস্টোর করুন" checks a
 * picked file first, asks with its date and contents, then replaces the data and restarts the app.
 * "আগের তথ্য ফিরিয়ে আনুন" does the same with the safety copy kept before the last restore.
 */
class BackupViewModel(
    private val operations: BackupOperations,
    private val restarter: AppRestarter,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState(lastBackup = lastBackupText()))
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private val _events = Channel<BackupEvent>(Channel.BUFFERED)
    val events: Flow<BackupEvent> = _events.receiveAsFlow()

    /** The checked backup waiting for the owner's answer. */
    private var staged: StagedRestore? = null

    init {
        viewModelScope.launch {
            val at = operations.safetyCopyAt()?.let { BanglaDates.dateTime(it, zone()) }
            _uiState.update { it.copy(safetyCopy = at) }
        }
    }

    fun onBackupClicked() {
        if (_uiState.value.busy != null) return
        _uiState.update { it.copy(message = null) }
        _events.trySend(BackupEvent.PickSaveLocation(BackupFileName.suggested(clock(), zone())))
    }

    /** The save screen returned [target], or null when the owner backed out. */
    fun onSaveLocationPicked(target: Uri?) {
        if (target == null || _uiState.value.busy != null) return
        _uiState.update { it.copy(busy = BackupBusy.BACKING_UP, message = null) }
        viewModelScope.launch {
            val message = when (val result = operations.createBackup(target)) {
                is BackupResult.Saved -> BackupMessage.BackedUp(countsText(result.counts))
                is BackupResult.Failed -> BackupMessage.Error(
                    when (result.error) {
                        BackupError.STORAGE_FULL -> R.string.backup_error_storage_full
                        BackupError.WRITE_FAILED -> R.string.backup_error_write
                        BackupError.DATABASE_DAMAGED -> R.string.backup_error_damaged
                    },
                )
            }
            _uiState.update { it.copy(busy = null, message = message, lastBackup = lastBackupText()) }
        }
    }

    fun onRestoreClicked() {
        if (_uiState.value.busy != null) return
        _uiState.update { it.copy(message = null) }
        _events.trySend(BackupEvent.PickBackupFile)
    }

    /** The file picker returned [source], or null when the owner backed out. */
    fun onBackupFilePicked(source: Uri?) {
        if (source == null || _uiState.value.busy != null) return
        discardStaged()
        _uiState.update { it.copy(busy = BackupBusy.CHECKING, message = null, question = null) }
        viewModelScope.launch {
            showCheckResult(operations.prepareRestore(source), fromSafetyCopy = false)
        }
    }

    /** "আগের তথ্য ফিরিয়ে আনুন": the safety copy is checked first, then the same question is asked. */
    fun onSafetyRestoreClicked() {
        if (_uiState.value.busy != null || _uiState.value.safetyCopy == null) return
        discardStaged()
        _uiState.update { it.copy(busy = BackupBusy.CHECKING_SAFETY_COPY, message = null, question = null) }
        viewModelScope.launch {
            showCheckResult(operations.prepareSafetyRestore(), fromSafetyCopy = true)
        }
    }

    private fun showCheckResult(result: RestoreCheckResult, fromSafetyCopy: Boolean) {
        when (result) {
            is RestoreCheckResult.Ready -> {
                staged = result.staged
                val question = RestoreQuestion(
                    createdAt = BanglaDates.dateTime(result.staged.createdAt, zone()),
                    counts = countsText(result.staged.counts),
                    fromSafetyCopy = fromSafetyCopy,
                )
                _uiState.update { it.copy(busy = null, question = question) }
            }
            is RestoreCheckResult.Rejected -> {
                val text = if (fromSafetyCopy) safetyErrorText(result.error) else restoreErrorText(result.error)
                _uiState.update { it.copy(busy = null, message = BackupMessage.Error(text)) }
            }
        }
    }

    /** The owner said "না" or closed the question: nothing changes. */
    fun onRestoreCancelled() {
        discardStaged()
        _uiState.update { it.copy(question = null) }
    }

    /** The owner said "হ্যাঁ, রিস্টোর করুন". */
    fun onRestoreConfirmed() {
        val toRestore = staged ?: return
        if (_uiState.value.busy != null) return
        staged = null
        _uiState.update { it.copy(busy = BackupBusy.RESTORING, question = null, message = null) }
        viewModelScope.launch {
            when (val result = operations.applyRestore(toRestore)) {
                is RestoreApplyResult.NotStarted -> {
                    val text = if (toRestore.fromSafetyCopy) safetyErrorText(result.error) else restoreErrorText(result.error)
                    _uiState.update { it.copy(busy = null, message = BackupMessage.Error(text)) }
                }
                // The database is closed now; only a fresh start can show the data. The restarted
                // app tells the owner how it went (SettingsStore.takeRestoreNotice).
                RestoreApplyResult.Restored, RestoreApplyResult.RolledBack, RestoreApplyResult.Failed -> restarter.restart()
            }
        }
    }

    override fun onCleared() {
        // Leaving the screen with an unanswered question drops the unpacked file.
        if (_uiState.value.busy != BackupBusy.RESTORING) discardStaged()
    }

    private fun discardStaged() {
        staged?.let { operations.discard(it) }
        staged = null
    }

    private fun lastBackupText(): String? = operations.lastBackupAt()?.let { BanglaDates.dateTime(it, zone()) }

    private companion object {
        fun countsText(counts: BackupCounts) = CountsText(
            products = countText(counts.products),
            customers = countText(counts.customers),
            invoices = countText(counts.invoices),
            images = countText(counts.images),
        )

        @StringRes
        fun restoreErrorText(error: RestoreError): Int = when (error) {
            RestoreError.CANNOT_OPEN -> R.string.restore_error_open
            RestoreError.NOT_A_BACKUP -> R.string.restore_error_not_backup
            RestoreError.NEWER_VERSION -> R.string.restore_error_newer
            RestoreError.STORAGE_FULL -> R.string.restore_error_storage_full
            RestoreError.FAILED -> R.string.restore_error_failed
        }

        /** The safety copy is not a file the owner picked, so "not a backup" would make no sense. */
        @StringRes
        fun safetyErrorText(error: RestoreError): Int = when (error) {
            RestoreError.STORAGE_FULL -> R.string.restore_error_storage_full
            RestoreError.FAILED -> R.string.restore_error_failed
            RestoreError.CANNOT_OPEN, RestoreError.NOT_A_BACKUP, RestoreError.NEWER_VERSION -> R.string.safety_error_unusable
        }
    }
}
