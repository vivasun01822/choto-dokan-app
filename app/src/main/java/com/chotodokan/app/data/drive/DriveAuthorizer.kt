package com.chotodokan.app.data.drive

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The result of asking Google for a Drive access token. */
sealed interface DriveToken {
    data class Ready(val accessToken: String) : DriveToken

    /** The owner must allow Drive access again on the phone (the permission was taken back). */
    data object NeedsOwner : DriveToken

    /** The app's Google sign-in is not set up (no OAuth client for this app and key yet). */
    data object NotSetUp : DriveToken

    /** The phone has no (working) Google Play services. */
    data object NoPlayServices : DriveToken

    /** No connection, or Google did not answer. Worth trying again. */
    data object Unreachable : DriveToken

    /** Google refused for another reason; [code] is Google's status code, shown to the owner. */
    data class Failed(val code: Int) : DriveToken
}

/** Gets a Drive access token without showing anything (the background run). */
fun interface DriveAuthorizer {
    /** Blocking; never call on the main thread. */
    fun tokenSilently(accountName: String): DriveToken
}

/**
 * Google's Authorization API (Play services, ADR-19) for the `drive.file` scope. The owner
 * allows access once on the auto backup screen ([request] with the picked account); after that
 * the nightly run gets a fresh token silently with the same request.
 */
class GoogleDriveAuthorizer(context: Context) : DriveAuthorizer {

    private val appContext = context.applicationContext

    override fun tokenSilently(accountName: String): DriveToken {
        if (!hasPlayServices(appContext)) return DriveToken.NoPlayServices
        return try {
            val result = Tasks.await(
                Identity.getAuthorizationClient(appContext).authorize(request(accountName)),
                TIMEOUT_SECONDS, TimeUnit.SECONDS,
            )
            fromResult(result)
        } catch (e: ExecutionException) {
            fromError(e.cause ?: e)
        } catch (e: TimeoutException) {
            DriveToken.Unreachable
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            DriveToken.Unreachable
        }
    }

    companion object {
        private const val TAG = "ChotoDokanDrive"
        private const val TIMEOUT_SECONDS = 60L
        private const val GOOGLE_ACCOUNT_TYPE = "com.google"

        /** Play services must be updated (CommonStatusCodes 2) or is turned off (3). */
        private const val SERVICE_VERSION_UPDATE_REQUIRED = 2
        private const val SERVICE_DISABLED = 3

        fun request(accountName: String): AuthorizationRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DriveClient.DRIVE_FILE_SCOPE)))
            .setAccount(Account(accountName, GOOGLE_ACCOUNT_TYPE))
            .build()

        fun hasPlayServices(context: Context): Boolean =
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

        /** A token when Google gave one without asking; [DriveToken.NeedsOwner] when it must ask. */
        fun fromResult(result: AuthorizationResult): DriveToken {
            val token = result.accessToken
            return if (result.hasResolution() || token.isNullOrEmpty()) DriveToken.NeedsOwner else DriveToken.Ready(token)
        }

        fun fromError(error: Throwable): DriveToken {
            Log.w(TAG, "Drive authorization failed", error)
            val code = (error as? ApiException)?.statusCode ?: return DriveToken.Unreachable
            return when (code) {
                // 10: no OAuth client matches this package and signing key in Google Cloud.
                CommonStatusCodes.DEVELOPER_ERROR -> DriveToken.NotSetUp
                // 16: the owner closed Google's screen or pressed Cancel.
                CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.RESOLUTION_REQUIRED, CommonStatusCodes.CANCELED,
                -> DriveToken.NeedsOwner
                CommonStatusCodes.API_NOT_CONNECTED, SERVICE_VERSION_UPDATE_REQUIRED, SERVICE_DISABLED,
                -> DriveToken.NoPlayServices
                CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.INTERRUPTED -> DriveToken.Unreachable
                // Anything else is not an internet problem; keep Google's code so it can be looked up.
                else -> DriveToken.Failed(code)
            }
        }
    }
}
