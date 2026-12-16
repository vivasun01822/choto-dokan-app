package com.chotodokan.app.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthValidatorTest {

    private val validator = AuthValidator(
        expectedUsername = "dokan",
        expectedPasswordSha256Hex = AuthValidator.sha256Hex("secret12"),
    )

    @Test
    fun correctCredentials_succeed() {
        assertEquals(AuthResult.SUCCESS, validator.validate("dokan", "secret12"))
    }

    @Test
    fun wrongPassword_isInvalid() {
        assertEquals(AuthResult.INVALID_CREDENTIALS, validator.validate("dokan", "secret13"))
    }

    @Test
    fun wrongUsername_isInvalid() {
        assertEquals(AuthResult.INVALID_CREDENTIALS, validator.validate("dokan2", "secret12"))
    }

    @Test
    fun bothEmpty_reportsBoth() {
        assertEquals(AuthResult.EMPTY_BOTH, validator.validate("", ""))
    }

    @Test
    fun emptyUsername_isReported() {
        assertEquals(AuthResult.EMPTY_USERNAME, validator.validate("", "secret12"))
    }

    @Test
    fun blankUsername_countsAsEmpty() {
        assertEquals(AuthResult.EMPTY_USERNAME, validator.validate("   ", "secret12"))
    }

    @Test
    fun emptyPassword_isReported() {
        assertEquals(AuthResult.EMPTY_PASSWORD, validator.validate("dokan", ""))
    }

    @Test
    fun username_ignoresSurroundingSpacesAndCase() {
        // Phone keyboards often capitalise the first letter or add a trailing space.
        assertEquals(AuthResult.SUCCESS, validator.validate("  Dokan ", "secret12"))
        assertEquals(AuthResult.SUCCESS, validator.validate("DOKAN", "secret12"))
    }

    @Test
    fun password_isCaseSensitive() {
        assertEquals(AuthResult.INVALID_CREDENTIALS, validator.validate("dokan", "SECRET12"))
    }

    @Test
    fun password_isNotTrimmed() {
        assertEquals(AuthResult.INVALID_CREDENTIALS, validator.validate("dokan", " secret12"))
    }

    @Test
    fun bengaliPassword_isSupported() {
        val bengali = AuthValidator("dokan", AuthValidator.sha256Hex("দোকান১২৩"))
        assertEquals(AuthResult.SUCCESS, bengali.validate("dokan", "দোকান১২৩"))
        assertEquals(AuthResult.INVALID_CREDENTIALS, bengali.validate("dokan", "দোকান123"))
    }

    @Test
    fun malformedStoredHash_neverMatches() {
        val broken = AuthValidator("dokan", "not-a-hash")
        assertEquals(AuthResult.INVALID_CREDENTIALS, broken.validate("dokan", "not-a-hash"))
        val oddLength = AuthValidator("dokan", "abc")
        assertEquals(AuthResult.INVALID_CREDENTIALS, oddLength.validate("dokan", "abc"))
    }

    @Test
    fun sha256Hex_matchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            AuthValidator.sha256Hex("abc"),
        )
    }

    @Test
    fun shippedCredentials_areWellFormed() {
        assertEquals(64, AuthCredentials.PASSWORD_SHA256.length)
        assertEquals(AuthCredentials.USERNAME.trim(), AuthCredentials.USERNAME)
    }
}
