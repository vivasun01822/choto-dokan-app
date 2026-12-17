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
enum class BackupBusy { BACKING_UP, CHECKING, RESTORING }

/** Counts written with Bengali digits, for "পণ্য ১২০টি, কাস্টমার ৩৫ জন, …". */
data class CountsText(val products: String, val customers: String, val invoices: String, val images: String)

/** The question asked before a restore: when the backup was made and what it holds. */
data class RestoreQuestion(val createdAt: String, val counts: CountsText)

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
            when (val result = operations.prepareRestore(source)) {
                is RestoreCheckResult.Ready -> {
                    staged = result.staged
                    val question = RestoreQuestion(
                        createdAt = BanglaDates.dateTime(result.staged.createdAt, zone()),
                        counts = countsText(result.staged.counts),
                    )
                    _uiState.update { it.copy(busy = null, question = question) }
                }
                is RestoreCheckResult.Rejected ->
                    _uiState.update { it.copy(busy = null, message = BackupMessage.Error(restoreErrorText(result.error))) }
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
                is RestoreApplyResult.NotStarted ->
                    _uiState.update { it.copy(busy = null, message = BackupMessage.Error(restoreErrorText(result.error))) }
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
    }
}
