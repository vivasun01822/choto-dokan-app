package com.chotodokan.app.ui.product

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chotodokan.app.R
import com.chotodokan.app.databinding.ItemProductBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Rows of the product list: photo (or placeholder), name and "৳১২০ / পিস".
 * Photos are decoded off the main thread by [loadThumbnail]; a recycled row cancels its old load.
 */
class ProductListAdapter(
    private val scope: CoroutineScope,
    private val loadThumbnail: suspend (String) -> Bitmap?,
    private val onClick: (ProductRow) -> Unit,
) : ListAdapter<ProductRow, ProductListAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemProductBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) {
        holder.cancelLoad()
    }

    inner class Holder(private val binding: ItemProductBinding) : RecyclerView.ViewHolder(binding.root) {

        private var loadJob: Job? = null

        fun bind(row: ProductRow) {
            val context = binding.root.context
            binding.productName.text = row.name
            binding.productPrice.text = context.getString(R.string.product_price_per_unit, row.priceText, row.unit)
            binding.root.setOnClickListener { onClick(row) }

            cancelLoad()
            showPlaceholder()
            val file = row.imageFile ?: return
            loadJob = scope.launch {
                val bitmap = loadThumbnail(file)
                if (bitmap != null) {
                    binding.productPhoto.setImageBitmap(bitmap)
                    binding.productPhoto.contentDescription = context.getString(R.string.product_photo_description)
                }
            }
        }

        fun cancelLoad() {
            loadJob?.cancel()
            loadJob = null
        }

        private fun showPlaceholder() {
            binding.productPhoto.setImageResource(R.drawable.ic_product_placeholder)
            binding.productPhoto.contentDescription = binding.root.context.getString(R.string.product_no_photo_description)
        }
    }

    private object Diff : DiffUtil.ItemCallback<ProductRow>() {
        override fun areItemsTheSame(oldItem: ProductRow, newItem: ProductRow) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: ProductRow, newItem: ProductRow) = oldItem == newItem
    }
}
