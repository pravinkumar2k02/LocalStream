package com.localstream.server

import com.localstream.server.model.MediaFile
import com.localstream.server.server.AccessRules
import com.localstream.server.server.OpenedMedia
import com.localstream.server.server.SessionStore
import com.localstream.server.server.StreamingHttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** Runs the real server on this computer, talking to it the way the laptop players do. */
class StreamingServerTest {

    private var server: StreamingHttpServer? = null
    private var saved: String? = null
    private val sessions = SessionStore(null) { saved = it }
    private val token = "a".repeat(64)

    private val video = File.createTempFile("clip", ".mp4").apply {
        deleteOnExit()
        writeBytes(ByteArray(300_000) { (it % 253).toByte() })
    }

    @After
    fun stopServer() {
        server?.stop()
    }

    private fun start(https: Boolean = false, pinEnabled: Boolean = false): String {
        val created = StreamingHttpServer(
            requestedPort = 0,
            useHttps = https,
            sessions = sessions,
            openMedia = { OpenedMedia(video.length(), FileInputStream(video)) },
            rules = AccessRules("4321", pinEnabled, requestsPerSecond = 100, maxFailedAttempts = 3)
        )
        created.start()
        created.updateFiles(listOf(MediaFile("1", "clip.mp4", "video/mp4", video.length())))
        server = created
        return "${if (https) "https" else "http"}://127.0.0.1:${created.port}"
    }

    private fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, ByteArray> {
        val connection = URL(url).openConnection() as HttpURLConnection
        if (connection is HttpsURLConnection) trustSelfSigned(connection)
        connection.connectTimeout = 5000
        connection.readTimeout = 10000
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        val code = connection.responseCode
        val body = (if (code < 400) connection.inputStream else connection.errorStream)?.readBytes() ?: ByteArray(0)
        return code to body
    }

    // The laptop players accept the phone's self-signed certificate in the same way
    private fun trustSelfSigned(connection: HttpsURLConnection) {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
        connection.sslSocketFactory = context.socketFactory
        connection.setHostnameVerifier { _, _ -> true }
    }

    @Test
    fun pairedLaptopCanListAndStreamOverHttps() {
        val base = start(https = true)
        sessions.authorize(token, "Laptop")

        val (listCode, list) = get("$base/files?token=$token")
        val (streamCode, part) = get("$base/stream/1?token=$token", mapOf("Range" to "bytes=100-1099"))

        assertEquals(200, listCode)
        assertTrue(String(list).contains("clip.mp4"))
        assertEquals(206, streamCode)
        assertArrayEquals(video.readBytes().copyOfRange(100, 1100), part)
    }

    @Test
    fun wholeFileArrivesIntact() {
        val base = start()
        sessions.authorize(token, "Laptop")

        val (code, body) = get("$base/stream/1", mapOf("X-Auth-Token" to token))

        assertEquals(200, code)
        assertArrayEquals(video.readBytes(), body)
    }

    @Test
    fun strangersAreRefusedAndThenBanned() {
        val base = start()

        val codes = (1..4).map { get("$base/files?token=wrong-token-$it").first }

        assertEquals(listOf(401, 401, 401, 403), codes)
    }

    @Test
    fun pinOnlyWorksWhenSwitchedOn() {
        assertEquals(401, get("${start(pinEnabled = false)}/files?pin=4321").first)
        server?.stop()
        assertEquals(200, get("${start(pinEnabled = true)}/files?pin=4321").first)
    }

    @Test
    fun laptopsPairedWithTheServerOffStayPaired() {
        sessions.authorize(token, "Laptop")
        val afterRestart = SessionStore(saved) {}

        assertTrue(afterRestart.isAuthorized(token))
        assertEquals("Laptop", afterRestart.devices.value.single().clientName)
        assertEquals(200, get("${start()}/files?token=$token").first)
    }

    @Test
    fun removedLaptopsLoseAccess() {
        val base = start()
        sessions.authorize(token, "Laptop")
        sessions.revoke(token)

        assertEquals(401, get("$base/files?token=$token").first)
    }
}
