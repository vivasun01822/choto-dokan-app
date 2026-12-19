package com.chotodokan.app.data.drive

import com.chotodokan.app.domain.backup.AutoBackupKind
import com.chotodokan.app.domain.backup.DriveBackupFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Why a Drive call failed. */
enum class DriveErrorKind {
    /** No connection, a time-out, or the connection broke off. Worth trying again later. */
    NETWORK,

    /** Google refused the access token (expired or taken back). */
    UNAUTHORIZED,

    /** The owner's Google storage is full. */
    STORAGE_FULL,

    /** Anything else Drive said no to (rate limit, server error, a bad answer). */
    DRIVE_ERROR,
}

class DriveException(
    val kind: DriveErrorKind,
    message: String,
    cause: Throwable? = null,
    val httpCode: Int = 0,
) : IOException(message, cause)

/** The Drive calls the automatic backup needs, so tests can use a fake. */
interface DriveApi {
    /** The app's backup folder, made if it does not exist yet. [knownId] is the id saved last time. */
    fun backupFolder(knownId: String?): String

    /** Uploads [file] into [folderId]; returns the new file's id. */
    fun upload(file: File, name: String, folderId: String, kind: AutoBackupKind, createdAt: Long): String

    /** The app's backup files in [folderId] (not those in the bin). */
    fun listBackups(folderId: String): List<DriveBackupFile>

    /** Moves a file to Drive's bin (Drive empties it after 30 days). */
    fun moveToBin(fileId: String)
}

/**
 * Google Drive REST v3 over plain [HttpURLConnection] and the platform's org.json (ADR-19: no
 * Drive client library). The app asks only for the `drive.file` scope, so it sees and changes
 * only the files it made itself, never the rest of the owner's Drive.
 *
 * Files are tagged with `appProperties` (`chotoDokan=backup`, `kind`, `createdAt`), so the
 * clean-up after a monthly backup never depends on file names the owner might change.
 */
class DriveClient(
    private val accessToken: String,
    private val baseUrl: String = "https://www.googleapis.com",
    private val timeoutMillis: Int = 60_000,
) : DriveApi {

    override fun backupFolder(knownId: String?): String {
        if (knownId != null && folderUsable(knownId)) return knownId
        findFolder()?.let { return it }
        val body = JSONObject()
            .put("name", FOLDER_NAME)
            .put("mimeType", FOLDER_MIME)
            .put("appProperties", JSONObject().put(TAG_KEY, TAG_FOLDER))
        return request("POST", "$baseUrl/drive/v3/files?fields=id", body.toString()).getString("id")
    }

    private fun folderUsable(id: String): Boolean = try {
        val json = request("GET", "$baseUrl/drive/v3/files/${enc(id)}?fields=id,trashed")
        !json.optBoolean("trashed", false)
    } catch (e: DriveException) {
        if (e.httpCode == 404) false else throw e // deleted for good: find or make another
    }

    private fun findFolder(): String? {
        val q = "mimeType='$FOLDER_MIME' and appProperties has { key='$TAG_KEY' and value='$TAG_FOLDER' } and trashed=false"
        val json = request("GET", "$baseUrl/drive/v3/files?q=${enc(q)}&spaces=drive&fields=files(id)&pageSize=10")
        val files = json.optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    override fun upload(file: File, name: String, folderId: String, kind: AutoBackupKind, createdAt: Long): String {
        val metadata = JSONObject()
            .put("name", name)
            .put("mimeType", ZIP_MIME)
            .put("parents", JSONArray().put(folderId))
            .put(
                "appProperties",
                JSONObject().put(TAG_KEY, TAG_BACKUP).put(KIND_KEY, kind.driveValue).put(CREATED_KEY, createdAt.toString()),
            )
        // Resumable upload: one request for the metadata, one PUT for the bytes (any size).
        val start = open("POST", "$baseUrl/upload/drive/v3/files?uploadType=resumable&fields=id")
        val sessionUrl = try {
            start.setRequestProperty("X-Upload-Content-Type", ZIP_MIME)
            start.setRequestProperty("X-Upload-Content-Length", file.length().toString())
            send(start, metadata.toString())
            check(start)
            start.getHeaderField("Location") ?: throw DriveException(DriveErrorKind.DRIVE_ERROR, "no upload address")
        } finally {
            start.disconnect()
        }
        val put = open("PUT", sessionUrl)
        try {
            put.doOutput = true
            put.setRequestProperty("Content-Type", ZIP_MIME)
            put.setFixedLengthStreamingMode(file.length())
            file.inputStream().use { input -> put.outputStream.use { input.copyTo(it, 64 * 1024) } }
            return parse(check(put)).getString("id")
        } catch (e: JSONException) {
            throw DriveException(DriveErrorKind.DRIVE_ERROR, "bad upload answer", e)
        } finally {
            put.disconnect()
        }
    }

    override fun listBackups(folderId: String): List<DriveBackupFile> {
        val q = "'$folderId' in parents and appProperties has { key='$TAG_KEY' and value='$TAG_BACKUP' } and trashed=false"
        val result = mutableListOf<DriveBackupFile>()
        var pageToken: String? = null
        do {
            val url = "$baseUrl/drive/v3/files?q=${enc(q)}&spaces=drive&pageSize=1000" +
                "&fields=${enc("nextPageToken,files(id,name,appProperties)")}" +
                (pageToken?.let { "&pageToken=${enc(it)}" } ?: "")
            val json = request("GET", url)
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val props = f.optJSONObject("appProperties")
                result += DriveBackupFile(
                    id = f.getString("id"),
                    name = f.optString("name"),
                    kind = AutoBackupKind.fromDriveValue(props?.optString(KIND_KEY)),
                    createdAt = props?.optString(CREATED_KEY)?.toLongOrNull(),
                )
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (pageToken != null)
        return result
    }

    override fun moveToBin(fileId: String) {
        request("PATCH", "$baseUrl/drive/v3/files/${enc(fileId)}?fields=id", JSONObject().put("trashed", true).toString())
    }

    // ---------------------------------------------------------------- HTTP

    private fun request(method: String, url: String, jsonBody: String? = null): JSONObject {
        val connection = open(method, url)
        try {
            if (jsonBody != null) send(connection, jsonBody)
            return parse(check(connection))
        } catch (e: JSONException) {
            throw DriveException(DriveErrorKind.DRIVE_ERROR, "bad answer from Drive", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(method: String, url: String): HttpURLConnection {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw DriveException(DriveErrorKind.NETWORK, "cannot open connection", e)
        }
        // HttpURLConnection has no PATCH; Google accepts the override header.
        if (method == "PATCH") {
            connection.requestMethod = "POST"
            connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        } else {
            connection.requestMethod = method
        }
        connection.connectTimeout = timeoutMillis
        connection.readTimeout = timeoutMillis
        connection.useCaches = false
        connection.setRequestProperty("Authorization", "Bearer $accessToken")
        connection.setRequestProperty("Accept", "application/json")
        return connection
    }

    private fun send(connection: HttpURLConnection, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.setFixedLengthStreamingMode(bytes.size)
        try {
            connection.outputStream.use { it.write(bytes) }
        } catch (e: IOException) {
            throw DriveException(DriveErrorKind.NETWORK, "send failed", e)
        }
    }

    /** Returns the body of a 2xx answer; throws [DriveException] for anything else. */
    private fun check(connection: HttpURLConnection): String {
        val code = try {
            connection.responseCode
        } catch (e: IOException) {
            throw DriveException(DriveErrorKind.NETWORK, "no answer", e)
        }
        if (code in 200..299) {
            return try {
                connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (e: IOException) {
                throw DriveException(DriveErrorKind.NETWORK, "answer broke off", e)
            }
        }
        val error = try {
            connection.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        } catch (e: IOException) {
            ""
        }
        throw DriveException(kindFor(code, error), "Drive answered $code", httpCode = code)
    }

    private fun parse(body: String): JSONObject = if (body.isBlank()) JSONObject() else JSONObject(body)

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        const val FOLDER_NAME = "Choto Dokan backups"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private const val ZIP_MIME = "application/zip"
        private const val TAG_KEY = "chotoDokan"
        private const val TAG_FOLDER = "backupFolder"
        private const val TAG_BACKUP = "backup"
        private const val KIND_KEY = "kind"
        private const val CREATED_KEY = "createdAt"

        /** Maps Drive's HTTP answer to what the app tells the owner. */
        fun kindFor(code: Int, body: String): DriveErrorKind = when {
            code == 401 -> DriveErrorKind.UNAUTHORIZED
            code == 403 && body.contains("storageQuotaExceeded") -> DriveErrorKind.STORAGE_FULL
            code == 408 -> DriveErrorKind.NETWORK
            else -> DriveErrorKind.DRIVE_ERROR
        }
    }
}
