package com.chotodokan.app.ui.customer

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvalidReason
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.customer.CustomerFieldError
import com.chotodokan.app.domain.customer.CustomerFormInput
import com.chotodokan.app.domain.customer.CustomerFormResult
import com.chotodokan.app.domain.customer.CustomerFormValidator
import com.chotodokan.app.domain.customer.ValidCustomer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CustomerFormUiState(
    val isNew: Boolean,
    val isLoading: Boolean = !isNew,
    val isArchived: Boolean = false,
    @StringRes val nameError: Int? = null,
    @StringRes val phoneError: Int? = null,
    @StringRes val addressError: Int? = null,
    val isSaving: Boolean = false,
)

sealed interface CustomerFormEvent {
    /** Put the saved customer's text into the fields (once, when an existing customer is opened). */
    data class FillFields(val name: String, val phone: String, val address: String) : CustomerFormEvent

    data class ShowMessage(@StringRes val messageRes: Int) : CustomerFormEvent

    /** Close the form and show [messageRes]. */
    data class Finished(@StringRes val messageRes: Int) : CustomerFormEvent
}

/** Add or edit one customer, archive or restore them (Milestone 4). */
class CustomerFormViewModel(
    private val repository: CustomerRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val customerId: Long = savedState[ARG_CUSTOMER_ID] ?: 0L
    private val isNew = customerId == 0L

    private val _uiState = MutableStateFlow(CustomerFormUiState(isNew = isNew))
    val uiState: StateFlow<CustomerFormUiState> = _uiState.asStateFlow()

    private val _events = Channel<CustomerFormEvent>(Channel.BUFFERED)
    val events: Flow<CustomerFormEvent> = _events.receiveAsFlow()

    init {
        if (!isNew) load()
    }

    private fun load() {
        viewModelScope.launch {
            val customer = try {
                repository.getById(customerId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                null
            }
            if (customer == null) {
                _events.send(CustomerFormEvent.Finished(R.string.customer_not_found))
                return@launch
            }
            if (savedState.get<Boolean>(KEY_LOADED) != true) {
                savedState[KEY_LOADED] = true
                _events.send(
                    CustomerFormEvent.FillFields(
                        name = customer.name,
                        phone = customer.phone?.let(BanglaDigits::toBangla).orEmpty(),
                        address = customer.address.orEmpty(),
                    ),
                )
            }
            _uiState.update { it.copy(isLoading = false, isArchived = !customer.isActive) }
        }
    }

    fun onNameEdited() = _uiState.update { it.copy(nameError = null) }

    fun onPhoneEdited() = _uiState.update { it.copy(phoneError = null) }

    fun onAddressEdited() = _uiState.update { it.copy(addressError = null) }

    fun onSaveClicked(name: String, phone: String, address: String) {
        val state = _uiState.value
        if (state.isSaving || state.isLoading) return
        when (val result = CustomerFormValidator.validate(CustomerFormInput(name, phone, address))) {
            is CustomerFormResult.Invalid -> _uiState.update {
                it.copy(
                    nameError = result.errors.name?.let(::fieldMessage),
                    phoneError = result.errors.phone?.let(::fieldMessage),
                    addressError = result.errors.address?.let(::fieldMessage),
                )
            }
            is CustomerFormResult.Valid -> save(result.customer)
        }
    }

    private fun save(customer: ValidCustomer) {
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val result = if (isNew) {
                repository.add(customer.name, customer.phone, customer.address)
            } else {
                repository.update(customerId, customer.name, customer.phone, customer.address)
            }
            when (result) {
                is WriteResult.Success -> _events.send(CustomerFormEvent.Finished(R.string.customer_saved))
                is WriteResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(CustomerFormEvent.ShowMessage(writeErrorMessage(result.error)))
                }
            }
        }
    }

    fun onArchiveConfirmed() = setActive(active = false, done = R.string.customer_archived)

    fun onRestoreClicked() = setActive(active = true, done = R.string.customer_restored)

    private fun setActive(active: Boolean, @StringRes done: Int) {
        if (isNew || _uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            when (val result = repository.setActive(customerId, active)) {
                is WriteResult.Success -> _events.send(CustomerFormEvent.Finished(done))
                is WriteResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(CustomerFormEvent.ShowMessage(writeErrorMessage(result.error)))
                }
            }
        }
    }

    private fun fieldMessage(error: CustomerFieldError): Int = when (error) {
        CustomerFieldError.NAME_EMPTY -> R.string.customer_error_name_empty
        CustomerFieldError.NAME_TOO_LONG -> R.string.customer_error_name_too_long
        CustomerFieldError.PHONE_INVALID -> R.string.customer_error_phone_invalid
        CustomerFieldError.ADDRESS_TOO_LONG -> R.string.customer_error_address_too_long
    }

    private fun writeErrorMessage(error: WriteError): Int = when (error) {
        WriteError.StorageFull -> R.string.error_storage_full
        WriteError.NotFound -> R.string.customer_not_found
        is WriteError.Invalid -> when (error.reason) {
            InvalidReason.NAME_EMPTY -> R.string.customer_error_name_empty
            InvalidReason.NAME_TOO_LONG -> R.string.customer_error_name_too_long
            InvalidReason.PHONE_INVALID -> R.string.customer_error_phone_invalid
            else -> R.string.error_save_failed
        }
        else -> R.string.error_save_failed
    }

    companion object {
        /** Navigation argument: the customer to edit, or 0 for a new customer. */
        const val ARG_CUSTOMER_ID = "customerId"
        private const val KEY_LOADED = "loaded"
    }
}
