package com.chotodokan.app.ui.customer

import android.content.Context
import com.chotodokan.app.R
import com.chotodokan.app.domain.customer.DueStatus

/** "বাকি ৳১,২৫০", "বাকি নেই" or "কাস্টমার পাবেন ৳২০০": always words, never colour alone. */
internal fun Context.dueText(status: DueStatus, amountText: String): String = when (status) {
    DueStatus.OWES -> getString(R.string.due_owes, amountText)
    DueStatus.SETTLED -> getString(R.string.due_settled)
    DueStatus.SHOP_OWES -> getString(R.string.due_shop_owes, amountText)
}
