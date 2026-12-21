package com.chotodokan.app

import android.content.Context
import com.chotodokan.app.data.backup.AutoBackupRunner
import com.chotodokan.app.data.backup.AutoBackupScheduler
import com.chotodokan.app.data.backup.WorkManagerAutoBackupScheduler
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.drive.DriveAuthorizer
import com.chotodokan.app.data.drive.DriveClient
import com.chotodokan.app.data.drive.GoogleDriveAuthorizer
import com.chotodokan.app.data.local.AutoBackupStore
import com.chotodokan.app.data.local.GuideStore
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.local.SendSettingsStore
import com.chotodokan.app.share.ContactsWhatsAppChecker
import com.chotodokan.app.share.WhatsAppAccountChecker
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.repository.BackupOperations
import com.chotodokan.app.data.repository.BackupRepository
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.domain.auth.AuthValidator
import com.chotodokan.app.pdf.InvoicePdfExporter
import com.chotodokan.app.pdf.InvoicePdfMaker
import com.chotodokan.app.pdf.SamplePdfMaker
import java.io.File

/**
 * Holds the app's long-lived objects. Created once in [ChotoDokanApp] (ADR-03).
 * Everything is created lazily, so the database is opened only when a screen first needs it.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }

    val authValidator: AuthValidator by lazy { AuthValidator() }

    /** Whether the step-by-step tips are on and which screens have shown them (A20). */
    val guideStore: GuideStore by lazy { GuideStore(appContext) }

    /** Whether "SMS-এ হিসাব পাঠান" is offered (ADR-20); off until turned on in সেটিংস. */
    val sendSettings: SendSettingsStore by lazy { SendSettingsStore(appContext) }

    /** Whether a customer's number has WhatsApp, from the phone's contacts (ADR-21); a fake in tests. */
    var whatsAppAccountChecker: WhatsAppAccountChecker by LazyVar { ContactsWhatsAppChecker(appContext) }

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }

    val imageStore: ImageStore by lazy { ImageStore(appContext) }

    val productRepository: ProductRepository by lazy { ProductRepository(database.productDao(), imageStore) }

    val customerRepository: CustomerRepository by lazy { CustomerRepository(database) }

    val invoiceRepository: InvoiceRepository by lazy { InvoiceRepository(database) }

    val calculationRepository: CalculationRepository by lazy { CalculationRepository(database.calculationDao()) }

    /** Sales and profit totals for the রিপোর্ট screen and the home cards (M8). */
    val reportRepository: ReportRepository by lazy { ReportRepository(database) }

    /** Backup and restore (M10). A `var` so screen tests can swap in a fake. */
    var backupOperations: BackupOperations by LazyVar { BackupRepository(appContext, database, settingsStore) }

    /** The automatic Google Drive backup's settings and history (ADR-19). */
    val autoBackupStore: AutoBackupStore by lazy { AutoBackupStore(appContext) }

    /** Plans the midnight and hourly jobs (ADR-19). A `var` so screen tests can record calls instead. */
    var autoBackupScheduler: AutoBackupScheduler by LazyVar { WorkManagerAutoBackupScheduler(appContext) }

    /** Gets Drive access tokens from Google Play services (ADR-19). A `var` for tests. */
    var driveAuthorizer: DriveAuthorizer by LazyVar { GoogleDriveAuthorizer(appContext) }

    /** One automatic Drive backup; run by the jobs above. */
    val autoBackupRunner: AutoBackupRunner by lazy {
        AutoBackupRunner(
            store = autoBackupStore,
            backups = backupOperations,
            authorizer = driveAuthorizer,
            driveFor = { token -> DriveClient(token) },
            workDirectory = File(appContext.cacheDir, "auto_backup"),
        )
    }

    /** Restarts the app after a restore (M10). A `var` so tests can record the restart instead. */
    var appRestarter: AppRestarter by LazyVar { ProcessAppRestarter(appContext) }

    /** Invoice PDFs for sharing and printing (M6). A `var` so screen tests can swap in a fake renderer. */
    var invoicePdfMaker: InvoicePdfMaker by LazyVar { InvoicePdfExporter(appContext, invoiceRepository, settingsStore) }

    /** The made-up invoice shown by "নমুনা দেখুন" on ইনভয়েস PDF (M11). A `var` for screen tests. */
    var samplePdfMaker: SamplePdfMaker by LazyVar { InvoicePdfExporter(appContext, invoiceRepository, settingsStore) }
}

/** A lazily created value that can be replaced, for test doubles. */
private class LazyVar<T>(private val create: () -> T) {
    private var value: Any? = UNSET

    @Suppress("UNCHECKED_CAST")
    operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T {
        if (value === UNSET) value = create()
        return value as T
    }

    operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, newValue: T) {
        value = newValue
    }

    private object UNSET
}
