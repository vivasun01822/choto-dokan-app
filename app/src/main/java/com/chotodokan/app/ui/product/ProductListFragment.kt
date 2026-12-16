package com.chotodokan.app.ui.product

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentProductListBinding
import com.chotodokan.app.ui.common.appContainer
import com.chotodokan.app.ui.common.savedStateViewModelFactory
import kotlinx.coroutines.launch

/**
 * পণ্য tab: search, product rows and "নতুন পণ্য". The same screen, opened with
 * `archived = true`, lists products removed from the list so they can be brought back.
 */
class ProductListFragment : Fragment(R.layout.fragment_product_list) {

    private val viewModel: ProductListViewModel by viewModels {
        savedStateViewModelFactory { handle ->
            ProductListViewModel(appContainer.productRepository, appContainer.imageStore, handle)
        }
    }

    private var binding: FragmentProductListBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentProductListBinding.bind(view)
        binding = b
        val archived = arguments?.getBoolean(ProductListViewModel.ARG_ARCHIVED) ?: false

        val adapter = ProductListAdapter(
            scope = viewLifecycleOwner.lifecycleScope,
            loadThumbnail = viewModel::loadThumbnail,
            onClick = { row -> openForm(row.id) },
        )
        b.productList.adapter = adapter

        b.searchLayout.isVisible = !archived
        b.archivedHint.isVisible = archived
        b.showArchivedButton.isVisible = !archived
        b.newProductButton.isVisible = !archived

        b.searchInput.doAfterTextChanged { viewModel.onQueryChanged(it?.toString().orEmpty()) }
        b.newProductButton.setOnClickListener { openForm(NEW_PRODUCT) }
        b.showArchivedButton.setOnClickListener {
            findNavController().navigate(R.id.action_products_to_archived)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.rows)
                    b.emptyText.isVisible = !state.isLoading && state.emptyMessage != null
                    state.emptyMessage?.let { b.emptyText.setText(it) }
                    b.productList.isVisible = state.rows.isNotEmpty()
                }
            }
        }
    }

    private fun openForm(productId: Long) {
        findNavController().navigate(
            R.id.action_global_product_form,
            bundleOf(ProductFormViewModel.ARG_PRODUCT_ID to productId),
        )
    }

    override fun onDestroyView() {
        binding?.productList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        const val NEW_PRODUCT = 0L
    }
}
