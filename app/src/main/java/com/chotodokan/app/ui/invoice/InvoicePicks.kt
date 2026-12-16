package com.chotodokan.app.ui.invoice

/**
 * Keys under which the product and customer pickers hand their choice back to নতুন ইনভয়েস,
 * through the previous back stack entry's SavedStateHandle (survives process death).
 */
internal object InvoicePicks {
    /** Long: the chosen product's id. */
    const val PRODUCT = "pickedProductId"

    /** Long: the chosen customer's id, or [NewInvoiceViewModel.WALK_IN]. */
    const val CUSTOMER = "pickedCustomerId"
}
