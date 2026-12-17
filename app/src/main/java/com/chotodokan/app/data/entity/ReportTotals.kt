package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo

/**
 * Totals for one report period (Milestone 8, docs/03-database-schema.md §3.3 rule 6, A14).
 * All amounts are paisa and come from the invoices' own snapshot columns.
 *
 * - [invoiceCount], [subtotalPaisa], [discountPaisa], [salesPaisa], [costPaisa] and
 *   [duesCreatedPaisa] count ACTIVE invoices dated in the period only.
 * - [salesPaisa] is what was billed after the discount (Σ total).
 * - [costPaisa] is Σ unit cost × quantity of those invoices' lines.
 * - [duesCreatedPaisa] is what was left unpaid at the sale (Σ total − paid at the sale).
 * - [duesCollectedPaisa] is the টাকা জমা recorded in the period (by payment date), also towards
 *   older invoices; a payment towards a cancelled invoice is void and not counted (A9).
 * - [cancelledCount] is the number of cancelled invoices dated in the period, which are left out.
 */
data class ReportTotals(
    @ColumnInfo(name = "invoice_count") val invoiceCount: Int,
    @ColumnInfo(name = "subtotal_paisa") val subtotalPaisa: Long,
    @ColumnInfo(name = "discount_paisa") val discountPaisa: Long,
    @ColumnInfo(name = "sales_paisa") val salesPaisa: Long,
    @ColumnInfo(name = "cost_paisa") val costPaisa: Long,
    @ColumnInfo(name = "dues_created_paisa") val duesCreatedPaisa: Long,
    @ColumnInfo(name = "dues_collected_paisa") val duesCollectedPaisa: Long,
    @ColumnInfo(name = "cancelled_count") val cancelledCount: Int,
) {
    /** লাভ: sales after discount minus cost (= Σ(line total − cost × quantity) − discount). Negative = loss. */
    val profitPaisa: Long get() = salesPaisa - costPaisa

    companion object {
        val EMPTY = ReportTotals(0, 0, 0, 0, 0, 0, 0, 0)
    }
}
