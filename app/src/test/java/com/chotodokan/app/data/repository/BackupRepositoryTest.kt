package com.chotodokan.app.data.repository

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.backup.BackupManifestJson
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.local.RestoreNotice
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupShop
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.function.Supplier
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup and restore against a real file database, the way the app uses it (Milestone 10).
 * "Uninstall" closes the database and deletes the app's database, photos, cache and settings, so a
 * restore runs into the same empty app a reinstalled phone has.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class BackupRepositoryTest {

    @get:Rule
    val outside = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val imagesDir = File(context.filesDir, ImageStore.DIRECTORY)
    private val safetyDir = File(context.filesDir, BackupRepository.SAFETY_DIRECTORY)
    private val now = 1_765_000_000_000L
    private lateinit var database: AppDatabase
    private lateinit var settings: SettingsStore
    private var mover = FileMover { from, to -> from.renameTo(to) }

    @Before
    fun setUp() {
        database = openDatabase()
        settings = SettingsStore(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun openDatabase(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.FILE_NAME)
            .allowMainThreadQueries() // only for the checks this test reads directly
            .build()

    private fun repository() = BackupRepository(
        context = context,
        database = database,
        settingsStore = settings,
        clock = { now },
        fileMover = FileMover { from, to -> mover.rename(from, to) },
    )

    // ------------------------------------------------------------------ the shop's data

    private class Shop(val photoName: String, val photoBytes: ByteArray)

    private fun writePhoto(bytes: ByteArray): String {
        imagesDir.mkdirs()
        val name = "${UUID.randomUUID()}.jpg"
        File(imagesDir, name).writeBytes(bytes)
        return name
    }

    /** A product with a photo, one without, a customer with an invoice and a payment, a calculation and the shop's details. */
    private fun fillShop(): Shop = runBlocking {
        val bytes = ByteArray(5_000) { (it * 7).toByte() }
        val photo = writePhoto(bytes)
        val products = ProductRepository(database.productDao(), ImageStore(context))
        val rice = products.add("চাল", 7_000, 6_000, "কেজি", photo).value()
        products.add("ডাল", 12_000, 10_000).value()
        val customers = CustomerRepository(database)
        val karim = customers.add("করিম", "01711000000", "মিরপুর").value()
        val invoice = InvoiceRepository(database).createInvoice(
            NewInvoice(
                customerId = karim,
                lines = listOf(NewInvoiceLine(rice, "চাল", "কেজি", 2, 7_000, 6_000)),
                paidPaisa = 4_000,
            ),
        ).value()
        customers.recordPayment(karim, 5_000, invoiceId = invoice.id).value()
        CalculationRepository(database.calculationDao()).add("৫০+২৫", "৭৫").value()
        assertTrue(settings.setShopInfo(ShopInfo("রহিম স্টোর", "মিরপুর ১০, ঢাকা", "01711000000")))
        Shop(photo, bytes)
    }

    /** What a phone has after the app is uninstalled and installed again. */
    private fun uninstall() {
        database.close()
        context.deleteDatabase(AppDatabase.FILE_NAME)
        imagesDir.deleteRecursively()
        safetyDir.deleteRecursively()
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        context.getSharedPreferences("choto_dokan_settings", Context.MODE_PRIVATE).edit().clear().commit()
        database = openDatabase()
        settings = SettingsStore(context)
    }

    private fun backupFile(name: String = "choto-dokan-backup.zip"): File = File(outside.root, name)

    private fun backUp(file: File = backupFile()): BackupResult.Saved = runBlocking {
        when (val result = repository().createBackup(Uri.fromFile(file))) {
            is BackupResult.Saved -> result
            is BackupResult.Failed -> throw AssertionError("backup failed: ${result.error}")
        }
    }

    private fun prepare(file: File): RestoreCheckResult = runBlocking { repository().prepareRestore(Uri.fromFile(file)) }

    private fun prepareReady(file: File): StagedRestore = when (val result = prepare(file)) {
        is RestoreCheckResult.Ready -> result.staged
        is RestoreCheckResult.Rejected -> throw AssertionError("rejected: ${result.error}")
    }

    private fun query(sql: String): String? =
        database.openHelper.readableDatabase.query(sql).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun counts() = BackupCounts(
        products = database.countRows("products"),
        customers = database.countRows("customers"),
        invoices = database.countRows("invoices"),
        images = imagesDir.listFiles()?.size ?: 0,
    )

    // ------------------------------------------------------------------ zip helpers

    private fun entriesOf(file: File): LinkedHashMap<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        return entries
    }

    private fun zipOf(entries: Map<String, ByteArray>, name: String = "crafted.zip"): File {
        val file = File(outside.root, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((entryName, bytes) in entries) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    /** A good backup's entries with the manifest text changed by [change]. */
    private fun withManifest(good: File, change: (String) -> String): File {
        val entries = entriesOf(good)
        entries["manifest.json"] = change(String(entries.getValue("manifest.json"), Charsets.UTF_8)).toByteArray()
        return zipOf(entries)
    }

    /** A good backup's entries with its database changed by [change]. */
    private fun withDatabase(good: File, change: (SQLiteDatabase) -> Unit): File {
        val entries = entriesOf(good)
        val temp = File(outside.root, "edit-${UUID.randomUUID()}.db")
        temp.writeBytes(entries.getValue("database/choto_dokan.db"))
        SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READWRITE).use(change)
        entries["database/choto_dokan.db"] = temp.readBytes()
        return zipOf(entries)
    }

    // ------------------------------------------------------------------ backup

    @Test
    fun backup_writesManifestDatabaseAndPhotos() {
        val shop = fillShop()

        val saved = backUp()

        assertEquals(BackupCounts(products = 2, customers = 1, invoices = 1, images = 1), saved.counts)
        assertEquals(now, saved.savedAt)
        assertEquals(now, settings.lastBackupAt())
        val entries = entriesOf(backupFile())
        assertEquals(
            listOf("manifest.json", "database/choto_dokan.db", "product_images/${shop.photoName}"),
            entries.keys.toList(),
        )
        assertArrayEquals(shop.photoBytes, entries.getValue("product_images/${shop.photoName}"))
        val manifest = BackupManifestJson.read(String(entries.getValue("manifest.json")))!!
        assertEquals("choto-dokan-backup", manifest.format)
        assertEquals(AppDatabase.VERSION, manifest.dbVersion)
        assertEquals(now, manifest.createdAt)
        assertEquals(saved.counts, manifest.counts)
        assertEquals(BackupShop("রহিম স্টোর", "মিরপুর ১০, ঢাকা", "01711000000"), manifest.shop)
        // Nothing is left behind in the app's cache.
        assertFalse(File(context.cacheDir, BackupRepository.WORK_DIRECTORY).exists())
    }

    @Test
    fun backup_ofAnEmptyShop_works() {
        val saved = backUp()

        assertEquals(BackupCounts(0, 0, 0, 0), saved.counts)
        assertEquals(listOf("manifest.json", "database/choto_dokan.db"), entriesOf(backupFile()).keys.toList())
    }

    @Test
    fun backup_whenThePlaceRefusesTheFile_failsAndKeepsNoDate() = runBlocking {
        fillShop()
        // A folder cannot be opened as a file.
        val folder = outside.newFolder("not-a-file")

        val result = repository().createBackup(Uri.fromFile(folder))

        assertEquals(BackupResult.Failed(BackupError.WRITE_FAILED), result)
        assertNull(settings.lastBackupAt())
        assertFalse(File(context.cacheDir, BackupRepository.WORK_DIRECTORY).exists())
    }

    @Test
    fun backup_whenStorageIsFull_saysSo() = runBlocking {
        fillShop()
        val target = Uri.parse("content://com.example.documents/document/full")
        shadowOf(context.contentResolver).registerOutputStreamSupplier(
            target,
            Supplier<OutputStream> {
                object : OutputStream() {
                    override fun write(b: Int) {
                        throw IOException("write failed: ENOSPC (No space left on device)")
                    }
                }
            },
        )

        val result = repository().createBackup(target)

        assertEquals(BackupResult.Failed(BackupError.STORAGE_FULL), result)
        assertNull(settings.lastBackupAt())
    }

    @Test
    fun backup_whenTheWriteBreaksOff_saysWriteFailed() = runBlocking {
        fillShop()
        val target = Uri.parse("content://com.example.documents/document/broken")
        shadowOf(context.contentResolver).registerOutputStreamSupplier(
            target,
            Supplier<OutputStream> {
                object : OutputStream() {
                    override fun write(b: Int) {
                        throw IOException("connection closed")
                    }
                }
            },
        )

        assertEquals(BackupResult.Failed(BackupError.WRITE_FAILED), repository().createBackup(target))
    }

    // ------------------------------------------------------------------ round trip

    @Test
    fun backupUninstallReinstallRestore_bringsBackAllDataAndPhotos() {
        val shop = fillShop()
        backUp()
        uninstall()
        assertEquals(BackupCounts(0, 0, 0, 0), counts())
        assertEquals(ShopInfo(), settings.shopInfo())

        val staged = prepareReady(backupFile())
        assertEquals(BackupCounts(products = 2, customers = 1, invoices = 1, images = 1), staged.counts)
        assertEquals(now, staged.createdAt)
        val result = runBlocking { repository().applyRestore(staged) }

        assertEquals(RestoreApplyResult.Restored, result)
        assertFalse(database.isOpen)
        // The app restarts here; the restarted app opens the database again.
        database = openDatabase()
        assertEquals(BackupCounts(products = 2, customers = 1, invoices = 1, images = 1), counts())
        assertEquals(1, database.countRows("invoice_items"))
        assertEquals(1, database.countRows("customer_payments"))
        assertEquals(1, database.countRows("calculations"))
        assertEquals("চাল", query("SELECT name FROM products WHERE image_file = '${shop.photoName}'"))
        assertEquals("01711000000", query("SELECT phone FROM customers"))
        assertArrayEquals(shop.photoBytes, File(imagesDir, shop.photoName).readBytes())
        val restartedSettings = SettingsStore(context)
        assertEquals(ShopInfo("রহিম স্টোর", "মিরপুর ১০, ঢাকা", "01711000000"), restartedSettings.shopInfo())
        assertEquals(RestoreNotice.RESTORED, restartedSettings.takeRestoreNotice())
        // The unpacked copy is cleaned up.
        assertFalse(File(context.cacheDir, BackupRepository.RESTORE_DIRECTORY).exists())
    }

    @Test
    fun restore_replacesTheCurrentDataAndPhotos_andKeepsASafetyCopy() {
        val shop = fillShop()
        backUp()
        // After the backup: a new product with its own photo, and the old photo deleted.
        val laterPhoto = writePhoto(byteArrayOf(1, 2, 3))
        runBlocking { ProductRepository(database.productDao(), ImageStore(context)).add("তেল", 19_000, 17_000, imageFile = laterPhoto).value() }
        File(imagesDir, shop.photoName).delete()
        File(context.cacheDir, "invoices").apply { mkdirs() }.resolve("INV-0001.pdf").writeText("old pdf")

        val result = runBlocking { repository().applyRestore(prepareReady(backupFile())) }

        assertEquals(RestoreApplyResult.Restored, result)
        database = openDatabase()
        assertEquals(2, database.countRows("products"))
        assertNull(query("SELECT name FROM products WHERE name = 'তেল'"))
        assertEquals(listOf(shop.photoName), imagesDir.list()!!.toList())
        // The data from just before the restore is in the safety copy.
        assertTrue(File(safetyDir, AppDatabase.FILE_NAME).isFile)
        assertTrue(File(safetyDir, "${ImageStore.DIRECTORY}/$laterPhoto").isFile)
        // PDFs made from the old data are gone.
        assertFalse(File(context.cacheDir, "invoices").exists())
    }

    @Test
    fun restore_ofABackupFromAnotherPhone_replacesEverything() {
        fillShop()
        backUp()
        uninstall()
        // The new phone already has some data of its own.
        runBlocking { CustomerRepository(database).add("নতুন কাস্টমার").value() }
        runBlocking { CustomerRepository(database).add("আরেকজন").value() }

        runBlocking { repository().applyRestore(prepareReady(backupFile())) }

        database = openDatabase()
        assertEquals(1, database.countRows("customers"))
        assertEquals("করিম", query("SELECT name FROM customers"))
    }

    @Test
    fun cancellingTheConfirmation_leavesNothingBehind() {
        fillShop()
        backUp()
        val before = counts()

        val staged = prepareReady(backupFile())
        repository().discard(staged)

        assertFalse(staged.directory.exists())
        assertEquals(before, counts())
    }

    // ------------------------------------------------------------------ rejected files

    private fun assertRejected(file: File, expected: RestoreError) {
        val before = counts()
        val shopBefore = settings.shopInfo()

        val result = prepare(file)

        assertEquals(RestoreCheckResult.Rejected(expected), result)
        assertEquals(before, counts())
        assertEquals(shopBefore, settings.shopInfo())
        assertFalse(File(context.cacheDir, BackupRepository.RESTORE_DIRECTORY).exists())
        assertTrue(database.isOpen)
    }

    @Test
    fun aFileThatIsNotAZip_isRejected_andDataIsUntouched() {
        fillShop()
        val random = File(outside.root, "photo.jpg").apply { writeBytes(ByteArray(4_000) { (it * 31).toByte() }) }
        val text = File(outside.root, "notes.txt").apply { writeText("আমার হিসাব") }
        val empty = outside.newFile("empty.zip")

        assertRejected(random, RestoreError.NOT_A_BACKUP)
        assertRejected(text, RestoreError.NOT_A_BACKUP)
        assertRejected(empty, RestoreError.NOT_A_BACKUP)
    }

    @Test
    fun aCutOffBackup_isRejected() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val bytes = good.readBytes()
        val cut = File(outside.root, "cut.zip").apply { writeBytes(bytes.copyOf(bytes.size / 2)) }

        assertRejected(cut, RestoreError.NOT_A_BACKUP)
    }

    @Test
    fun aZipFromAnotherApp_isRejected() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val other = zipOf(mapOf("readme.txt" to "hello".toByteArray(), "data/app.db" to ByteArray(100)), "other.zip")
        val noManifest = zipOf(entriesOf(good).filterKeys { it != "manifest.json" }, "no-manifest.zip")
        val noDatabase = zipOf(entriesOf(good).filterKeys { it != "database/choto_dokan.db" }, "no-db.zip")
        val foreignFormat = withManifest(good) { it.replace("choto-dokan-backup", "other-shop-backup") }
        val brokenManifest = withManifest(good) { "{ not json" }

        assertRejected(other, RestoreError.NOT_A_BACKUP)
        assertRejected(noManifest, RestoreError.NOT_A_BACKUP)
        assertRejected(noDatabase, RestoreError.NOT_A_BACKUP)
        assertRejected(foreignFormat, RestoreError.NOT_A_BACKUP)
        assertRejected(brokenManifest, RestoreError.NOT_A_BACKUP)
    }

    @Test
    fun aZipWithAPathOutsideItsFolder_isRejected_andNothingIsWrittenThere() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val entries = entriesOf(good)
        entries["product_images/../../shared_prefs/evil.xml"] = "<map/>".toByteArray()
        val slip = zipOf(entries, "slip.zip")
        val absolute = zipOf(entriesOf(good) + ("/data/evil.jpg" to ByteArray(3)), "absolute.zip")

        assertRejected(slip, RestoreError.NOT_A_BACKUP)
        assertRejected(absolute, RestoreError.NOT_A_BACKUP)
        assertFalse(File(context.dataDir, "shared_prefs/evil.xml").exists())
    }

    @Test
    fun aBackupWithAGarbageDatabase_isRejected() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val entries = entriesOf(good)
        entries["database/choto_dokan.db"] = ByteArray(8_192) { (it % 251).toByte() }

        assertRejected(zipOf(entries), RestoreError.NOT_A_BACKUP)
    }

    @Test
    fun aBackupWhoseDatabaseIsNotOurs_isRejected() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val missingTable = withDatabase(good) { it.execSQL("DROP TABLE calculations") }
        val otherSchema = withDatabase(good) { it.execSQL("UPDATE room_master_table SET identity_hash = 'something-else'") }
        val wrongVersion = withDatabase(good) { it.version = 0 }

        assertRejected(missingTable, RestoreError.NOT_A_BACKUP)
        assertRejected(otherSchema, RestoreError.NOT_A_BACKUP)
        assertRejected(wrongVersion, RestoreError.NOT_A_BACKUP)
    }

    @Test
    fun aBackupFromANewerApp_isRejectedAsNewer() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val newerFormat = withManifest(good) { it.replace("\"formatVersion\": 1", "\"formatVersion\": 2") }
        val newerManifestDb = withManifest(good) { it.replace("\"dbVersion\": 1", "\"dbVersion\": 99") }
        val newerDatabase = withDatabase(good) { it.version = AppDatabase.VERSION + 1 }

        assertRejected(newerFormat, RestoreError.NEWER_VERSION)
        assertRejected(newerManifestDb, RestoreError.NEWER_VERSION)
        assertRejected(newerDatabase, RestoreError.NEWER_VERSION)
    }

    @Test
    fun aFileThatCannotBeOpened_isRejected() {
        fillShop()

        assertRejected(File(outside.root, "gone.zip"), RestoreError.CANNOT_OPEN)
    }

    @Test
    fun unknownExtraFilesInABackup_areSkipped() {
        fillShop()
        val good = backupFile()
        backUp(good)
        val extra = zipOf(entriesOf(good) + ("notes/readme.txt" to "hi".toByteArray()) + ("product_images/thumb.png" to ByteArray(3)))

        val staged = prepareReady(extra)

        assertEquals(1, staged.counts.images)
        repository().discard(staged)
    }

    // ------------------------------------------------------------------ the safety copy

    private fun prepareSafetyReady(): StagedRestore = when (val result = runBlocking { repository().prepareSafetyRestore() }) {
        is RestoreCheckResult.Ready -> result.staged
        is RestoreCheckResult.Rejected -> throw AssertionError("rejected: ${result.error}")
    }

    @Test
    fun safetyCopy_isNoneUntilARestore() = runBlocking {
        fillShop()
        assertNull(repository().safetyCopyAt())
        assertEquals(RestoreCheckResult.Rejected(RestoreError.CANNOT_OPEN), repository().prepareSafetyRestore())
    }

    @Test
    fun safetyCopy_bringsBackTheDataFromBeforeTheRestore_andCanBeUndoneAgain() {
        val shop = fillShop()
        backUp()
        // After the backup the owner adds a customer, a product with a photo, and changes the shop's name.
        runBlocking { CustomerRepository(database).add("পরে যোগ").value() }
        val laterPhoto = writePhoto(byteArrayOf(4, 5, 6))
        runBlocking { ProductRepository(database.productDao(), ImageStore(context)).add("তেল", 19_000, 17_000, imageFile = laterPhoto).value() }
        assertTrue(runBlocking { settings.setShopInfo(ShopInfo("নতুন নাম", "মিরপুর ১০, ঢাকা", "01711000000")) })
        val beforeRestore = counts()

        // The wrong file is restored: the later work is gone, and a safety copy is kept.
        assertEquals(RestoreApplyResult.Restored, runBlocking { repository().applyRestore(prepareReady(backupFile())) })
        assertEquals(RestoreNotice.RESTORED, settings.takeRestoreNotice())
        database = openDatabase()
        assertNull(query("SELECT name FROM customers WHERE name = 'পরে যোগ'"))
        assertEquals("রহিম স্টোর", settings.shopInfo().name)
        assertEquals(now, runBlocking { repository().safetyCopyAt() })

        // "আগের তথ্য ফিরিয়ে আনুন": checked first, with the copy's own counts and time.
        val staged = prepareSafetyReady()
        assertTrue(staged.fromSafetyCopy)
        assertEquals(now, staged.createdAt)
        assertEquals(beforeRestore, staged.counts)
        assertTrue(database.isOpen)

        assertEquals(RestoreApplyResult.Restored, runBlocking { repository().applyRestore(staged) })
        assertEquals(RestoreNotice.SAFETY_RESTORED, settings.takeRestoreNotice())
        database = openDatabase()
        assertEquals(beforeRestore, counts())
        assertEquals("পরে যোগ", query("SELECT name FROM customers WHERE name = 'পরে যোগ'"))
        assertTrue(File(imagesDir, laterPhoto).isFile)
        assertTrue(File(imagesDir, shop.photoName).isFile)
        assertEquals("নতুন নাম", settings.shopInfo().name)

        // Bringing it back was a restore too: the backup's data is now the safety copy.
        val again = prepareSafetyReady()
        assertEquals(2, again.counts.products)
        runBlocking { repository().discard(again) }
        assertFalse(File(context.cacheDir, BackupRepository.RESTORE_DIRECTORY).exists())
        assertTrue(File(safetyDir, AppDatabase.FILE_NAME).isFile)
    }

    @Test
    fun aDamagedSafetyCopy_isRejected_andDataIsUntouched() {
        fillShop()
        backUp()
        runBlocking { repository().applyRestore(prepareReady(backupFile())) }
        settings.takeRestoreNotice()
        database = openDatabase()
        File(safetyDir, AppDatabase.FILE_NAME).writeText("not a database")
        File(safetyDir, AppDatabase.FILE_NAME + "-wal").delete()
        val before = counts()

        val result = runBlocking { repository().prepareSafetyRestore() }

        assertEquals(RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP), result)
        assertTrue(database.isOpen)
        assertEquals(before, counts())
        assertFalse(File(context.cacheDir, BackupRepository.RESTORE_DIRECTORY).exists())
        assertNull(settings.takeRestoreNotice())
    }

    // ------------------------------------------------------------------ failures while applying

    @Test
    fun whenTheSafetyCopyCannotBeKept_nothingIsReplaced() {
        val shop = fillShop()
        backUp()
        runBlocking { CustomerRepository(database).add("পরে যোগ").value() }
        val before = counts()
        mover = FileMover { from, to -> if (to == safetyDir) false else from.renameTo(to) }

        val result = runBlocking { repository().applyRestore(prepareReady(backupFile())) }

        assertEquals(RestoreApplyResult.NotStarted(RestoreError.FAILED), result)
        assertTrue(database.isOpen)
        assertEquals(before, counts())
        assertEquals("পরে যোগ", query("SELECT name FROM customers WHERE name = 'পরে যোগ'"))
        assertTrue(File(imagesDir, shop.photoName).isFile)
        assertFalse(File(context.filesDir, "${ImageStore.DIRECTORY}.incoming").exists())
        assertFalse(File(context.getDatabasePath(AppDatabase.FILE_NAME).path + ".incoming").exists())
        assertNull(settings.takeRestoreNotice())
    }

    @Test
    fun whenTheSwapFailsHalfway_theOldDataIsPutBack() {
        val shop = fillShop()
        backUp()
        // After the backup: one more customer and one more photo, which must survive the failed restore.
        runBlocking { CustomerRepository(database).add("পরে যোগ").value() }
        val laterPhoto = writePhoto(byteArrayOf(9, 9, 9))
        // The database is swapped in, then putting the new photo folder in place fails.
        mover = FileMover { from, to ->
            if (to == imagesDir && from.name.endsWith(".incoming")) false else from.renameTo(to)
        }

        val result = runBlocking { repository().applyRestore(prepareReady(backupFile())) }

        assertEquals(RestoreApplyResult.RolledBack, result)
        database = openDatabase()
        assertEquals(2, database.countRows("customers"))
        assertEquals("পরে যোগ", query("SELECT name FROM customers WHERE name = 'পরে যোগ'"))
        assertEquals(setOf(shop.photoName, laterPhoto), imagesDir.list()!!.toSet())
        assertEquals(RestoreNotice.ROLLED_BACK, SettingsStore(context).takeRestoreNotice())
    }

    @Test
    fun photosLeftAsideByAnInterruptedRestore_areBroughtBack() {
        val shop = fillShop()
        backUp()
        // The app was killed after the photos were moved aside and before the new ones went in.
        val aside = File(context.filesDir, "${ImageStore.DIRECTORY}.old")
        assertTrue(imagesDir.renameTo(aside))

        val staged = prepareReady(backupFile())
        repository().discard(staged)

        assertTrue(File(imagesDir, shop.photoName).isFile)
        assertFalse(aside.exists())
    }

    @Test
    fun backupOfTheMostRecentWrite_isIncluded() {
        // Room keeps recent writes in the WAL file; the backup must include them.
        fillShop()
        runBlocking { CustomerRepository(database).add("শেষ মুহূর্তে").value() }

        backUp()
        uninstall()
        runBlocking { repository().applyRestore(prepareReady(backupFile())) }

        database = openDatabase()
        assertEquals("শেষ মুহূর্তে", query("SELECT name FROM customers WHERE name = 'শেষ মুহূর্তে'"))
    }
}
