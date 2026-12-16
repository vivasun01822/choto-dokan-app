package com.chotodokan.app.data.repository

import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import com.chotodokan.app.domain.NameRules
import com.chotodokan.app.domain.invoice.InvoiceError
import kotlinx.coroutines.CancellationException

/** Outcome of a repository write (docs/02-architecture.md §2.6). ViewModels map failures to Bengali messages. */
sealed interface WriteResult<out T> {
    data class Success<T>(val value: T) : WriteResult<T>
    data class Failure(val error: WriteError) : WriteResult<Nothing>
}

sealed interface WriteError {
    /** The phone has no free storage ("ফোনে জায়গা নেই"). */
    data object StorageFull : WriteError

    /** The record to change does not exist. */
    data object NotFound : WriteError

    /** The input breaks a data rule; nothing was written. */
    data class Invalid(val reason: InvalidReason) : WriteError

    /** The invoice failed [com.chotodokan.app.domain.invoice.InvoiceCalculator]; nothing was written. */
    data class InvalidInvoice(val error: InvoiceError) : WriteError

    /** Any other database failure; nothing was written. */
    data class Database(val cause: SQLiteException) : WriteError
}

/** Data rules checked by repositories before writing (docs/03-database-schema.md §3.2-3.3). */
enum class InvalidReason {
    NAME_EMPTY,
    NAME_TOO_LONG,
    UNIT_EMPTY,
    NEGATIVE_PRICE,
    PHONE_INVALID,
    PAYMENT_NOT_POSITIVE,
    PAYMENT_EXCEEDS_DUE,
    /** A payment towards one invoice is more than is left unpaid on that invoice (M4). */
    PAYMENT_EXCEEDS_INVOICE_DUE,
    PAYMENT_INVOICE_OF_OTHER_CUSTOMER,
    PAYMENT_INVOICE_CANCELLED,
    LINE_NAME_EMPTY,
    INVOICE_ALREADY_CANCELLED,
}

/** Shortcut for a failed write. */
internal fun invalid(reason: InvalidReason): WriteResult<Nothing> = WriteResult.Failure(WriteError.Invalid(reason))

/**
 * Runs a database write and turns SQLite failures into [WriteResult.Failure].
 * Coroutine cancellation is passed on, never swallowed. Inline, so the block may call
 * suspend functions and `return` a failure early.
 */
internal inline fun <T> safeWrite(block: () -> WriteResult<T>): WriteResult<T> =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (full: SQLiteFullException) {
        WriteResult.Failure(WriteError.StorageFull)
    } catch (error: SQLiteException) {
        WriteResult.Failure(WriteError.Database(error))
    }

/** Escapes `\`, `%` and `_` for a `LIKE ... ESCAPE '\'` pattern. */
internal fun escapeLike(text: String): String = buildString(text.length) {
    for (ch in text) {
        if (ch == '\\' || ch == '%' || ch == '_') append('\\')
        append(ch)
    }
}

/** Trims, and turns blank text into null. */
internal fun String?.trimToNull(): String? = this?.trim()?.ifEmpty { null }

/** Max length of product and customer names (docs/03-database-schema.md §3.2). */
internal const val MAX_NAME_LENGTH = NameRules.MAX_LENGTH
