package com.chotodokan.app.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupManifest
import com.chotodokan.app.domain.backup.BackupShop
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Robolectric gives the real org.json, which the plain JVM android.jar only stubs. */
@RunWith(AndroidJUnit4::class)
class BackupManifestJsonTest {

    private val manifest = BackupManifest(
        appVersionCode = 10,
        dbVersion = 1,
        createdAt = 1_765_000_000_000L,
        counts = BackupCounts(products = 120, customers = 45, invoices = 860, images = 98),
        shop = BackupShop(name = "রহিম স্টোর", address = "মিরপুর ১০, ঢাকা", phone = "01711000000"),
    )

    @Test
    fun writeThenRead_givesTheSameManifest() {
        assertEquals(manifest, BackupManifestJson.read(BackupManifestJson.write(manifest)))
    }

    @Test
    fun manifestWithoutShop_readsWithoutShop() {
        val plain = manifest.copy(shop = null)
        assertEquals(plain, BackupManifestJson.read(BackupManifestJson.write(plain)))
    }

    @Test
    fun theDocumentedExample_isRead() {
        // The example in docs/07-backup-restore.md §7.1.
        val text = """
            {
              "format": "choto-dokan-backup",
              "formatVersion": 1,
              "appVersionCode": 7,
              "dbVersion": 3,
              "createdAt": 1735900000000,
              "counts": { "products": 120, "customers": 45, "invoices": 860, "images": 98 }
            }
        """.trimIndent()

        val read = BackupManifestJson.read(text)!!

        assertEquals("choto-dokan-backup", read.format)
        assertEquals(3, read.dbVersion)
        assertEquals(1_735_900_000_000L, read.createdAt)
        assertEquals(BackupCounts(120, 45, 860, 98), read.counts)
        assertNull(read.shop)
    }

    @Test
    fun blankShopFields_becomeNull() {
        val text = BackupManifestJson.write(manifest).replace("রহিম স্টোর", "  ")

        assertEquals(BackupShop(null, "মিরপুর ১০, ঢাকা", "01711000000"), BackupManifestJson.read(text)!!.shop)
    }

    @Test
    fun notAManifest_readsAsNull() {
        assertNull(BackupManifestJson.read(""))
        assertNull(BackupManifestJson.read("not json"))
        assertNull(BackupManifestJson.read("[1, 2, 3]"))
        assertNull(BackupManifestJson.read("""{"format": "choto-dokan-backup"}"""))
        assertNull(BackupManifestJson.read(BackupManifestJson.write(manifest).replace("\"counts\"", "\"totals\"")))
        assertNull(BackupManifestJson.read(BackupManifestJson.write(manifest).replace("\"dbVersion\": 1", "\"dbVersion\": \"one\"")))
    }

    @Test
    fun pdfSettings_writeThenRead_withAndWithoutTheirOwnClosingLine() {
        val own = manifest.copy(pdf = PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = false, closingNote = "আবার আসবেন"))
        assertEquals(own, BackupManifestJson.read(BackupManifestJson.write(own)))
        val none = manifest.copy(pdf = PdfSettings(closingNote = ""))
        assertEquals(none, BackupManifestJson.read(BackupManifestJson.write(none)))
        val default = manifest.copy(pdf = PdfSettings())
        assertEquals(default, BackupManifestJson.read(BackupManifestJson.write(default)))
    }

    @Test
    fun pdfSettings_missingInAnOlderBackup_orUnknownValues_fallBackSafely() {
        assertNull(BackupManifestJson.read(BackupManifestJson.write(manifest))!!.pdf)
        val text = BackupManifestJson.write(manifest.copy(pdf = PdfSettings(PdfPaperSize.A5)))
            .replace("\"A5\"", "\"LETTER\"")
        assertEquals(PdfSettings(), BackupManifestJson.read(text)!!.pdf)
    }
}
