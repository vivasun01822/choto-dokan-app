package com.chotodokan.app.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Manifest checks, zip entry names and the suggested file name (M10, plain JVM). */
class BackupRulesTest {

    private val good = BackupManifest(
        appVersionCode = 1,
        dbVersion = 1,
        createdAt = 1_765_843_200_000,
        counts = BackupCounts(products = 120, customers = 35, invoices = 900, images = 110),
    )

    @Test
    fun goodManifest_isAccepted() {
        assertNull(BackupRules.check(good, currentDbVersion = 1))
    }

    @Test
    fun olderDatabaseVersion_isAccepted_forRoomToMigrate() {
        assertNull(BackupRules.check(good.copy(dbVersion = 1), currentDbVersion = 3))
        assertNull(BackupRules.check(good.copy(dbVersion = 2), currentDbVersion = 3))
    }

    @Test
    fun newerDatabaseOrFormat_isRejectedAsNewerVersion() {
        assertEquals(ManifestProblem.NEWER_VERSION, BackupRules.check(good.copy(dbVersion = 2), currentDbVersion = 1))
        assertEquals(ManifestProblem.NEWER_VERSION, BackupRules.check(good.copy(formatVersion = 2), currentDbVersion = 1))
    }

    @Test
    fun foreignOrNonsenseManifest_isNotABackup() {
        val notABackup = ManifestProblem.NOT_A_BACKUP
        assertEquals(notABackup, BackupRules.check(good.copy(format = "other-app-backup"), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(format = ""), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(formatVersion = 0), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(dbVersion = 0), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(createdAt = 0), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(appVersionCode = -1), 1))
        assertEquals(notABackup, BackupRules.check(good.copy(counts = good.counts.copy(images = -1)), 1))
        // A foreign format is "not a backup" even if its numbers look newer.
        assertEquals(notABackup, BackupRules.check(good.copy(format = "x", formatVersion = 9), 1))
    }

    @Test
    fun entryNames_areClassified() {
        assertEquals(BackupEntry.Manifest, BackupEntries.classify("manifest.json"))
        assertEquals(BackupEntry.Database, BackupEntries.classify("database/choto_dokan.db"))
        assertEquals(
            BackupEntry.Image("3f2a9c1e-77aa-4b6e-9d0c-2b8f1e2d4c5a.jpg"),
            BackupEntries.classify("product_images/3f2a9c1e-77aa-4b6e-9d0c-2b8f1e2d4c5a.jpg"),
        )
        assertEquals(BackupEntry.Folder, BackupEntries.classify("product_images/"))
        assertEquals(BackupEntry.Folder, BackupEntries.classify("database/"))
        // Safe but not used by this version: skipped.
        assertEquals(BackupEntry.Unknown, BackupEntries.classify("readme.txt"))
        assertEquals(BackupEntry.Unknown, BackupEntries.classify("product_images/photo.png"))
        assertEquals(BackupEntry.Unknown, BackupEntries.classify("product_images/sub/a.jpg"))
        assertEquals(BackupEntry.Unknown, BackupEntries.classify("database/other.db"))
    }

    @Test
    fun unsafeEntryNames_areRejected() {
        val unsafe = listOf(
            "../evil.jpg",
            "product_images/../../shared_prefs/x.xml",
            "product_images/../manifest.json",
            "/data/data/com.chotodokan.app/databases/choto_dokan.db",
            "product_images\\..\\x.jpg",
            "C:/x.jpg",
            "./manifest.json",
            "product_images//a.jpg",
            "",
            "a\u0000b",
            "x".repeat(300),
        )
        for (name in unsafe) assertEquals(name, BackupEntry.Unsafe, BackupEntries.classify(name))
    }

    @Test
    fun imageFileNames_matchWhatImageStoreWrites() {
        assertTrue(BackupEntries.isImageFileName("3f2a9c1e-77aa-4b6e-9d0c-2b8f1e2d4c5a.jpg"))
        assertFalse(BackupEntries.isImageFileName("3f2a.jpg.tmp"))
        assertFalse(BackupEntries.isImageFileName(".jpg"))
        assertFalse(BackupEntries.isImageFileName("a b.jpg"))
    }

    @Test
    fun suggestedFileName_usesLocalTime_withAsciiDigits() {
        val dhaka = ZoneId.of("Asia/Dhaka")
        val millis = ZonedDateTime.of(2026, 12, 17, 16, 5, 0, 0, dhaka).toInstant().toEpochMilli()
        assertEquals("choto-dokan-backup-2026-12-17-1605.zip", BackupFileName.suggested(millis, dhaka))
        // Just after midnight in Dhaka is still the day before in UTC.
        val late = ZonedDateTime.of(2027, 1, 1, 0, 2, 0, 0, dhaka).toInstant().toEpochMilli()
        assertEquals("choto-dokan-backup-2027-01-01-0002.zip", BackupFileName.suggested(late, dhaka))
        assertEquals("choto-dokan-backup-2026-12-31-1802.zip", BackupFileName.suggested(late, ZoneId.of("UTC")))
    }
}
