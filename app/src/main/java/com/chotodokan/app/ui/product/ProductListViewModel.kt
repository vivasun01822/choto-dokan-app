package com.chotodokan.app.ui.product

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotodokan.app.R
import com.chotodokan.app.data.entity.ProductEntity
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.domain.money.MoneyFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One row of the product list, ready to show. */
data class ProductRow(
    val id: Long,
    val name: String,
    /** Sale price with Bengali digits, for example "৳১২০". */
    val priceText: String,
    val unit: String,
    val imageFile: String?,
)

data class ProductListUiState(
    val archived: Boolean,
    val isLoading: Boolean = true,
    val query: String = "",
    val rows: List<ProductRow> = emptyList(),
    /** Shown instead of the list when it is empty or could not be read. */
    @StringRes val emptyMessage: Int? = null,
)

/**
 * পণ্য tab (and the "সরানো পণ্য" list when [archived]). Search text is kept in the
 * [SavedStateHandle] so it survives process death; the list updates as the user types.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductListViewModel(
    private val repository: ProductRepository,
    private val imageStore: ImageStore,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val archived: Boolean = savedState[ARG_ARCHIVED] ?: false

    val uiState: StateFlow<ProductListUiState> = savedState.getStateFlow(KEY_QUERY, "")
        .flatMapLatest { query ->
            val products = if (archived) repository.observeArchived() else repository.observeActive(query)
            products
                .map { list -> loadedState(query, list) }
                .catch { emit(ProductListUiState(archived, isLoading = false, query = query, emptyMessage = R.string.error_list_failed)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ProductListUiState(archived))

    fun onQueryChanged(text: String) {
        if (savedState.get<String>(KEY_QUERY) != text) savedState[KEY_QUERY] = text
    }

    /** Small photo for a list row; null shows the placeholder. */
    suspend fun loadThumbnail(fileName: String): Bitmap? = imageStore.loadPreview(fileName, THUMBNAIL_EDGE_PX)

    private fun loadedState(query: String, products: List<ProductEntity>): ProductListUiState {
        val rows = products.map { it.toRow() }
        val emptyMessage = when {
            rows.isNotEmpty() -> null
            archived -> R.string.product_archived_empty
            query.isNotBlank() -> R.string.product_list_no_match
            else -> R.string.product_list_empty
        }
        return ProductListUiState(archived, isLoading = false, query = query, rows = rows, emptyMessage = emptyMessage)
    }

    private fun ProductEntity.toRow() = ProductRow(
        id = id,
        name = name,
        priceText = MoneyFormatter.format(salePricePaisa),
        unit = unit,
        imageFile = imageFile,
    )

    companion object {
        /** Navigation argument: show archived products instead of active ones. */
        const val ARG_ARCHIVED = "archived"
        private const val KEY_QUERY = "query"
        private const val STOP_TIMEOUT_MS = 5_000L

        /** Thumbnails are decoded near this size (the row shows them at 72dp). */
        const val THUMBNAIL_EDGE_PX = 256
    }
}
