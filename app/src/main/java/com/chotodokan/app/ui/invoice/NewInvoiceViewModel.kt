package com.chotodokan.app.ui.invoice

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.invoice.DraftLine
import com.chotodokan.app.domain.invoice.InvoiceDraft
import com.chotodokan.app.domain.invoice.InvoiceError
import com.chotodokan.app.domain.invoice.InvoiceFormErrors
import com.chotodokan.app.domain.invoice.InvoiceFormResult
import com.chotodokan.app.domain.invoice.InvoiceFormValidator
import com.chotodokan.app.domain.invoice.QuantityInput
import com.chotodokan.app.domain.invoice.QuantityInputError
import com.chotodokan.app.domain.invoice.InvoiceAmountError
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.money.MoneyParseError
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** One line of the invoice being written, ready to show. */
data class DraftLineRow(
    val index: Int,
    val name: String,
    /** "দাম ৳১২০ / পিস" parts: the price for this invoice and the unit. */
    val unitPriceText: String,
    val unit: String,
    /** Quantity with Bengali digits. */
    val quantityText: String,
    val lineTotalText: String,
    /** The cost price when this line sells below it (A7), otherwise null. */
    val belowCostText: String?,
    val canDecrement: Boolean,
)

/** Live numbers under the lines, formatted. */
data class SummaryText(
    val subtotal: String,
    val discount: String,
    val total: String,
    val paid: String,
    val due: String,
)

data class NewInvoiceUiState(
    /** Chosen customer's name, or null for a walk-in (সাধারণ ক্রেতা). */
    val customerName: String? = null,
    val lines: List<DraftLineRow> = emptyList(),
    val summary: SummaryText? = null,
    /** Field errors; shown only after the first save attempt so the form does not shout while typing. */
    val errors: InvoiceFormErrors = InvoiceFormErrors(),
    val isSaving: Boolean = false,
    /** True once anything was entered, so leaving asks first. */
    val hasChanges: Boolean = false,
) {
    val isWalkIn: Boolean get() = customerName == null
}

sealed interface NewInvoiceEvent {
    data class ShowMessage(@StringRes val messageRes: Int) : NewInvoiceEvent

    /** The invoice was saved: open its details. */
    data class Saved(val invoiceId: Long) : NewInvoiceEvent

    /** Put this text in the জমা field (the "পুরো টাকা জমা" button). */
    data class FillPaid(val text: String) : NewInvoiceEvent
}

/** Result of checking text typed in the quantity or price dialog: null means accepted. */
typealias DialogError = Int?

/**
 * নতুন ইনভয়েস (Milestone 5). The draft (customer, lines with their snapshot prices, ছাড় and
 * জমা text) lives in the [SavedStateHandle], so a half-written invoice survives rotation and
 * process death. Totals come from [InvoiceFormValidator], which uses the same
 * `InvoiceCalculator` that [InvoiceRepository.createInvoice] runs inside its transaction.
 */
class NewInvoiceViewModel(
    private val invoiceRepository: InvoiceRepository,
    private val productRepository: ProductRepository,
    private val customerRepository: CustomerRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private var draft: InvoiceDraft = restoreDraft()
    private var customerId: Long = savedState[KEY_CUSTOMER_ID] ?: WALK_IN
    private var customerName: String? = savedState[KEY_CUSTOMER_NAME]
    private var discountText: String = savedState[KEY_DISCOUNT] ?: ""
    private var paidText: String = savedState[KEY_PAID] ?: ""
    private var showErrors: Boolean = savedState[KEY_SHOW_ERRORS] ?: false
    private var isSaving = false

    private val _uiState = MutableStateFlow(buildState())
    val uiState: StateFlow<NewInvoiceUiState> = _uiState.asStateFlow()

    private val _events = Channel<NewInvoiceEvent>(Channel.BUFFERED)
    val events: Flow<NewInvoiceEvent> = _events.receiveAsFlow()

    init {
        // A customer picked before the app was closed may have been archived or renamed since.
        if (customerId != WALK_IN) viewModelScope.launch { refreshCustomer() }
    }

    // --- Customer ---

    /** From the customer picker: [WALK_IN] for সাধারণ ক্রেতা, otherwise a customer id. */
    fun onCustomerPicked(id: Long) {
        if (id == WALK_IN) {
            setCustomer(WALK_IN, null)
            return
        }
        viewModelScope.launch {
            val customer = loadOrNull { customerRepository.getById(id) }
            if (customer == null) {
                _events.send(NewInvoiceEvent.ShowMessage(R.string.customer_not_found))
            } else {
                setCustomer(customer.id, customer.name)
            }
        }
    }

    private suspend fun refreshCustomer() {
        val customer = loadOrNull { customerRepository.getById(customerId) } ?: return
        if (customer.name != customerName) setCustomer(customer.id, customer.name)
    }

    private fun setCustomer(id: Long, name: String?) {
        customerId = id
        customerName = name
        savedState[KEY_CUSTOMER_ID] = id
        savedState[KEY_CUSTOMER_NAME] = name
        publish()
    }

    // --- Lines ---

    /** From the product picker: adds one of the product, with its current name, unit and prices as the snapshot. */
    fun onProductPicked(productId: Long) {
        viewModelScope.launch {
            val product = loadOrNull { productRepository.getById(productId) }
            if (product == null) {
                _events.send(NewInvoiceEvent.ShowMessage(R.string.product_not_found))
                return@launch
            }
            updateDraft(draft.addProduct(product.id, product.name, product.unit, product.salePricePaisa, product.costPricePaisa))
        }
    }

    fun onIncrement(index: Int) = updateDraft(draft.increment(index))

    fun onDecrement(index: Int) = updateDraft(draft.decrement(index))

    fun onRemove(index: Int) = updateDraft(draft.remove(index))

    /** Quantity typed in the dialog. Returns the message to show, or null when it was applied. */
    fun onQuantityEntered(index: Int, text: String): DialogError =
        when (val result = QuantityInput.parse(text)) {
            is QuantityInput.Result.Valid -> {
                updateDraft(draft.setQuantity(index, result.quantity))
                null
            }
            is QuantityInput.Result.Invalid -> when (result.error) {
                QuantityInputError.INVALID -> R.string.invoice_quantity_invalid
                QuantityInputError.OUT_OF_RANGE -> R.string.invoice_quantity_out_of_range
            }
        }

    /** This invoice's price for one line, typed in the dialog. The product's own price does not change (A8). */
    fun onPriceEntered(index: Int, text: String): DialogError =
        when (val result = MoneyParser.parse(text)) {
            is MoneyParseResult.Success -> {
                updateDraft(draft.setPrice(index, result.paisa))
                null
            }
            is MoneyParseResult.Failure -> when (result.error) {
                MoneyParseError.EMPTY -> R.string.invoice_price_empty
                MoneyParseError.TOO_LARGE -> R.string.invoice_error_amount_too_large
                else -> R.string.invoice_error_amount_invalid
            }
        }

    /** Current quantity and price of a line, as text for its dialog. */
    fun quantityInputText(index: Int): String = draft.lines.getOrNull(index)?.quantity?.let(BanglaDigits::toBangla).orEmpty()

    fun priceInputText(index: Int): String =
        draft.lines.getOrNull(index)?.unitPricePaisa?.let(MoneyFormatter::formatForInput).orEmpty()

    // --- Amounts ---

    fun onDiscountChanged(text: String) {
        if (text == discountText) return
        discountText = text
        savedState[KEY_DISCOUNT] = text
        publish()
    }

    fun onPaidChanged(text: String) {
        if (text == paidText) return
        paidText = text
        savedState[KEY_PAID] = text
        publish()
    }

    /** "পুরো টাকা জমা": fills জমা with the current total. */
    fun onFullPaidClicked() {
        val summary = InvoiceFormValidator.summary(draft, discountText, paidText, isWalkIn = false) ?: return
        viewModelScope.launch { _events.send(NewInvoiceEvent.FillPaid(MoneyFormatter.formatForInput(summary.totalPaisa))) }
    }

    // --- Save ---

    fun onSaveClicked() {
        if (isSaving) return
        showErrors = true
        savedState[KEY_SHOW_ERRORS] = true
        val isWalkIn = customerId == WALK_IN
        when (val result = InvoiceFormValidator.validate(draft, discountText, paidText, isWalkIn)) {
            is InvoiceFormResult.Invalid -> publish(result.errors)
            is InvoiceFormResult.Valid -> save(result.totals.discountPaisa, result.totals.paidPaisa, isWalkIn)
        }
    }

    private fun save(discountPaisa: Long, paidPaisa: Long, isWalkIn: Boolean) {
        isSaving = true
        publish()
        val invoice = NewInvoice(
            customerId = if (isWalkIn) null else customerId,
            lines = draft.lines.map { it.toNewLine() },
            discountPaisa = discountPaisa,
            paidPaisa = paidPaisa,
        )
        viewModelScope.launch {
            when (val result = invoiceRepository.createInvoice(invoice)) {
                is WriteResult.Success -> {
                    // Keep isSaving: the screen closes, and a second tap must not save twice.
                    _events.send(NewInvoiceEvent.Saved(result.value.id))
                }
                is WriteResult.Failure -> {
                    isSaving = false
                    onSaveFailed(result.error)
                }
            }
        }
    }

    private suspend fun onSaveFailed(error: WriteError) {
        when (error) {
            is WriteError.InvalidInvoice -> {
                publish(error.error.toFormErrors())
                return
            }
            else -> publish()
        }
        val message = when (error) {
            WriteError.StorageFull -> R.string.error_storage_full
            WriteError.NotFound -> R.string.customer_not_found
            else -> R.string.error_save_failed
        }
        _events.send(NewInvoiceEvent.ShowMessage(message))
    }

    // --- State ---

    private fun updateDraft(newDraft: InvoiceDraft) {
        if (newDraft == draft) return
        draft = newDraft
        saveDraft(newDraft)
        publish()
    }

    /** Recomputes the screen state. [errors] replaces the current errors when given. */
    private fun publish(errors: InvoiceFormErrors? = null) {
        _uiState.value = buildState(errors)
    }

    private fun buildState(errors: InvoiceFormErrors? = null): NewInvoiceUiState {
        val isWalkIn = customerId == WALK_IN
        val shownErrors = when {
            errors != null -> errors
            !showErrors -> InvoiceFormErrors()
            else -> when (val result = InvoiceFormValidator.validate(draft, discountText, paidText, isWalkIn)) {
                is InvoiceFormResult.Invalid -> result.errors
                is InvoiceFormResult.Valid -> InvoiceFormErrors()
            }
        }
        val summary = InvoiceFormValidator.summary(draft, discountText, paidText, isWalkIn)?.let {
            SummaryText(
                subtotal = MoneyFormatter.format(it.subtotalPaisa),
                discount = MoneyFormatter.format(it.discountPaisa),
                total = MoneyFormatter.format(it.totalPaisa),
                paid = MoneyFormatter.format(it.paidPaisa),
                due = MoneyFormatter.format(it.duePaisa),
            )
        }
        return NewInvoiceUiState(
            customerName = if (isWalkIn) null else customerName.orEmpty(),
            lines = draft.lines.mapIndexed { index, line -> line.toRow(index) },
            summary = summary,
            errors = shownErrors,
            isSaving = isSaving,
            hasChanges = !draft.isEmpty || !isWalkIn || discountText.isNotBlank() || paidText.isNotBlank(),
        )
    }

    private fun DraftLine.toRow(index: Int) = DraftLineRow(
        index = index,
        name = name,
        unitPriceText = MoneyFormatter.format(unitPricePaisa),
        unit = unit,
        quantityText = BanglaDigits.toBangla(quantity),
        lineTotalText = MoneyFormatter.format(unitPricePaisa * quantity),
        belowCostText = if (isBelowCost) MoneyFormatter.format(unitCostPaisa) else null,
        canDecrement = quantity > 1,
    )

    private fun DraftLine.toNewLine() = NewInvoiceLine(
        productId = productId,
        name = name,
        unit = unit,
        quantity = quantity,
        unitPricePaisa = unitPricePaisa,
        unitCostPaisa = unitCostPaisa,
    )

    private fun InvoiceError.toFormErrors(): InvoiceFormErrors = when (this) {
        InvoiceError.NO_LINES -> InvoiceFormErrors(noLines = true)
        InvoiceError.NEGATIVE_DISCOUNT, InvoiceError.DISCOUNT_EXCEEDS_SUBTOTAL ->
            InvoiceFormErrors(discount = InvoiceAmountError.DISCOUNT_EXCEEDS_SUBTOTAL)
        InvoiceError.NEGATIVE_PAID, InvoiceError.PAID_EXCEEDS_TOTAL, InvoiceError.WALK_IN_NOT_FULLY_PAID ->
            InvoiceFormErrors(paid = InvoiceAmountError.PAID_EXCEEDS_TOTAL)
        else -> InvoiceFormErrors(tooLarge = true)
    }

    // The draft is stored as parallel arrays, which a Bundle can hold.
    private fun saveDraft(value: InvoiceDraft) {
        savedState[KEY_PRODUCT_IDS] = value.lines.map { it.productId }.toLongArray()
        savedState[KEY_NAMES] = ArrayList(value.lines.map { it.name })
        savedState[KEY_UNITS] = ArrayList(value.lines.map { it.unit })
        savedState[KEY_QUANTITIES] = value.lines.map { it.quantity }.toIntArray()
        savedState[KEY_PRICES] = value.lines.map { it.unitPricePaisa }.toLongArray()
        savedState[KEY_COSTS] = value.lines.map { it.unitCostPaisa }.toLongArray()
    }

    private fun restoreDraft(): InvoiceDraft {
        val ids = savedState.get<LongArray>(KEY_PRODUCT_IDS) ?: return InvoiceDraft()
        val names = savedState.get<ArrayList<String>>(KEY_NAMES) ?: return InvoiceDraft()
        val units = savedState.get<ArrayList<String>>(KEY_UNITS) ?: return InvoiceDraft()
        val quantities = savedState.get<IntArray>(KEY_QUANTITIES) ?: return InvoiceDraft()
        val prices = savedState.get<LongArray>(KEY_PRICES) ?: return InvoiceDraft()
        val costs = savedState.get<LongArray>(KEY_COSTS) ?: return InvoiceDraft()
        val size = ids.size
        if (listOf(names.size, units.size, quantities.size, prices.size, costs.size).any { it != size }) return InvoiceDraft()
        return InvoiceDraft((0 until size).map { i -> DraftLine(ids[i], names[i], units[i], quantities[i], prices[i], costs[i]) })
    }

    private suspend fun <T> loadOrNull(block: suspend () -> T?): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        null
    }

    companion object {
        /** Customer id meaning সাধারণ ক্রেতা (walk-in, no customer record). */
        const val WALK_IN = 0L

        private const val KEY_CUSTOMER_ID = "customerId"
        private const val KEY_CUSTOMER_NAME = "customerName"
        private const val KEY_DISCOUNT = "discount"
        private const val KEY_PAID = "paid"
        private const val KEY_SHOW_ERRORS = "showErrors"
        private const val KEY_PRODUCT_IDS = "lineProductIds"
        private const val KEY_NAMES = "lineNames"
        private const val KEY_UNITS = "lineUnits"
        private const val KEY_QUANTITIES = "lineQuantities"
        private const val KEY_PRICES = "linePrices"
        private const val KEY_COSTS = "lineCosts"
    }
}
