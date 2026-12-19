package com.chotodokan.app.domain.backup

import java.time.Instant
import java.time.ZoneId

/** The file name offered in the save screen: `choto-dokan-backup-YYYY-MM-DD-HHmm.zip` (§7.1), local time. */
object BackupFileName {
    fun suggested(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return "choto-dokan-backup-%04d-%02d-%02d-%02d%02d.zip".format(
            java.util.Locale.ROOT, t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute,
        )
    }
}
