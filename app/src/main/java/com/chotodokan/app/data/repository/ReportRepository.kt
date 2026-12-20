package com.chotodokan.app.data.repository

import com.chotodokan.app.data.dao.ReportDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.entity.ReportTotals
import com.chotodokan.app.domain.invoice.DateRange
import com.chotodokan.app.domain.report.DatedAmount
import kotlinx.coroutines.flow.Flow

/**
 * Sales and profit reports (Milestone 8, docs/01-requirements.md §1.4 item 7, A14). Read only:
 * only ACTIVE invoices count, from their snapshot columns, so a later product change or a
 * cancelled invoice never changes a report the wrong way.
 */
class ReportRepository(
    database: AppDatabase,
    private val reportDao: ReportDao = database.reportDao(),
) {

    /** Live totals for invoices dated, and payments made, in [range]. */
    fun observeTotals(range: DateRange): Flow<ReportTotals> =
        reportDao.observeTotals(range.fromInclusive, range.toExclusive)

    suspend fun getTotals(range: DateRange): ReportTotals = reportDao.getTotals(range.fromInclusive, range.toExclusive)

    /** Live date and total of each active invoice dated in [range] (the home graph, A20). */
    fun observeSales(range: DateRange): Flow<List<DatedAmount>> =
        reportDao.observeSales(range.fromInclusive, range.toExclusive)
}
