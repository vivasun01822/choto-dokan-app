package com.chotodokan.app.domain.backup

/** What one entry name inside a backup zip is. */
sealed interface BackupEntry {
    data object Manifest : BackupEntry
    data object Database : BackupEntry

    /** A product photo; [fileName] is a bare file name, safe to use inside `product_images/`. */
    data class Image(val fileName: String) : BackupEntry

    /** A folder entry ("product_images/"); nothing to extract. */
    data object Folder : BackupEntry

    /** A safe name this version does not use; skipped. */
    data object Unknown : BackupEntry

    /**
     * A name that could write outside the restore folder ("../x", "/x", "C:\x") or is otherwise
     * malformed. The whole file is rejected (zip slip protection, §7.3 step 2).
     */
    data object Unsafe : BackupEntry
}

object BackupEntries {

    /** Photo names the app writes: a UUID-like name and ".jpg" (same rule as `ImageStore`). */
    private val IMAGE_NAME = Regex("^[A-Za-z0-9-]{1,64}\\.jpg$")

    fun classify(name: String): BackupEntry {
        if (name.isEmpty() || name.length > 255) return BackupEntry.Unsafe
        if (name.startsWith("/") || '\\' in name || ':' in name || name.any { it.code < 0x20 }) return BackupEntry.Unsafe
        val parts = name.trimEnd('/').split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return BackupEntry.Unsafe
        return when {
            name == BackupRules.MANIFEST_ENTRY -> BackupEntry.Manifest
            name == BackupRules.DATABASE_ENTRY -> BackupEntry.Database
            name.endsWith("/") -> BackupEntry.Folder
            name.startsWith(BackupRules.IMAGES_PREFIX) -> {
                val fileName = name.removePrefix(BackupRules.IMAGES_PREFIX)
                if (IMAGE_NAME.matches(fileName)) BackupEntry.Image(fileName) else BackupEntry.Unknown
            }
            else -> BackupEntry.Unknown
        }
    }

    /** True for a file in `product_images/` that a backup should include. */
    fun isImageFileName(fileName: String): Boolean = IMAGE_NAME.matches(fileName)
}
