package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small key-value settings backed by SharedPreferences (ADR-13).
 * Milestone 1 stores the login session flag. Milestone 6 reads the shop's name, address and phone
 * for the invoice PDF header; the screen that edits them comes with the settings in Milestone 11.
 * Milestone 10 keeps the time of the last backup and a one-time notice shown after a restore
 * restarts the app. None of these values is replaced by a restore except the shop details.
 * Milestone 11 adds the সেটিংস fields that edit the shop details ([ShopInfoStore]) and the
 * invoice PDF choices ([PdfSettingsStore]); a restore replaces both.
 */
class SettingsStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ShopInfoStore, PdfSettingsStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_LOGGED_IN, false)

    /**
     * Saves the session flag synchronously on [ioDispatcher] so it survives an immediate
     * app kill. Returns false if the value could not be written to disk.
     */
    suspend fun setLoggedIn(loggedIn: Boolean): Boolean = withContext(ioDispatcher) {
        prefs.edit().putBoolean(KEY_LOGGED_IN, loggedIn).commit()
    }

    /** Shop details for the invoice PDF header. Blank values are returned as null. */
    override fun shopInfo(): ShopInfo = ShopInfo(
        name = prefs.getString(KEY_SHOP_NAME, null)?.trim()?.takeIf { it.isNotEmpty() },
        address = prefs.getString(KEY_SHOP_ADDRESS, null)?.trim()?.takeIf { it.isNotEmpty() },
        phone = prefs.getString(KEY_SHOP_PHONE, null)?.trim()?.takeIf { it.isNotEmpty() },
    )

    /** Saves the shop details. Returns false if they could not be written to disk. */
    override suspend fun setShopInfo(info: ShopInfo): Boolean = withContext(ioDispatcher) {
        prefs.edit()
            .putString(KEY_SHOP_NAME, info.name)
            .putString(KEY_SHOP_ADDRESS, info.address)
            .putString(KEY_SHOP_PHONE, info.phone)
            .commit()
    }

    /** How new invoice PDFs look; the defaults until the owner changes them. */
    override fun pdfSettings(): PdfSettings = PdfSettings(
        paperSize = PdfPaperSize.entries.firstOrNull { it.name == prefs.getString(KEY_PDF_PAPER, null) }
            ?: PdfPaperSize.A4,
        showCustomerPhone = prefs.getBoolean(KEY_PDF_CUSTOMER_PHONE, true),
        showPaymentLines = prefs.getBoolean(KEY_PDF_PAYMENT_LINES, true),
        closingNote = if (prefs.contains(KEY_PDF_CLOSING_NOTE)) prefs.getString(KEY_PDF_CLOSING_NOTE, null).orEmpty() else null,
    )

    /** Saves the PDF choices. Returns false if they could not be written to disk. */
    override suspend fun setPdfSettings(settings: PdfSettings): Boolean = withContext(ioDispatcher) {
        prefs.edit()
            .putString(KEY_PDF_PAPER, settings.paperSize.name)
            .putBoolean(KEY_PDF_CUSTOMER_PHONE, settings.showCustomerPhone)
            .putBoolean(KEY_PDF_PAYMENT_LINES, settings.showPaymentLines)
            .apply {
                val note = settings.closingNote
                if (note == null) remove(KEY_PDF_CLOSING_NOTE) else putString(KEY_PDF_CLOSING_NOTE, note)
            }
            .commit()
    }

    /** When the last backup was written (epoch milliseconds), or null if never (M10). */
    fun lastBackupAt(): Long? = prefs.getLong(KEY_LAST_BACKUP_AT, 0L).takeIf { it > 0 }

    suspend fun setLastBackupAt(epochMillis: Long): Boolean = withContext(ioDispatcher) {
        prefs.edit().putLong(KEY_LAST_BACKUP_AT, epochMillis).commit()
    }

    /**
     * Saved just before a restore restarts the app, so the restarted app can say how it went.
     * Written with `commit()` because the process ends right after.
     */
    fun setRestoreNotice(notice: RestoreNotice): Boolean =
        prefs.edit().putString(KEY_RESTORE_NOTICE, notice.name).commit()

    /** Returns the notice saved by [setRestoreNotice] once, then forgets it. */
    fun takeRestoreNotice(): RestoreNotice? {
        val name = prefs.getString(KEY_RESTORE_NOTICE, null) ?: return null
        prefs.edit().remove(KEY_RESTORE_NOTICE).commit()
        return RestoreNotice.entries.firstOrNull { it.name == name }
    }

    companion object {
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_RESTORE_NOTICE = "restore_notice"
        private const val PREFS_NAME = "choto_dokan_settings"
        private const val KEY_LOGGED_IN = "is_logged_in"
        private const val KEY_SHOP_NAME = "shop_name"
        private const val KEY_SHOP_ADDRESS = "shop_address"
        private const val KEY_SHOP_PHONE = "shop_phone"
        private const val KEY_PDF_PAPER = "pdf_paper_size"
        private const val KEY_PDF_CUSTOMER_PHONE = "pdf_show_customer_phone"
        private const val KEY_PDF_PAYMENT_LINES = "pdf_show_payment_lines"
        private const val KEY_PDF_CLOSING_NOTE = "pdf_closing_note"
    }
}

/** Reads and saves the shop details; [SettingsStore] in the app, a fake in screen tests (M11). */
interface ShopInfoStore {
    /** The saved details; blank values are null. */
    fun shopInfo(): ShopInfo

    /** Saves the details. Returns false if they could not be written to disk. */
    suspend fun setShopInfo(info: ShopInfo): Boolean
}

/** Reads and saves the invoice PDF choices; [SettingsStore] in the app, a fake in tests (M11). */
interface PdfSettingsStore {
    fun pdfSettings(): PdfSettings

    /** Saves the choices. Returns false if they could not be written to disk. */
    suspend fun setPdfSettings(settings: PdfSettings): Boolean
}

/** The shop's own details, printed at the top of the invoice PDF. Phone is stored as typed (ASCII digits). */
data class ShopInfo(
    val name: String? = null,
    val address: String? = null,
    val phone: String? = null,
)

/** How a restore ended, told to the owner once the app has restarted (M10). */
enum class RestoreNotice {
    /** The backup's data is now in the app. */
    RESTORED,

    /** The safety copy kept before the last restore is back in the app. */
    SAFETY_RESTORED,

    /** Replacing the data failed; the data from before the restore was put back. */
    ROLLED_BACK,

    /** Replacing the data failed and putting the old data back failed too. */
    FAILED,
}
