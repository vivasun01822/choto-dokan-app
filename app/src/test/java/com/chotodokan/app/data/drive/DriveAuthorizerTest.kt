package com.chotodokan.app.data.drive

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * How Google's answers to "allow Drive" are told apart (ADR-19). On the owner's phone a failed
 * setup first showed as "not allowed" (2026-12-20); each kind now gets its own message.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DriveAuthorizerTest {

    private fun answer(code: Int) = GoogleDriveAuthorizer.fromError(ApiException(Status(code)))

    @Test
    fun googleCodes_mapToWhatTheOwnerCanDo() {
        assertEquals(DriveToken.NotSetUp, answer(10)) // no OAuth client for this package and SHA-1
        assertEquals(DriveToken.NeedsOwner, answer(16)) // Cancel or the screen closed
        assertEquals(DriveToken.NeedsOwner, answer(4))
        assertEquals(DriveToken.NoPlayServices, answer(17))
        assertEquals(DriveToken.NoPlayServices, answer(2))
        assertEquals(DriveToken.Unreachable, answer(7))
        assertEquals(DriveToken.Unreachable, answer(15))
        // Anything else keeps its code, and is never called an internet problem.
        assertEquals(DriveToken.Failed(8), answer(8))
        assertEquals(DriveToken.Failed(5), answer(5))
        assertEquals(DriveToken.Unreachable, GoogleDriveAuthorizer.fromError(RuntimeException("no answer")))
    }

    @Test
    fun fingerprint_isUpperCaseHexWithColons() {
        val text = AppSignature.fingerprint(byteArrayOf(1, 2, 3))
        assertEquals(20, text.split(":").size)
        assertTrue(text.matches(Regex("([0-9A-F]{2}:){19}[0-9A-F]{2}")))
        assertEquals("70:37:80:71:98:C2:2A:7D:2B:08:07:37:1D:76:37:79:A8:4F:DF:CF", text)
    }
}
