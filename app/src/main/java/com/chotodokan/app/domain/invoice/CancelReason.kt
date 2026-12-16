package com.chotodokan.app.domain.invoice

/** Why the reason typed on the ইনভয়েস বাতিল screen was rejected. */
enum class CancelReasonError { EMPTY, TOO_LONG }

/**
 * The reason for cancelling an invoice (Milestone 5). It is required, so the invoice always
 * explains why it no longer counts, and kept short enough to show on one screen.
 */
object CancelReason {

    const val MAX_LENGTH = 200

    /** The reason to save (trimmed), or the error to show. */
    fun validate(text: String): Result {
        val trimmed = text.trim()
        return when {
            trimmed.isEmpty() -> Result.Invalid(CancelReasonError.EMPTY)
            trimmed.length > MAX_LENGTH -> Result.Invalid(CancelReasonError.TOO_LONG)
            else -> Result.Valid(trimmed)
        }
    }

    sealed interface Result {
        data class Valid(val reason: String) : Result
        data class Invalid(val error: CancelReasonError) : Result
    }
}
