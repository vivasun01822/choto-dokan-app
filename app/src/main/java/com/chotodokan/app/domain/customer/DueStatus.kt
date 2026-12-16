package com.chotodokan.app.domain.customer

/**
 * How a customer's balance reads (docs/03-database-schema.md §3.3 rule 5). A negative due
 * happens when a cancelled invoice had been covered by earlier payments: the shop then owes
 * the customer that money.
 */
enum class DueStatus {
    /** Nothing owed either way ("বাকি নেই"). */
    SETTLED,

    /** The customer owes the shop ("বাকি ৳…"). */
    OWES,

    /** The shop owes the customer ("কাস্টমার পাবেন ৳…"). */
    SHOP_OWES;

    companion object {
        fun of(duePaisa: Long): DueStatus = when {
            duePaisa > 0 -> OWES
            duePaisa < 0 -> SHOP_OWES
            else -> SETTLED
        }
    }
}
