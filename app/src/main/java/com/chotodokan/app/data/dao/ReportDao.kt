package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Query
import com.chotodokan.app.data.entity.ReportTotals
import com.chotodokan.app.domain.report.DatedAmount
import kotlinx.coroutines.flow.Flow

/**
 * Sales and profit report totals (Milestone 8). Read only. All the totals come from one query,
 * so they always agree with each other; the date range is [fromInclusive, toExclusive) in epoch
 * milliseconds. Uses the `invoice_date`, `invoice_id` and `paid_at` indexes; the `+` before
 * `status` keeps SQLite from picking the status index, which would read every active invoice
 * ever made instead of only those in the period.
 */
@Dao
interface ReportDao {

    @Query(TOTALS_QUERY)
    fun observeTotals(fromInclusive: Long, toExclusive: Long): Flow<ReportTotals>

    @Query(TOTALS_QUERY)
    suspend fun getTotals(fromInclusive: Long, toExclusive: Long): ReportTotals

    /**
     * Date and total after discount of each active invoice in the range, for the home graph (A20).
     * The days are worked out in Kotlin, in the phone's time zone. A week has few enough invoices
     * that one row each is cheap; the `invoice_date` index finds them.
     */
    @Query("SELECT invoice_date AS atMillis, total_paisa AS paisa FROM invoices WHERE $ACTIVE_IN_RANGE")
    fun observeSales(fromInclusive: Long, toExclusive: Long): Flow<List<DatedAmount>>

    companion object {
        const val ACTIVE_IN_RANGE =
            "+status = 'ACTIVE' AND invoice_date >= :fromInclusive AND invoice_date < :toExclusive"

        const val TOTALS_QUERY = """
            SELECT
              (SELECT COUNT(*) FROM invoices WHERE $ACTIVE_IN_RANGE) AS invoice_count,
              (SELECT COALESCE(SUM(subtotal_paisa), 0) FROM invoices WHERE $ACTIVE_IN_RANGE) AS subtotal_paisa,
              (SELECT COALESCE(SUM(discount_paisa), 0) FROM invoices WHERE $ACTIVE_IN_RANGE) AS discount_paisa,
              (SELECT COALESCE(SUM(total_paisa), 0) FROM invoices WHERE $ACTIVE_IN_RANGE) AS sales_paisa,
              (SELECT COALESCE(SUM(ii.unit_cost_paisa * ii.quantity), 0)
                 FROM invoices i JOIN invoice_items ii ON ii.invoice_id = i.id
                 WHERE +i.status = 'ACTIVE' AND i.invoice_date >= :fromInclusive AND i.invoice_date < :toExclusive
              ) AS cost_paisa,
              (SELECT COALESCE(SUM(total_paisa - paid_paisa), 0) FROM invoices WHERE $ACTIVE_IN_RANGE) AS dues_created_paisa,
              (SELECT COALESCE(SUM(p.amount_paisa), 0)
                 FROM customer_payments p LEFT JOIN invoices pi ON pi.id = p.invoice_id
                 WHERE p.paid_at >= :fromInclusive AND p.paid_at < :toExclusive
                   AND (p.invoice_id IS NULL OR pi.status = 'ACTIVE')
              ) AS dues_collected_paisa,
              (SELECT COUNT(*) FROM invoices
                 WHERE +status = 'CANCELLED' AND invoice_date >= :fromInclusive AND invoice_date < :toExclusive
              ) AS cancelled_count
        """
    }
}
