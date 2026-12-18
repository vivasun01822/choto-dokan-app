package com.chotodokan.app

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.NavHostFragment
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.backup.BackupManifestJson
import com.chotodokan.app.data.local.RestoreNotice
import com.chotodokan.app.data.repository.BackupRepository
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupManifest
import com.chotodokan.app.data.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * Milestone 10 on the JVM, on API 26 and 35, with the app's real file database and backup code:
 * ব্যাকআপ from the home screen, saving through the system save screen, checking a picked file,
 * the question with the backup's date and contents. The notice after the restart is in
 * [RestoreNoticeFlowTest].
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class BackupFlowTest {

    @get:Rule
    val outside = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private var restarts = 0

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        container.appRestarter = AppRestarter { restarts++ }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun backupThenRestore_throughTheScreens() {
        val photo = File(context.filesDir, "product_images").apply { mkdirs() }.resolve("1b4e28ba-2fa1-11d2-883f-0016d3cca427.jpg")
        photo.writeBytes(ByteArray(2_000) { it.toByte() })
        runBlocking {
            container.productRepository.add("চাল", 7_000, 6_000, "কেজি", photo.name).value()
            container.customerRepository.add("করিম", "01711000000").value()
        }
        val activity = launch().openBackup()
        assertEquals(context.getString(R.string.backup_never), activity.text(R.id.lastBackupText))
        assertEquals(context.getString(R.string.backup_button), activity.text(R.id.takeBackupButton))
        assertEquals(context.getString(R.string.restore_button), activity.text(R.id.restoreButton))
        // No restore yet, so there is no safety copy to bring back.
        assertEquals(View.GONE, activity.findViewById<View>(R.id.safetyRestoreButton).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.safetyExplainText).visibility)

        // ব্যাকআপ নিন: the system save screen opens with a dated name for a zip file.
        activity.click(R.id.takeBackupButton)
        val save = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, save.intent.action)
        assertEquals("application/zip", save.intent.type)
        val title = save.intent.getStringExtra(Intent.EXTRA_TITLE)!!
        assertTrue(title, Regex("choto-dokan-backup-\\d{4}-\\d{2}-\\d{2}-\\d{4}\\.zip").matches(title))
        val file = File(outside.root, title)
        shadowOf(activity).receiveResult(save.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        activity.waitUntil { activity.findViewById<View>(R.id.messageText).visibility == View.VISIBLE }

        assertEquals("ব্যাকআপ সফল হয়েছে। ফাইলে আছে পণ্য ১টি, কাস্টমার ১ জন, ইনভয়েস ০টি, ছবি ১টি।", activity.text(R.id.messageText))
        assertTrue(activity.text(R.id.lastBackupText).startsWith("শেষ ব্যাকআপ: "))
        assertTrue(file.length() > 0)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.progressRow).visibility)

        // A customer added after the backup.
        runBlocking { container.customerRepository.add("পরে যোগ").value() }

        // রিস্টোর করুন: pick the file, which is checked before anything is asked.
        activity.pickForRestore(file)
        val dialog = activity.waitForQuestion()
        val message = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertTrue(message, message.startsWith("বর্তমান সব তথ্য মুছে এই ব্যাকআপের তথ্য আসবে। নিশ্চিত?"))
        assertTrue(message, message.endsWith("পণ্য ১টি, কাস্টমার ১ জন, ইনভয়েস ০টি, ছবি ১টি"))
        assertEquals(context.getString(R.string.dialog_no), dialog.getButton(DialogInterface.BUTTON_NEGATIVE).text.toString())

        // না: nothing changes.
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals(2, rows("customers"))
        assertEquals(0, restarts)

        // হ্যাঁ: the data is replaced and the app restarts.
        activity.pickForRestore(file)
        val again = activity.waitForQuestion()
        assertEquals(context.getString(R.string.restore_confirm_yes), again.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())
        again.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        activity.waitUntil { restarts == 1 }

        // What the restarted app finds.
        val reopened = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.FILE_NAME).allowMainThreadQueries().build()
        try {
            assertEquals(1, reopened.countRows("customers"))
            assertEquals(1, reopened.countRows("products"))
        } finally {
            reopened.close()
        }
        assertArrayEquals(ByteArray(2_000) { it.toByte() }, photo.readBytes())
        assertEquals(RestoreNotice.RESTORED, container.settingsStore.takeRestoreNotice())
    }

    @Test
    fun aFileThatIsNotABackup_isRefused_andNothingIsAsked() {
        runBlocking { container.customerRepository.add("করিম").value() }
        val notes = File(outside.root, "notes.zip").apply { writeText("আমার হিসাব") }
        val activity = launch().openBackup()

        activity.pickForRestore(notes)
        activity.waitUntil { activity.findViewById<View>(R.id.messageText).visibility == View.VISIBLE }

        assertEquals(context.getString(R.string.restore_error_not_backup), activity.text(R.id.messageText))
        assertTrue(ShadowDialog.getShownDialogs().none { it.isShowing })
        assertEquals(1, rows("customers"))
        assertEquals(0, restarts)
    }

    @Test
    fun backingOutOfThePickers_changesNothing() {
        val activity = launch().openBackup()

        activity.click(R.id.takeBackupButton)
        val save = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(save.intent, Activity.RESULT_CANCELED, null)
        idle()
        activity.click(R.id.restoreButton)
        val open = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, open.intent.action)
        assertTrue(open.intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.contains("application/zip"))
        shadowOf(activity).receiveResult(open.intent, Activity.RESULT_CANCELED, null)
        idle()

        assertEquals(View.GONE, activity.findViewById<View>(R.id.messageText).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.progressRow).visibility)
        assertNull(container.settingsStore.lastBackupAt())
        assertTrue(activity.findViewById<View>(R.id.takeBackupButton).isEnabled)
    }

    @Test
    fun theSafetyCopy_canBeBroughtBack_throughTheScreen() {
        // The data from before an earlier restore, kept as the safety copy: one customer and a photo.
        runBlocking { container.customerRepository.add("করিম").value() }
        val safety = File(context.filesDir, BackupRepository.SAFETY_DIRECTORY).apply { mkdirs() }
        runBlocking(Dispatchers.IO) {
            container.database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        }
        context.getDatabasePath(AppDatabase.FILE_NAME).copyTo(File(safety, AppDatabase.FILE_NAME))
        val photoName = "1b4e28ba-2fa1-11d2-883f-0016d3cca427.jpg"
        File(safety, "product_images").apply { mkdirs() }.resolve(photoName).writeBytes(ByteArray(500) { 3 })
        val keptAt = 1_765_000_000_000L
        File(safety, "manifest.json").writeText(
            BackupManifestJson.write(
                BackupManifest(appVersionCode = 1, dbVersion = AppDatabase.VERSION, createdAt = keptAt, counts = BackupCounts(0, 0, 0, 0)),
            ),
        )
        // What the restore brought in afterwards.
        runBlocking { container.customerRepository.add("ভুল ফাইলের").value() }

        val activity = launch().openBackup()
        activity.waitUntil { activity.findViewById<View>(R.id.safetyRestoreButton).visibility == View.VISIBLE }
        assertEquals(context.getString(R.string.safety_button), activity.text(R.id.safetyRestoreButton))
        assertTrue(activity.text(R.id.safetyExplainText).startsWith("শেষ রিস্টোরের আগে ফোনে যে তথ্য ছিল"))

        activity.click(R.id.safetyRestoreButton)
        val dialog = activity.waitForQuestion()
        val message = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertTrue(message, message.startsWith("এখনকার সব তথ্য মুছে শেষ রিস্টোরের আগের তথ্য আসবে।"))
        assertTrue(message, message.endsWith("পণ্য ০টি, কাস্টমার ১ জন, ইনভয়েস ০টি, ছবি ১টি"))
        assertEquals(context.getString(R.string.safety_confirm_yes), dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        activity.waitUntil { restarts == 1 }

        val reopened = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.FILE_NAME).allowMainThreadQueries().build()
        try {
            assertEquals(1, reopened.countRows("customers"))
        } finally {
            reopened.close()
        }
        assertTrue(File(context.filesDir, "product_images/$photoName").isFile)
        assertEquals(RestoreNotice.SAFETY_RESTORED, container.settingsStore.takeRestoreNotice())
    }

    // ------------------------------------------------------------------ helpers

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        assertEquals(R.id.homeFragment, activity.destination())
        return activity
    }

    private fun MainActivity.openBackup(): MainActivity {
        assertEquals(context.getString(R.string.home_backup_button), text(R.id.backupButton))
        click(R.id.backupButton)
        assertEquals(R.id.backupFragment, destination())
        return this
    }

    private fun MainActivity.pickForRestore(file: File) {
        click(R.id.restoreButton)
        val open = shadowOf(this).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, open.intent.action)
        shadowOf(this).receiveResult(open.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
    }

    private fun MainActivity.waitForQuestion(): AlertDialog {
        waitUntil { (ShadowDialog.getLatestDialog() as? AlertDialog)?.isShowing == true }
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun MainActivity.destination(): Int? =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController.currentDestination?.id

    private fun MainActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Rows in the app's own database, read off the main thread as the app does. */
    private fun rows(table: String): Int = runBlocking(Dispatchers.IO) { container.database.countRows(table) }

    /** Backup work runs on background threads; keep the main looper moving until done. */
    private fun MainActivity.waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 10 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
