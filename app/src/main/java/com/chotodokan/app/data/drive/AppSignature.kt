package com.chotodokan.app.data.drive

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest

/**
 * The SHA-1 fingerprint of the certificate that signed the installed app, as Google Cloud asks
 * for it ("AB:CD:…"). Shown on the auto backup screen so the Android OAuth client can be made
 * with exactly the key of the build on the phone (docs/09-google-drive-setup.md).
 */
object AppSignature {

    fun sha1(context: Context): String? = try {
        currentSignature(context)?.toByteArray()?.let(::fingerprint)
    } catch (e: Exception) {
        null
    }

    fun fingerprint(certificate: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(certificate).joinToString(":") { "%02X".format(it) }

    private fun currentSignature(context: Context): Signature? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                ?: return null
            if (info.hasMultipleSigners()) {
                info.apkContentsSigners?.firstOrNull()
            } else {
                info.signingCertificateHistory?.lastOrNull() // the newest key after a key rotation
            }
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
    }
}
