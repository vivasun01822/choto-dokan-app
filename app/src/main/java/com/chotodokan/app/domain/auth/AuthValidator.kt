package com.chotodokan.app.domain.auth

import java.security.MessageDigest

/** Outcome of checking the login form. */
enum class AuthResult {
    SUCCESS,
    EMPTY_USERNAME,
    EMPTY_PASSWORD,
    EMPTY_BOTH,
    INVALID_CREDENTIALS,
}

/**
 * Checks the fixed single-user login (ADR-12). Plain Kotlin, no Android imports.
 *
 * - The username is trimmed and compared without case, because phone keyboards often
 *   capitalise the first letter or add a trailing space.
 * - The password is compared exactly, as a SHA-256 hash.
 *
 * This is a convenience lock for a shared phone, not strong security (risk R13).
 */
class AuthValidator(
    private val expectedUsername: String = AuthCredentials.USERNAME,
    private val expectedPasswordSha256Hex: String = AuthCredentials.PASSWORD_SHA256,
) {

    fun validate(username: String, password: String): AuthResult {
        val cleanUsername = username.trim()
        val usernameEmpty = cleanUsername.isEmpty()
        val passwordEmpty = password.isEmpty()
        return when {
            usernameEmpty && passwordEmpty -> AuthResult.EMPTY_BOTH
            usernameEmpty -> AuthResult.EMPTY_USERNAME
            passwordEmpty -> AuthResult.EMPTY_PASSWORD
            !cleanUsername.equals(expectedUsername, ignoreCase = true) -> AuthResult.INVALID_CREDENTIALS
            !passwordMatches(password) -> AuthResult.INVALID_CREDENTIALS
            else -> AuthResult.SUCCESS
        }
    }

    private fun passwordMatches(password: String): Boolean {
        val actual = sha256(password)
        val expected = hexToBytes(expectedPasswordSha256Hex) ?: return false
        // Constant-time comparison.
        return MessageDigest.isEqual(actual, expected)
    }

    companion object {
        fun sha256(text: String): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))

        fun sha256Hex(text: String): String =
            sha256(text).joinToString(separator = "") { "%02x".format(it) }

        private fun hexToBytes(hex: String): ByteArray? {
            if (hex.length % 2 != 0) return null
            return try {
                ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}
