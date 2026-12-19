package com.chotodokan.app.pdf

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.ChotoDokanApp
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import com.chotodokan.app.testutil.resetFileProviderCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * File handling around the PDF: where it is written, its name, the temporary file, old files and
 * errors. The real drawing needs Android's PDF engine, which Robolectric does not have, so a fake
 * renderer stands in; the real one is checked on the CI emulators (docs/05-milestones.md, M6).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class InvoicePdfExporterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var now = System.currentTimeMillis()
    private val rendered = mutableListOf<InvoicePdfContent>()

    private fun exporter(render: (InvoicePdfContent, OutputStream) -> Int = ::fakeRender) = InvoicePdfExporter(
        context,
        container.invoiceRepository,
        container.settingsStore,
        render = render,
        ioDispatcher = Dispatchers.Unconfined,
        clock = { now },
    )

    private fun fakeRender(content: InvoicePdfContent, out: OutputStream): Int {
        rendered += content
        out.write("%PDF-1.4 fake ${content.fileName}".toByteArray())
        return 2
    }

    private fun sale(): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = null,
                lines = listOf(NewInvoiceLine(null, "স্ত্রীর শাড়ি", "পিস", 1, 120_000, 90_000)),
                paidPaisa = 120_000,
            ),
        ).value().id
    }

    @After
    fun tearDown() {
        container.database.close()
    }

    @Test
    fun makesThePdf_inTheSharedCacheFolder_withAnAsciiName() = runBlocking {
        val id = sale()
        val result = exporter().make(id) as PdfResult.Ready
        val year = java.time.LocalDate.now().year
        assertEquals(File(File(context.cacheDir, "invoices"), "invoice-$year-0001.pdf"), result.file)
        assertTrue(result.file.readText().startsWith("%PDF"))
        assertEquals(2, result.pageCount)
        assertEquals("ইনভয়েস ${com.chotodokan.app.domain.BanglaDigits.toBangla("$year-0001")}", result.title)
        assertEquals("স্ত্রীর শাড়ি", rendered.single().rows.single().name)
        assertEquals(listOf(result.file.name), result.file.parentFile!!.list()!!.toList())   // no temporary file left

        resetFileProviderCache()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
        assertEquals("content://com.chotodokan.app.fileprovider/invoices/invoice-$year-0001.pdf", uri.toString())
    }

    @Test
    fun shopName_fromSettings_isUsed() = runBlocking {
        assertTrue(container.settingsStore.setShopInfo(com.chotodokan.app.data.local.ShopInfo(name = "রাজ্জাক স্টোর")))
        exporter().make(sale())
        assertEquals("রাজ্জাক স্টোর", rendered.single().shopName)
    }

    @Test
    fun savedPdfSettings_areUsed() = runBlocking {
        assertTrue(container.settingsStore.setPdfSettings(PdfSettings(PdfPaperSize.A5, showPaymentLines = false, closingNote = "")))
        exporter().make(sale())
        val content = rendered.single()
        assertEquals(PdfPaperSize.A5, content.paperSize)
        assertEquals(3, content.totals.size)   // উপমোট, ছাড়, মোট only
        assertEquals(null, content.closingLine)
    }

    @Test
    fun sample_usesTheGivenChoices_andTheSavedShop_andTouchesNoInvoice() = runBlocking {
        assertTrue(container.settingsStore.setShopInfo(com.chotodokan.app.data.local.ShopInfo(name = "রাজ্জাক স্টোর")))
        val result = exporter().makeSample(PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, closingNote = "আবার আসবেন"))
            as PdfResult.Ready
        assertEquals("invoice-sample.pdf", result.file.name)
        val content = rendered.single()
        assertEquals("রাজ্জাক স্টোর", content.shopName)
        assertEquals(PdfPaperSize.A5, content.paperSize)
        assertEquals("আবার আসবেন", content.closingLine)
        assertEquals(listOf("চাল", "প্লাস্টিকের বালতি", "সয়াবিন তেল"), content.rows.map { it.name })
        assertEquals("ইনভয়েস নং: নমুনা", content.detailLines.first())
        assertTrue(content.detailLines.none { it.startsWith("মোবাইল") })
        assertEquals("বাকি ৳২৯০", content.totals.last().let { "${it.label} ${it.amount}" })
        assertTrue(container.invoiceRepository.observeDetail(1).first() == null)   // nothing was saved
    }

    @Test
    fun makingItAgain_replacesTheFile() = runBlocking {
        val id = sale()
        val first = exporter().make(id) as PdfResult.Ready
        val second = exporter().make(id) as PdfResult.Ready
        assertEquals(first.file, second.file)
        assertEquals(1, second.file.parentFile!!.listFiles()!!.size)
    }

    @Test
    fun pdfsOlderThanADay_andLeftoverTemporaryFiles_areRemoved() = runBlocking {
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val old = File(dir, "invoice-2025-0007.pdf").apply { writeText("old"); setLastModified(now - 25L * 3_600_000) }
        val recent = File(dir, "invoice-2026-0003.pdf").apply { writeText("recent"); setLastModified(now - 3_600_000) }
        val leftover = File(dir, "invoice-2026-0004.pdf.tmp").apply { writeText("half") }

        exporter().make(sale())

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertFalse(leftover.exists())
    }

    @Test
    fun unknownInvoice_isNotFound() = runBlocking {
        assertEquals(PdfResult.Failed(PdfError.NOT_FOUND), exporter().make(999))
        assertTrue(rendered.isEmpty())
    }

    @Test
    fun noSpace_isReportedAsStorageFull_andNothingIsLeftBehind() = runBlocking {
        val id = sale()
        val result = exporter { _, _ -> throw IOException("write failed: ENOSPC (No space left on device)") }.make(id)
        assertEquals(PdfResult.Failed(PdfError.STORAGE_FULL), result)
        assertTrue(File(context.cacheDir, "invoices").list().orEmpty().isEmpty())
    }

    @Test
    fun anyOtherFailure_isReported_notThrown() = runBlocking {
        val id = sale()
        assertEquals(PdfResult.Failed(PdfError.FAILED), exporter { _, _ -> throw IllegalStateException("boom") }.make(id))
        assertEquals(PdfResult.Failed(PdfError.FAILED), exporter { _, _ -> throw OutOfMemoryError() }.make(id))
        assertTrue(File(context.cacheDir, "invoices").list().orEmpty().isEmpty())
    }
}
