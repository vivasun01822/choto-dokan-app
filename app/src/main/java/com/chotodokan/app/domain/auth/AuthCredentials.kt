package com.chotodokan.app.domain.auth

/**
 * The fixed login for version 1 (ADR-12, ambiguity A1).
 * To change the password, replace PASSWORD_SHA256 with the SHA-256 hex of the new password
 * (for example `printf '%s' 'new-password' | sha256sum`), update the password used in
 * MainActivityFlowTest, and rebuild the app.
 */
object AuthCredentials {
    const val USERNAME = "dokan"
    const val PASSWORD_SHA256 = "8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92"
}
