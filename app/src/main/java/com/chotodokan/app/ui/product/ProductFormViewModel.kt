package com.chotodokan.app.ui.product

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.local.ImageImportError
import com.chotodokan.app.data.local.ImageImportResult
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.repository.WriteError
import com.chotodokan.app.data.repository.WriteResult
import com.chotodokan.app.domain.money.MoneyFormatter
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser
import com.chotodokan.app.domain.product.ProductFieldError
import com.chotodokan.app.domain.product.ProductFormInput
import com.chotodokan.app.domain.product.ProductFormResult
import com.chotodokan.app.domain.product.ProductFormValidator
import com.chotodokan.app.domain.product.ProductUnits
import com.chotodokan.app.domain.product.ValidProduct
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** What the photo area shows. */
sealed interface PhotoState {
    data object None : PhotoState

    /** The product has a photo file name, but the file is gone or unreadable: placeholder + message. */
    data object Missing : PhotoState

    data class Shown(val preview: Bitmap) : PhotoState
}

data class ProductFormUiState(
    val isNew: Boolean,
    val isLoading: Boolean = !isNew,
    val isArchived: Boolean = false,
    val units: List<String> = ProductUnits.ALL,
    val selectedUnit: String = ProductUnits.DEFAULT,
    val photo: PhotoState = PhotoState.None,
    val isPhotoBusy: Boolean = false,
    @StringRes val nameError: Int? = null,
    @StringRes val salePriceError: Int? = null,
    @StringRes val costPriceError: Int? = null,
    @StringRes val unitError: Int? = null,
    val showBelowCostWarning: Boolean = false,
    val isSaving: Boolean = false,
) {
    val canRemovePhoto: Boolean get() = photo != PhotoState.None && !isPhotoBusy
}

sealed interface ProductFormEvent {
    /** Put the saved product's text into the fields (once, when an existing product is opened). */
    data class FillFields(val name: String, val salePriceText: String, val costPriceText: String) : ProductFormEvent

    /** Open the camera app; it writes the photo to [uri]. */
    data class LaunchCamera(val uri: Uri) : ProductFormEvent

    data class ShowMessage(@StringRes val messageRes: Int) : ProductFormEvent

    /** Close the form and show [messageRes]. */
    data class Finished(@StringRes val messageRes: Int) : ProductFormEvent
}

/**
 * Add or edit one product (Milestone 3).
 *
 * Photo lifecycle (ADR-08): a new photo is saved to `product_images/` as soon as it is taken
 * or picked, so it can be previewed. It belongs to the product only once "সংরক্ষণ করুন" succeeds;
 * then [ProductRepository.update] deletes the photo it replaced. A photo that was never saved
 * (replaced again, removed, or the form closed without saving) is deleted here.
 * The photo names and the camera URI live in [SavedStateHandle], so a camera app that pushes
 * this app out of memory does not lose the picture.
 */
class ProductFormViewModel(
    private val repository: ProductRepository,
    private val imageStore: ImageStore,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val productId: Long = savedState[ARG_PRODUCT_ID] ?: 0L
    private val isNew = productId == 0L

    private val _uiState = MutableStateFlow(
        ProductFormUiState(isNew = isNew, selectedUnit = savedState[KEY_UNIT] ?: ProductUnits.DEFAULT),
    )
    val uiState: StateFlow<ProductFormUiState> = _uiState.asStateFlow()

    private val _events = Channel<ProductFormEvent>(Channel.BUFFERED)
    val events: Flow<ProductFormEvent> = _events.receiveAsFlow()

    /** Photo the product has in the database (null for a new product or no photo). */
    private var savedImage: String?
        get() = savedState[KEY_SAVED_IMAGE]
        set(value) { savedState[KEY_SAVED_IMAGE] = value }

    /** Photo the form shows now. Differs from [savedImage] until the form is saved. */
    private var currentImage: String?
        get() = savedState[KEY_CURRENT_IMAGE]
        set(value) { savedState[KEY_CURRENT_IMAGE] = value }

    init {
        _uiState.update { it.copy(units = ProductUnits.choicesFor(it.selectedUnit)) }
        if (isNew) refreshPhoto() else load()
    }

    private fun load() {
        viewModelScope.launch {
            val product = try {
                repository.getById(productId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                null
            }
            if (product == null) {
                _events.send(ProductFormEvent.Finished(R.string.product_not_found))
                return@launch
            }
            val firstOpen = savedState.get<Boolean>(KEY_LOADED) != true
            if (firstOpen) {
                savedState[KEY_LOADED] = true
                savedImage = product.imageFile
                currentImage = product.imageFile
                savedState[KEY_UNIT] = product.unit
                _events.send(
                    ProductFormEvent.FillFields(
                        name = product.name,
                        salePriceText = MoneyFormatter.formatForInput(product.salePricePaisa),
                        costPriceText = MoneyFormatter.formatForInput(product.costPricePaisa),
                    ),
                )
            }
            val unit: String = savedState[KEY_UNIT] ?: product.unit
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isArchived = !product.isActive,
                    selectedUnit = unit,
                    units = ProductUnits.choicesFor(unit),
                )
            }
            refreshPhoto()
        }
    }

    // --- fields ---

    fun onUnitSelected(unit: String) {
        savedState[KEY_UNIT] = unit
        _uiState.update { it.copy(selectedUnit = unit, unitError = null) }
    }

    fun onNameEdited() = _uiState.update { it.copy(nameError = null) }

    /** Clears price errors and shows the "below cost" warning while the user types. */
    fun onPricesEdited(salePriceText: String, costPriceText: String) {
        val sale = (MoneyParser.parse(salePriceText) as? MoneyParseResult.Success)?.paisa
        val cost = (MoneyParser.parse(costPriceText) as? MoneyParseResult.Success)?.paisa
        _uiState.update {
            it.copy(
                salePriceError = null,
                costPriceError = null,
                showBelowCostWarning = sale != null && cost != null && sale < cost,
            )
        }
    }

    fun onSaveClicked(name: String, salePriceText: String, costPriceText: String) {
        val state = _uiState.value
        if (state.isSaving || state.isLoading || state.isPhotoBusy) return
        val input = ProductFormInput(name, salePriceText, costPriceText, state.selectedUnit)
        when (val result = ProductFormValidator.validate(input)) {
            is ProductFormResult.Invalid -> _uiState.update {
                it.copy(
                    nameError = result.errors.name?.let(::nameMessage),
                    salePriceError = result.errors.salePrice?.let { e -> priceMessage(e, isSale = true) },
                    costPriceError = result.errors.costPrice?.let { e -> priceMessage(e, isSale = false) },
                    unitError = result.errors.unit?.let { R.string.product_error_unit_empty },
                )
            }
            is ProductFormResult.Valid -> save(result.product)
        }
    }

    private fun save(product: ValidProduct) {
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val image = currentImage
            val result = if (isNew) {
                repository.add(product.name, product.salePricePaisa, product.costPricePaisa, product.unit, image)
            } else {
                repository.update(productId, product.name, product.salePricePaisa, product.costPricePaisa, product.unit, image)
            }
            when (result) {
                is WriteResult.Success -> {
                    savedImage = image // now owned by the product; never discarded by this form
                    _events.send(ProductFormEvent.Finished(R.string.product_saved))
                }
                is WriteResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(ProductFormEvent.ShowMessage(writeErrorMessage(result.error)))
                }
            }
        }
    }

    // --- archive ---

    fun onArchiveConfirmed() = setActive(active = false, done = R.string.product_archived)

    fun onRestoreClicked() = setActive(active = true, done = R.string.product_restored)

    private fun setActive(active: Boolean, @StringRes done: Int) {
        if (isNew || _uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            when (val result = repository.setActive(productId, active)) {
                is WriteResult.Success -> _events.send(ProductFormEvent.Finished(done))
                is WriteResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(ProductFormEvent.ShowMessage(writeErrorMessage(result.error)))
                }
            }
        }
    }

    // --- photo ---

    fun onTakePhotoClicked() {
        if (_uiState.value.isPhotoBusy) return
        viewModelScope.launch {
            val uri = try {
                imageStore.newCaptureUri()
            } catch (e: IOException) {
                _events.send(ProductFormEvent.ShowMessage(R.string.product_photo_failed))
                return@launch
            } catch (e: IllegalArgumentException) {
                _events.send(ProductFormEvent.ShowMessage(R.string.product_photo_failed))
                return@launch
            }
            savedState[KEY_CAPTURE_URI] = uri
            _events.send(ProductFormEvent.LaunchCamera(uri))
        }
    }

    /** The phone has no camera app to answer the request. */
    fun onCameraUnavailable() {
        savedState.remove<Uri>(KEY_CAPTURE_URI)
        viewModelScope.launch {
            imageStore.clearCaptures()
            _events.send(ProductFormEvent.ShowMessage(R.string.product_camera_unavailable))
        }
    }

    /**
     * The camera app returned. Some camera apps report "cancelled" even after saving a photo
     * (risk R5), so the file is read either way; a cancelled, empty capture fails quietly.
     */
    fun onPhotoTaken(reportedSuccess: Boolean) {
        val uri: Uri = savedState[KEY_CAPTURE_URI] ?: return
        savedState.remove<Uri>(KEY_CAPTURE_URI)
        importPhoto(uri, reportFailure = reportedSuccess, clearCaptures = true)
    }

    fun onGalleryUnavailable() {
        viewModelScope.launch { _events.send(ProductFormEvent.ShowMessage(R.string.product_gallery_unavailable)) }
    }

    fun onGalleryPicked(uri: Uri?) {
        if (uri != null) importPhoto(uri, reportFailure = true, clearCaptures = false)
    }

    fun onRemovePhotoClicked() {
        if (_uiState.value.isPhotoBusy) return
        replaceCurrentImage(null)
        refreshPhoto()
    }

    private fun importPhoto(uri: Uri, reportFailure: Boolean, clearCaptures: Boolean) {
        _uiState.update { it.copy(isPhotoBusy = true) }
        viewModelScope.launch {
            val result = imageStore.importPhoto(uri)
            if (clearCaptures) imageStore.clearCaptures()
            when (result) {
                is ImageImportResult.Saved -> replaceCurrentImage(result.fileName)
                is ImageImportResult.Failed -> if (reportFailure) {
                    _events.send(ProductFormEvent.ShowMessage(photoErrorMessage(result.error)))
                }
            }
            refreshPhoto()
        }
    }

    /** Shows [fileName] and deletes the previous photo if it was never saved to the product. */
    private fun replaceCurrentImage(fileName: String?) {
        val previous = currentImage
        currentImage = fileName
        if (previous != null && previous != savedImage && previous != fileName) imageStore.discard(previous)
    }

    private fun refreshPhoto() {
        viewModelScope.launch {
            val file = currentImage
            val photo = if (file == null) {
                PhotoState.None
            } else {
                imageStore.loadPreview(file, PREVIEW_EDGE_PX)?.let { PhotoState.Shown(it) } ?: PhotoState.Missing
            }
            _uiState.update { it.copy(photo = photo, isPhotoBusy = false) }
        }
    }

    override fun onCleared() {
        // Closed without saving: a photo taken for this form is not used by any product.
        val pending = currentImage
        if (pending != null && pending != savedImage) imageStore.discard(pending)
        super.onCleared()
    }

    // --- messages ---

    private fun nameMessage(error: ProductFieldError): Int = when (error) {
        ProductFieldError.NAME_TOO_LONG -> R.string.product_error_name_too_long
        else -> R.string.product_error_name_empty
    }

    private fun priceMessage(error: ProductFieldError, isSale: Boolean): Int = when (error) {
        ProductFieldError.PRICE_EMPTY -> if (isSale) R.string.product_error_sale_empty else R.string.product_error_cost_empty
        ProductFieldError.PRICE_TOO_MANY_DECIMALS -> R.string.product_error_price_decimals
        ProductFieldError.PRICE_TOO_LARGE -> R.string.product_error_price_too_large
        else -> R.string.product_error_price_invalid
    }

    private fun writeErrorMessage(error: WriteError): Int = when (error) {
        WriteError.StorageFull -> R.string.error_storage_full
        WriteError.NotFound -> R.string.product_not_found
        else -> R.string.error_save_failed
    }

    private fun photoErrorMessage(error: ImageImportError): Int = when (error) {
        ImageImportError.STORAGE_FULL -> R.string.error_storage_full
        ImageImportError.TOO_LARGE -> R.string.product_photo_too_large
        ImageImportError.UNREADABLE, ImageImportError.WRITE_FAILED -> R.string.product_photo_failed
    }

    companion object {
        /** Navigation argument: the product to edit, or 0 for a new product. */
        const val ARG_PRODUCT_ID = "productId"

        /** Preview on the form is decoded near this size. */
        const val PREVIEW_EDGE_PX = 640

        private const val KEY_LOADED = "loaded"
        private const val KEY_UNIT = "unit"
        private const val KEY_SAVED_IMAGE = "savedImage"
        private const val KEY_CURRENT_IMAGE = "currentImage"
        private const val KEY_CAPTURE_URI = "captureUri"
    }
}
