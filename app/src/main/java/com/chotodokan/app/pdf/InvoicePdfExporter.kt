package com.chotodokan.app.pdf

import android.annotation.SuppressLint
import android.content.Context
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.repository.InvoiceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** What went wrong while making a PDF. */
enum class PdfError { NOT_FOUND, STORAGE_FULL, FAILED }

sealed interface PdfResult {
    /** [file] is in `cacheDir/invoices/`, shared through the app's FileProvider. */
    data class Ready(val file: File, val pageCount: Int, val title: String) : PdfResult
    data class Failed(val error: PdfError) : PdfResult
}

/** Makes the PDF of one invoice. An interface so screens can be tested without rendering. */
interface InvoicePdfMaker {
    suspend fun make(invoiceId: Long): PdfResult
}

/**
 * Makes an invoice PDF in `cacheDir/invoices/` (ADR-10) for sharing or printing.
 *
 * Never throws (except for coroutine cancellation): any failure becomes [PdfResult.Failed], and
 * nothing in the database is touched. The PDF is written to a temporary file and renamed, so a
 * half-written file is never shared. PDFs older than a day are removed each time, and Android may
 * clear the cache folder on its own when space runs low.
 */
class InvoicePdfExporter(
    context: Context,
    private val invoiceRepository: InvoiceRepository,
    private val settingsStore: SettingsStore,
    private val render: (InvoicePdfContent, OutputStream) -> Int = InvoicePdfRenderer(context.applicationContext)::render,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : InvoicePdfMaker {

    private val appContext = context.applicationContext
    private val factory = InvoicePdfContentFactory({ id, args -> appContext.getString(id, *args) })

    val directory: File = File(appContext.cacheDir, DIRECTORY)

    override suspend fun make(invoiceId: Long): PdfResult = try {
        val detail = invoiceRepository.observeDetail(invoiceId).first()
        if (detail == null) {
            PdfResult.Failed(PdfError.NOT_FOUND)
        } else {
            val content = factory.build(detail, settingsStore.shopInfo())
            withContext(ioDispatcher) { write(content) }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (io: IOException) {
        PdfResult.Failed(if (isNoSpace(io)) PdfError.STORAGE_FULL else PdfError.FAILED)
    } catch (e: Exception) {
        PdfResult.Failed(PdfError.FAILED)
    } catch (oom: OutOfMemoryError) {
        PdfResult.Failed(PdfError.FAILED)
    }

    private fun write(content: InvoicePdfContent): PdfResult {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("cannot create $directory")
        removeOldFiles()
        val target = File(directory, content.fileName)
        val temporary = File(directory, content.fileName + TEMP_SUFFIX)
        try {
            val pages = FileOutputStream(temporary).use { out ->
                render(content, out).also { out.fd.sync() }
            }
            if (!temporary.renameTo(target)) throw IOException("cannot rename $temporary")
            return PdfResult.Ready(target, pages, content.documentTitle)
        } finally {
            temporary.delete()
        }
    }

    private fun removeOldFiles() {
        val cutoff = clock() - MAX_AGE_MILLIS
        directory.listFiles()?.forEach { file ->
            if (file.name.endsWith(TEMP_SUFFIX) || file.lastModified() < cutoff) file.delete()
        }
    }

    private fun isNoSpace(error: IOException): Boolean =
        error.message.orEmpty().let { "ENOSPC" in it || "No space" in it } || isLowOnSpace()

    /** Only explains a write that already failed; nothing is reserved in advance. */
    @SuppressLint("UsableSpace")
    private fun isLowOnSpace(): Boolean = appContext.cacheDir.usableSpace < MIN_FREE_BYTES

    companion object {
        /** Must match `res/xml/file_paths.xml`. */
        const val DIRECTORY = "invoices"
        private const val TEMP_SUFFIX = ".tmp"
        private const val MAX_AGE_MILLIS = 24L * 60 * 60 * 1000
        private const val MIN_FREE_BYTES = 1L * 1024 * 1024
    }
}
