package com.chotodokan.app.data.drive

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.domain.backup.AutoBackupKind
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.URI
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * The Drive REST calls (ADR-19) against a small local HTTP server that answers like Drive v3.
 * Robolectric gives the test Android's own org.json. (The JDK's own HTTP server is not on the
 * Android unit-test class path, so the server below is a few lines over a [ServerSocket].)
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DriveClientTest {

    @get:Rule
    val temp = TemporaryFolder()

    private data class Call(val method: String, val path: String, val query: String, val headers: Map<String, String>, val body: ByteArray)

    private lateinit var server: ServerSocket
    private val calls = mutableListOf<Call>()
    private var answer: (Call) -> Triple<Int, String, Map<String, String>> = { Triple(404, "{}", emptyMap()) }
    private val base get() = "http://127.0.0.1:${server.localPort}"

    @Before
    fun start() {
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val socket = server
        thread(isDaemon = true) {
            while (true) {
                val connection = try {
                    socket.accept()
                } catch (e: SocketException) {
                    break // closed by stop()
                }
                connection.use { c ->
                    val input = BufferedInputStream(c.getInputStream())
                    val call = readCall(input) ?: return@use
                    synchronized(calls) { calls += call }
                    val (code, body, headers) = answer(call)
                    val bytes = body.toByteArray()
                    val head = buildString {
                        append("HTTP/1.1 $code X\r\n")
                        headers.forEach { (k, v) -> append("$k: $v\r\n") }
                        append("Content-Type: application/json\r\n")
                        append("Content-Length: ${bytes.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    c.getOutputStream().apply {
                        write(head.toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
        }
    }

    @After
    fun stop() = server.close()

    private fun readLine(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun readCall(input: InputStream): Call? {
        val requestLine = readLine(input).takeIf { it.isNotBlank() } ?: return null
        val (method, target) = requestLine.split(" ")
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input)
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val length = headers["content-length"]?.toInt() ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n == -1) break
            read += n
        }
        val uri = URI(target)
        return Call(method, uri.rawPath, URLDecoder.decode(uri.rawQuery.orEmpty(), "UTF-8"), headers, body)
    }

    private fun client() = DriveClient("token-1", base, timeoutMillis = 5_000)

    @Test
    fun backupFolder_isFoundOrMade_andAKnownOneIsReused() {
        answer = { call ->
            when {
                call.method == "GET" && call.path == "/drive/v3/files/known" -> Triple(200, """{"id":"known","trashed":false}""", emptyMap())
                call.method == "GET" && call.path == "/drive/v3/files/gone" -> Triple(404, """{"error":{}}""", emptyMap())
                call.method == "GET" && call.path == "/drive/v3/files" -> Triple(200, """{"files":[]}""", emptyMap())
                call.method == "POST" && call.path == "/drive/v3/files" -> Triple(200, """{"id":"new-folder"}""", emptyMap())
                else -> Triple(500, "{}", emptyMap())
            }
        }
        assertEquals("known", client().backupFolder("known"))
        assertEquals("Bearer token-1", calls.last().headers["authorization"])

        calls.clear()
        assertEquals("new-folder", client().backupFolder("gone"))
        assertEquals(listOf("GET", "GET", "POST"), calls.map { it.method })
        assertTrue(calls[1].query.contains("appProperties has { key='chotoDokan' and value='backupFolder' }"))
        val made = JSONObject(String(calls[2].body))
        assertEquals("Choto Dokan backups", made.getString("name"))
        assertEquals("application/vnd.google-apps.folder", made.getString("mimeType"))
        assertEquals("backupFolder", made.getJSONObject("appProperties").getString("chotoDokan"))
    }

    @Test
    fun upload_sendsTaggedMetadata_thenTheBytes() {
        val file = temp.newFile("b.zip").apply { writeBytes(ByteArray(300_000) { (it % 251).toByte() }) }
        answer = { call ->
            when {
                call.method == "POST" && call.path == "/upload/drive/v3/files" ->
                    Triple(200, "", mapOf("Location" to "$base/upload/session/abc"))
                call.method == "PUT" && call.path == "/upload/session/abc" -> Triple(200, """{"id":"file-9"}""", emptyMap())
                else -> Triple(500, "{}", emptyMap())
            }
        }
        val id = client().upload(file, "choto-dokan-daily-2026-12-20-0000.zip", "folder-1", AutoBackupKind.DAILY, 1_766_253_600_000)
        assertEquals("file-9", id)
        val start = calls[0]
        assertTrue(start.query.contains("uploadType=resumable"))
        assertEquals("300000", start.headers["x-upload-content-length"])
        val metadata = JSONObject(String(start.body))
        assertEquals("choto-dokan-daily-2026-12-20-0000.zip", metadata.getString("name"))
        assertEquals("folder-1", metadata.getJSONArray("parents").getString(0))
        val props = metadata.getJSONObject("appProperties")
        assertEquals("backup", props.getString("chotoDokan"))
        assertEquals("daily", props.getString("kind"))
        assertEquals("1766253600000", props.getString("createdAt"))
        assertTrue(file.readBytes().contentEquals(calls[1].body))
    }

    @Test
    fun listBackups_readsEveryPage_andTheTags() {
        answer = { call ->
            if (!call.query.contains("pageToken")) {
                Triple(200, """{"nextPageToken":"p2","files":[{"id":"a","name":"x","appProperties":{"chotoDokan":"backup","kind":"daily","createdAt":"100"}}]}""", emptyMap())
            } else {
                Triple(200, """{"files":[{"id":"b","name":"y","appProperties":{"chotoDokan":"backup","kind":"monthly","createdAt":"200"}},{"id":"c","name":"z"}]}""", emptyMap())
            }
        }
        val files = client().listBackups("folder-1")
        assertEquals(listOf("a", "b", "c"), files.map { it.id })
        assertEquals(listOf(AutoBackupKind.DAILY, AutoBackupKind.MONTHLY, null), files.map { it.kind })
        assertEquals(listOf(100L, 200L, null), files.map { it.createdAt })
        assertTrue(calls[0].query.contains("'folder-1' in parents"))
        assertTrue(calls[0].query.contains("trashed=false"))
        assertTrue(calls[1].query.contains("pageToken=p2"))
    }

    @Test
    fun moveToBin_marksTheFileTrashed() {
        answer = { Triple(200, """{"id":"a"}""", emptyMap()) }
        client().moveToBin("a")
        val call = calls.single()
        assertEquals("/drive/v3/files/a", call.path)
        assertEquals("PATCH", call.headers["x-http-method-override"])
        assertEquals(true, JSONObject(String(call.body)).getBoolean("trashed"))
    }

    @Test
    fun errors_areSortedForTheOwner() {
        answer = { Triple(401, """{"error":{"code":401}}""", emptyMap()) }
        assertKind(DriveErrorKind.UNAUTHORIZED) { client().listBackups("f") }
        answer = { Triple(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""", emptyMap()) }
        assertKind(DriveErrorKind.STORAGE_FULL) { client().moveToBin("a") }
        answer = { Triple(503, "{}", emptyMap()) }
        assertKind(DriveErrorKind.DRIVE_ERROR) { client().listBackups("f") }
        answer = { Triple(200, "not json", emptyMap()) }
        assertKind(DriveErrorKind.DRIVE_ERROR) { client().listBackups("f") }
        // No answer at all: nothing listens on port 1. A just-closed test port is not safe here: it is
        // in Linux's ephemeral range, so now and then the client's own socket is given that port and
        // connects to itself (TCP self-connect), reads its own request back and sees a bad answer.
        assertKind(DriveErrorKind.NETWORK) {
            DriveClient("token-1", "http://127.0.0.1:1", timeoutMillis = 5_000).listBackups("f")
        }
    }

    private fun assertKind(kind: DriveErrorKind, block: () -> Unit) {
        try {
            block()
            fail("expected $kind")
        } catch (e: DriveException) {
            assertEquals(kind, e.kind)
        }
    }
}
