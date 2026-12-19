package com.chotodokan.app.domain.backup

import com.chotodokan.app.domain.pdf.PdfSettings

/** How many of each thing a backup holds (manifest.json "counts", docs/07-backup-restore.md §7.1). */
data class BackupCounts(
    val products: Int,
    val customers: Int,
    val invoices: Int,
    val images: Int,
)

/**
 * The shop's own details (name, address, phone), carried in the backup since Milestone 10 so a
 * restore on a new phone brings them back too (A16). Blank values are null.
 */
data class BackupShop(
    val name: String? = null,
    val address: String? = null,
    val phone: String? = null,
)

/** The contents of `manifest.json` (docs/07-backup-restore.md §7.1). */
data class BackupManifest(
    val format: String = BackupRules.FORMAT,
    val formatVersion: Int = BackupRules.FORMAT_VERSION,
    val appVersionCode: Long,
    val dbVersion: Int,
    /** Epoch milliseconds. */
    val createdAt: Long,
    val counts: BackupCounts,
    /** Null when the backup carries no shop details. */
    val shop: BackupShop? = null,
    /** The invoice PDF choices (M11); null in older backups, which leave the phone's own as they are. */
    val pdf: PdfSettings? = null,
)

/** Why a backup file cannot be restored, judged from its manifest. */
enum class ManifestProblem {
    /** Not a Choto Dokan backup, or the manifest's values make no sense. */
    NOT_A_BACKUP,

    /** Made by a newer version of the app (a newer file format or database). */
    NEWER_VERSION,
}

/** Rules for the backup file that need no Android classes (plain-JVM tested). */
object BackupRules {
    const val FORMAT = "choto-dokan-backup"
    const val FORMAT_VERSION = 1

    const val MANIFEST_ENTRY = "manifest.json"
    const val DATABASE_ENTRY = "database/choto_dokan.db"
    const val IMAGES_PREFIX = "product_images/"

    /**
     * Null when the manifest can be restored by an app whose database is [currentDbVersion]:
     * the format matches, it is not newer than this app, and its values are sane. A backup from
     * an older database version is accepted; Room migrates it when the app opens it (§7.3 step 6).
     */
    fun check(manifest: BackupManifest, currentDbVersion: Int): ManifestProblem? {
        if (manifest.format != FORMAT) return ManifestProblem.NOT_A_BACKUP
        if (manifest.formatVersion < 1 || manifest.dbVersion < 1) return ManifestProblem.NOT_A_BACKUP
        if (manifest.createdAt <= 0 || manifest.appVersionCode < 0) return ManifestProblem.NOT_A_BACKUP
        val c = manifest.counts
        if (c.products < 0 || c.customers < 0 || c.invoices < 0 || c.images < 0) return ManifestProblem.NOT_A_BACKUP
        if (manifest.formatVersion > FORMAT_VERSION) return ManifestProblem.NEWER_VERSION
        if (manifest.dbVersion > currentDbVersion) return ManifestProblem.NEWER_VERSION
        return null
    }
}
