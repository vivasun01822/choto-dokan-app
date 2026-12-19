package com.chotodokan.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Restarts the app after a restore has replaced its data (docs/07-backup-restore.md §7.3 step 6). */
fun interface AppRestarter {
    fun restart()
}

/**
 * Opens [MainActivity] in a fresh task, then ends this process, so the next start opens the new
 * database (Room migrates it if the backup was older) and every screen reads the restored data.
 */
class ProcessAppRestarter(private val context: Context) : AppRestarter {
    override fun restart() {
        val intent = Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java))
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
