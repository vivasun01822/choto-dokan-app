package com.chotodokan.app.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.dao.ReportDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.entity.CustomerEntity
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.entity.ReportTotals
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.invoice.DateRange
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.ChartPeriod
import com.chotodokan.app.domain.report.SalesChart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Milestone 8 report totals against a hand-calculated fixture (docs/05-milestones.md, A14):
 * active invoices only, snapshot prices and costs, discount, both ends of the day, payments by
 * payment date with void payments left out, and 5,000 invoices in under a second.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ReportRepositoryTest {

    private val zone = ZoneId.of("Asia/Dhaka")
    private val db = inMemoryDatabase()
    private val reports = ReportRepository(db)
    private val invoices = InvoiceRepository(db, clock = { at(10, 0) }, zone = { zone })
    private val customers = CustomerRepository(db, clock = { at(10, 0) })

    /** The fixture's report day, 10 December 2026 in Dhaka. */
    private val day = LocalDate.of(2026, 12, 10)

    @After
    fun tearDown() = db.close()

    private fun at(hour: Int, minute: Int, dayOffset: Long = 0, second: Int = 0, nanos: Int = 0): Long =
        ZonedDateTime.of(day.plusDays(dayOffset).atTime(hour, minute, second, nanos), zone).toInstant().toEpochMilli()

    private fun line(quantity: Int, price: Long, cost: Long) = NewInvoiceLine(null, "পণ্য", "পিস", quantity, price, cost)

    private suspend fun sale(customerId: Long?, date: Long, lines: List<NewInvoiceLine>, discount: Long = 0, paid: Long): Long =
        invoices.createInvoice(NewInvoice(customerId, lines, discountPaisa = discount, paidPaisa = paid, invoiceDate = date))
            .value().id

    private val dayRange get() = DayRange(day, day).millis(zone)
    private val monthRange get() = DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).millis(zone)

    /**
     * The fixture, all amounts in paisa:
     * - a: walk-in, day 09:00, 2 × 120.00 (cost 90.00) + 3 × 50.50 (cost 30.25), discount 10.00:
     *   subtotal 391.50, total 381.50, paid 381.50, cost 270.75.
     * - b: রহিম, day 13:30, 1 × 500 (cost 400), paid 200: due created 300.
     * - c: করিম, the last millisecond of the day, 4 × 25 (cost 30, below cost), discount 5, paid 0:
     *   subtotal 100, total 95, due created 95, cost 120.
     * - d: রহিম, day 15:00, 1 × 1000 (cost 700), paid 1000, then cancelled: left out.
     * - e: রহিম, the day before at 20:00, 1 × 300 (cost 200), paid 0.
     * - f: walk-in, the next day at 00:00 exactly, 1 × 999 (cost 500).
     * - g: রহিম, two days before, 1 × 400 (cost 100), paid 0; later cancelled.
     * Payments: 100 from রহিম the day before (no invoice); 50 from রহিম on the day towards g
     * (void once g is cancelled); 150 from রহিম on the day at 18:00 towards e (an older invoice);
     * 20 from করিম on the day at 19:00 (no invoice).
     */
    private fun fixture() = runBlocking {
        val rahim = customers.add("রহিম").value()
        val karim = customers.add("করিম").value()
        sale(null, at(9, 0), listOf(line(2, 12_000, 9_000), line(3, 5_050, 3_025)), discount = 1_000, paid = 38_150)
        sale(rahim, at(13, 30), listOf(line(1, 50_000, 40_000)), paid = 20_000)
        sale(karim, at(23, 59, second = 59, nanos = 999_000_000), listOf(line(4, 2_500, 3_000)), discount = 500, paid = 0)
        val d = sale(rahim, at(15, 0), listOf(line(1, 100_000, 70_000)), paid = 100_000)
        val e = sale(rahim, at(20, 0, dayOffset = -1), listOf(line(1, 30_000, 20_000)), paid = 0)
        sale(null, at(0, 0, dayOffset = 1), listOf(line(1, 99_900, 50_000)), paid = 99_900)
        val g = sale(rahim, at(12, 0, dayOffset = -2), listOf(line(1, 40_000, 10_000)), paid = 0)
        customers.recordPayment(rahim, 10_000, paidAt = at(21, 0, dayOffset = -1)).value()
        customers.recordPayment(rahim, 5_000, paidAt = at(10, 0), invoiceId = g).value()
        customers.recordPayment(rahim, 15_000, paidAt = at(18, 0), invoiceId = e).value()
        customers.recordPayment(karim, 2_000, paidAt = at(19, 0)).value()
        invoices.cancelInvoice(d, "ভুল").value()
        invoices.cancelInvoice(g, "ফেরত").value()
    }

    @Test
    fun oneDay_matchesTheHandCalculatedFixture() = runTest {
        fixture()
        val totals = reports.getTotals(dayRange)
        assertEquals(
            ReportTotals(
                invoiceCount = 3, // a, b, c (d cancelled, e/g before, f after)
                subtotalPaisa = 39_150 + 50_000 + 10_000,
                discountPaisa = 1_000 + 500,
                salesPaisa = 38_150 + 50_000 + 9_500,
                costPaisa = 27_075 + 40_000 + 12_000,
                duesCreatedPaisa = 30_000 + 9_500,
                duesCollectedPaisa = 15_000 + 2_000, // the 50 towards cancelled g is void
                cancelledCount = 1,
            ),
            totals,
        )
        assertEquals(97_650L, totals.salesPaisa)
        assertEquals(18_575L, totals.profitPaisa) // ৳১৮৫.৭৫
        // Profit is also Σ(line total − cost × quantity) − discount.
        assertEquals((24_000 - 18_000) + (15_150 - 9_075) + (50_000 - 40_000) + (10_000 - 12_000) - 1_500L, totals.profitPaisa)
        assertEquals(totals, reports.observeTotals(dayRange).first())
    }

    @Test
    fun wholeMonth_matchesTheHandCalculatedFixture() = runTest {
        fixture()
        assertEquals(
            ReportTotals(
                invoiceCount = 5, // a, b, c, e, f
                subtotalPaisa = 99_150 + 30_000 + 99_900,
                discountPaisa = 1_500,
                salesPaisa = 97_650 + 30_000 + 99_900,
                costPaisa = 79_075 + 20_000 + 50_000,
                duesCreatedPaisa = 39_500 + 30_000,
                duesCollectedPaisa = 17_000 + 10_000,
                cancelledCount = 2, // d and g
            ),
            reports.getTotals(monthRange),
        )
    }

    @Test
    fun theDayBefore_andTheDayAfter_getTheirOwnInvoicesAndPayments() = runTest {
        fixture()
        val before = reports.getTotals(DayRange(day.minusDays(1), day.minusDays(1)).millis(zone))
        assertEquals(1, before.invoiceCount) // e
        assertEquals(30_000L, before.duesCreatedPaisa)
        assertEquals(10_000L, before.duesCollectedPaisa)
        assertEquals(0, before.cancelledCount)
        val after = reports.getTotals(DayRange(day.plusDays(1), day.plusDays(1)).millis(zone))
        assertEquals(1, after.invoiceCount) // f at 00:00 belongs to the next day
        assertEquals(99_900L, after.salesPaisa)
        assertEquals(49_900L, after.profitPaisa)
    }

    @Test
    fun weekGraph_addsActiveInvoicesToTheirDays_cancelledAndLaterOnesLeftOut() = runTest {
        fixture()
        val days = SalesChart.days(ChartPeriod.WEEK, day, DayRange(day, day))
        val sales = reports.observeSales(days.millis(zone)).first()
        val week = SalesChart.group(sales, days, zone)
        // a + b + c on the day; e the day before; g (two days before) was cancelled; f is the next day.
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 30_000L, 38_150L + 50_000 + 9_500), week.map { it.salesPaisa })
    }

    @Test
    fun weekGraph_updatesLive_whenAnInvoiceIsCancelled() = runTest {
        val id = sale(null, at(11, 0), listOf(line(1, 7_000, 5_000)), paid = 7_000)
        val range = SalesChart.days(ChartPeriod.WEEK, day, DayRange(day, day)).millis(zone)
        assertEquals(7_000L, reports.observeSales(range).first().sumOf { it.paisa })
        invoices.cancelInvoice(id).value()
        assertEquals(0L, reports.observeSales(range).first().sumOf { it.paisa })
    }

    @Test
    fun noSales_isAllZero() = runTest {
        assertEquals(ReportTotals.EMPTY, reports.getTotals(dayRange))
        assertEquals(0L, ReportTotals.EMPTY.profitPaisa)
    }

    @Test
    fun aLoss_isANegativeProfit() = runTest {
        sale(null, at(11, 0), listOf(line(2, 1_000, 1_500)), paid = 2_000)
        assertEquals(-1_000L, reports.getTotals(dayRange).profitPaisa)
    }

    @Test
    fun totals_updateLive_whenAnInvoiceIsAddedOrCancelled() = runTest {
        val flow = reports.observeTotals(dayRange)
        assertEquals(0, flow.first().invoiceCount)
        val id = sale(null, at(11, 0), listOf(line(1, 5_000, 2_000)), paid = 5_000)
        assertEquals(1, flow.first().invoiceCount)
        assertEquals(3_000L, flow.first().profitPaisa)
        invoices.cancelInvoice(id).value()
        val afterCancel = flow.first()
        assertEquals(0, afterCancel.invoiceCount)
        assertEquals(0L, afterCancel.salesPaisa)
        assertEquals(1, afterCancel.cancelledCount)
    }

    @Test
    fun totalDue_countsOnlyWhatCustomersOwe() = runTest {
        val owes = customers.add("রহিম").value()
        val owed = customers.add("করিম").value()
        sale(owes, at(9, 0), listOf(line(1, 10_000, 0)), paid = 0) // owes 100
        val cancelled = sale(owed, at(9, 0), listOf(line(1, 5_000, 0)), paid = 0)
        customers.recordPayment(owed, 5_000).value() // not towards the invoice
        invoices.cancelInvoice(cancelled).value() // the shop now owes করিম 50
        assertEquals(-5_000L, customers.getDue(owed))
        assertEquals(10_000L, customers.observeTotalDue().first())
    }

    @Test
    fun totalsQuery_readsOnlyThePeriod_throughTheDateIndex() {
        val plan = db.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN " + ReportDao.TOTALS_QUERY.replace(":fromInclusive", "0").replace(":toExclusive", "1"),
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("detail"))) }
        }
        // Every read of invoices by period goes through the date index; looking up a payment's
        // invoice by its id is fine. Older SQLite writes "SEARCH TABLE invoices AS i".
        val invoiceReads = plan.filter { Regex("""(SCAN|SEARCH)( TABLE)? (invoices|i)\b""").containsMatchIn(it) }
            .filterNot { "PRIMARY KEY" in it }
        assertEquals(plan.toString(), 7, invoiceReads.size)
        assertTrue(plan.toString(), invoiceReads.all { "index_invoices_invoice_date" in it })
    }

    @Test
    fun fiveThousandInvoices_loadInUnderASecond() {
        // A file database, like the app's, with 5,000 invoices of 3 lines over this month,
        // 10% of them cancelled, and 500 payments.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(PERF_DB)
        val fileDb = Room.databaseBuilder(context, AppDatabase::class.java, PERF_DB).build()
        try {
            val month = DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
            val range: DateRange = month.millis(zone)
            val expected = runBlocking { seed(fileDb, range) }

            val repository = ReportRepository(fileDb)
            val started = System.nanoTime()
            val totals = runBlocking { repository.observeTotals(range).first() }
            val millis = (System.nanoTime() - started) / 1_000_000
            println("ReportRepositoryTest: 5,000 invoices loaded in $millis ms")
            assertEquals(expected, totals)
            assertTrue("5,000 invoices took $millis ms", millis < 1_000)
        } finally {
            fileDb.close()
            context.deleteDatabase(PERF_DB)
        }
    }

    /** Adds the timing fixture and returns its totals, worked out row by row. */
    private suspend fun seed(fileDb: AppDatabase, range: DateRange): ReportTotals {
        var count = 0
        var cancelled = 0
        var subtotal = 0L
        var discount = 0L
        var sales = 0L
        var cost = 0L
        var duesCreated = 0L
        var collected = 0L
        fileDb.withTransaction {
            val customerId = fileDb.customerDao().insert(
                CustomerEntity(name = "রহিম", phone = null, address = null, isActive = true, createdAt = 0, updatedAt = 0),
            )
            val span = range.toExclusive - range.fromInclusive
            for (i in 0 until 5_000) {
                val date = range.fromInclusive + span * i / 5_000
                val lines = (0 until 3).map { j ->
                    val quantity = 1 + (i + j) % 4
                    val price = 1_000L + (i * 37 + j * 101) % 9_000
                    Triple(quantity, price, price * 3 / 4)
                }
                val lineSum = lines.sumOf { it.first * it.second }
                val disc = if (i % 7 == 0) 500L else 0L
                val total = lineSum - disc
                val forCustomer = i % 5 == 0
                val paid = if (forCustomer) total / 2 else total
                val isCancelled = i % 10 == 3
                val id = fileDb.invoiceDao().insertInvoice(
                    InvoiceEntity(
                        invoiceNumber = "2026-%04d".format(i + 1),
                        customerId = if (forCustomer) customerId else null,
                        customerNameSnapshot = if (forCustomer) "রহিম" else "সাধারণ ক্রেতা",
                        customerPhoneSnapshot = null,
                        invoiceDate = date,
                        subtotalPaisa = lineSum,
                        discountPaisa = disc,
                        totalPaisa = total,
                        paidPaisa = paid,
                        status = if (isCancelled) InvoiceStatus.CANCELLED else InvoiceStatus.ACTIVE,
                        cancelledAt = if (isCancelled) date else null,
                        createdAt = date,
                    ),
                )
                fileDb.invoiceDao().insertItems(
                    lines.map { (q, p, c) ->
                        InvoiceItemEntity(
                            invoiceId = id, productId = null, productNameSnapshot = "পণ্য $i", unitSnapshot = "পিস",
                            quantity = q, unitPricePaisa = p, unitCostPaisa = c, lineTotalPaisa = q * p,
                        )
                    },
                )
                if (isCancelled) {
                    cancelled++
                } else {
                    count++
                    subtotal += lineSum
                    discount += disc
                    sales += total
                    cost += lines.sumOf { it.first * it.third }
                    duesCreated += total - paid
                }
                if (forCustomer && i % 10 == 0) {
                    // Every other customer invoice gets a payment towards it, one hour later.
                    val amount = (total - paid) / 2
                    fileDb.paymentDao().insert(
                        CustomerPaymentEntity(
                            customerId = customerId, invoiceId = id, amountPaisa = amount,
                            paidAt = date + 3_600_000, createdAt = date,
                        ),
                    )
                    if (!isCancelled && date + 3_600_000 < range.toExclusive) collected += amount
                }
            }
        }
        return ReportTotals(count, subtotal, discount, sales, cost, duesCreated, collected, cancelled)
    }

    private companion object {
        const val PERF_DB = "report-timing.db"
    }
}
