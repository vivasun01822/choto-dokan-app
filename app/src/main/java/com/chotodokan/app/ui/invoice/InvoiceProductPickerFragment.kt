package com.chotodokan.app.ui.invoice

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentPickListBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import com.chotodokan.app.ui.product.ProductListAdapter
import com.chotodokan.app.ui.product.ProductListViewModel
import kotlinx.coroutines.launch

/**
 * পণ্য বাছাই for নতুন ইনভয়েস: the active product list with search (the same view model and rows
 * as the পণ্য tab). Tapping a product hands its id back and closes the picker.
 */
class InvoiceProductPickerFragment : Fragment(R.layout.fragment_pick_list) {

    private val viewModel: ProductListViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            ProductListViewModel(appContainer.productRepository, appContainer.imageStore, handle)
        }
    }

    private var binding: FragmentPickListBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentPickListBinding.bind(view)
        binding = b
        b.pickHint.setText(R.string.pick_product_hint)
        b.searchLayout.hint = getString(R.string.product_search_hint)
        b.customerActions.isVisible = false

        val adapter = ProductListAdapter(
            scope = viewLifecycleOwner.lifecycleScope,
            loadThumbnail = viewModel::loadThumbnail,
            onClick = { row -> pick(row.id) },
        )
        b.pickList.adapter = adapter
        b.searchInput.doAfterTextChanged { viewModel.onQueryChanged(it?.toString().orEmpty()) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.rows)
                    // The পণ্য tab's empty message points to a button this screen does not have.
                    val message = when (state.emptyMessage) {
                        R.string.product_list_empty -> R.string.pick_product_empty
                        else -> state.emptyMessage
                    }
                    b.emptyText.isVisible = !state.isLoading && message != null
                    message?.let { b.emptyText.setText(it) }
                    b.pickList.isVisible = state.rows.isNotEmpty()
                }
            }
        }
    }

    private fun pick(productId: Long) {
        val navController = findNavController()
        navController.previousBackStackEntry?.savedStateHandle?.set(InvoicePicks.PRODUCT, productId)
        navController.popBackStack()
    }

    override fun onDestroyView() {
        binding?.pickList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
