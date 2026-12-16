package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Test

class CancelReasonTest {

    @Test
    fun reasonIsRequired() {
        assertEquals(CancelReason.Result.Invalid(CancelReasonError.EMPTY), CancelReason.validate(""))
        assertEquals(CancelReason.Result.Invalid(CancelReasonError.EMPTY), CancelReason.validate("   \n"))
    }

    @Test
    fun reasonIsTrimmed() {
        assertEquals(CancelReason.Result.Valid("ভুল দাম"), CancelReason.validate("  ভুল দাম \n"))
    }

    @Test
    fun reasonHasAMaximumLength() {
        assertEquals(CancelReason.Result.Valid("ক".repeat(200)), CancelReason.validate("ক".repeat(200)))
        assertEquals(CancelReason.Result.Invalid(CancelReasonError.TOO_LONG), CancelReason.validate("ক".repeat(201)))
    }
}
