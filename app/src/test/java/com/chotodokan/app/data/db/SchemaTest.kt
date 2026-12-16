package com.chotodokan.app.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.inMemoryDatabase
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Checks the schema JSON under `app/schemas/` against the database the code builds
 * (acceptance criterion of Milestone 2). Migrations and their tests rely on these files.
 * KSP rewrites the file on every build, so CI also checks that the committed copy has no
 * changes (`.github/workflows/android.yml`).
 */
@RunWith(AndroidJUnit4::class)
class SchemaTest {

    private val database = inMemoryDatabase()

    @After
    fun tearDown() = database.close()

    private fun committedSchema(version: Int): JSONObject {
        // Unit tests run with the module directory (app/) as working directory.
        val file = File("schemas/${AppDatabase::class.java.name}/$version.json")
        assertTrue("Missing committed schema ${file.absolutePath}", file.isFile)
        return JSONObject(file.readText()).getJSONObject("database")
    }

    @Test
    fun committedSchema_matchesCurrentVersion() {
        assertEquals(AppDatabase.VERSION, committedSchema(AppDatabase.VERSION).getInt("version"))
    }

    @Test
    fun committedSchema_hasTheSameIdentityHashAsTheCode() {
        val liveHash = database.openHelper.readableDatabase
            .query("SELECT identity_hash FROM room_master_table WHERE id = 42")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
        assertEquals(committedSchema(AppDatabase.VERSION).getString("identityHash"), liveHash)
    }

    @Test
    fun committedSchema_listsEveryTable() {
        val entities = committedSchema(AppDatabase.VERSION).getJSONArray("entities")
        val tables = (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet()
        assertEquals(
            setOf("products", "customers", "invoices", "invoice_items", "customer_payments", "calculations"),
            tables,
        )
    }

    @Test
    fun foreignKeys_areEnforced() {
        val enabled = database.openHelper.readableDatabase.query("PRAGMA foreign_keys").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        assertEquals(1, enabled)
    }

    @Test
    fun noMigrationsYet_forVersionOne() {
        assertEquals(1, AppDatabase.VERSION)
        assertEquals(0, ALL_MIGRATIONS.size)
    }
}
