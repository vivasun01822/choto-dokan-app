package com.chotodokan.app.data

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.repository.WriteResult
import org.junit.Assert.fail
import java.time.LocalDate
import java.time.ZoneOffset

/** A fresh in-memory database, the same schema as the app's file database. */
fun inMemoryDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

/**
 * In-memory database whose queries run on the calling thread, so ViewModel tests can run
 * repository calls without waiting for Room's background threads. Not for transaction tests.
 */
fun directInMemoryDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

/** Midnight UTC of the given date, in epoch milliseconds. */
fun utcMillis(year: Int, month: Int, day: Int): Long =
    LocalDate.of(year, month, day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Asserts that [block] fails with an SQLite error (for example a foreign key violation). */
suspend fun assertSqliteError(block: suspend () -> Unit) {
    try {
        block()
    } catch (expected: SQLiteException) {
        return
    }
    fail("Expected an SQLiteException")
}

/** Returns the value of a successful write, or fails the test. */
fun <T> WriteResult<T>.value(): T = when (this) {
    is WriteResult.Success -> value
    is WriteResult.Failure -> throw AssertionError("Expected success, got $error")
}

/** Number of rows in [table]. */
fun AppDatabase.countRows(table: String): Int =
    openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { cursor ->
        cursor.moveToFirst()
        cursor.getInt(0)
    }
