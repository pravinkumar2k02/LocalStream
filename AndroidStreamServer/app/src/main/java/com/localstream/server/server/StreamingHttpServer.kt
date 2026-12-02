package com.localstream.server.server

import android.util.Log
import com.google.gson.Gson
import com.localstream.server.model.MediaFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A media file opened for reading. */
class OpenedMedia(val length: Long, val stream: FileInputStream, private val owner: Closeable? = null) : Closeable {
    override fun close() {
        runCatching { stream.close() }
        runCatching { owner?.close() }
    }
}

/** Settings that can change while the server runs. */
data class AccessRules(
    val pin: String,
    val pinAuthEnabled: Boolean,
    val requestsPerSecond: Int,
    val maxFailedAttempts: Int,
    val banSeconds: Int = 60
)

/**
 * High-performance, lightweight embedded HTTP/HTTPS server supporting:
 * - End-to-End TLS / HTTPS encryption via RSA-2048 self-signed certificates
 * - Multi-device cryptographic session token authorization (QR Code pairing)
 * - Configurable sliding-window rate limiting & brute-force IP ban protection
 * - HTTP Range (206 Partial Content) streaming for smooth seeking
 * - CORS headers for cross-origin browser/client requests
 */
class StreamingHttpServer(
    private val requestedPort: Int,
    val useHttps: Boolean,
    private val sessions: SessionStore,
    private val openMedia: (MediaFile) -> OpenedMedia?,
    rules: AccessRules,
    private val onLog: (String) -> Unit = {},
    /** Called with the number of requests being served, so the phone can be kept awake. */
    private val onActivity: (Int) -> Unit = {}
) {
    companion object {
        private const val TAG = "StreamingHttpServer"
        private const val BUFFER_SIZE = 64 * 1024
        private const val MAX_LINE = 8 * 1024
        private const val MAX_HEADERS = 100
    }

    @Volatile
    private var rules: AccessRules = rules
    private val rateLimiter = RateLimiter(rules.requestsPerSecond, rules.maxFailedAttempts, rules.banSeconds)

    @Volatile
    private var files: List<MediaFile> = emptyList()

    private val gson = Gson()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false
    private val threadPool = Executors.newFixedThreadPool(16)
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val activeRequests = AtomicInteger()

    val port: Int get() = serverSocket?.localPort ?: requestedPort

    fun updateFiles(newFiles: List<MediaFile>) {
        files = newFiles
        log("File library updated: ${newFiles.size} files")
    }

    fun updateRules(newRules: AccessRules) {
        rules = newRules
        rateLimiter.maxRequestsPerSecond = newRules.requestsPerSecond
        rateLimiter.maxFailedAttempts = newRules.maxFailedAttempts
        rateLimiter.banDurationSeconds = newRules.banSeconds
    }

    /**
     * Opens the port. Generating the certificate takes a moment, so call this off the UI thread.
     * Throws when the server cannot start, for example because the port is in use.
     */
    fun start() {
        val socket = if (useHttps) {
            CertificateHelper.generateSelfSignedSslContext().first.serverSocketFactory.createServerSocket()
        } else {
            ServerSocket()
        }
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(requestedPort))
        } catch (e: Exception) {
            socket.close()
            throw e
        }
        serverSocket = socket
        running = true
        thread(name = "stream-accept") {
            while (running) {
                try {
                    val client = socket.accept()
                    clients.add(client)
                    threadPool.execute { handleClient(client) }
                } catch (e: Exception) {
                    if (running) Log.e(TAG, "Could not accept a connection", e)
                    if (socket.isClosed) break
                }
            }
        }
        log(
            if (useHttps) "Secure HTTPS server started on port $port"
            else "HTTP server started on port $port"
        )
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { serverSocket?.close() }
        // Closing a TLS connection can block, so it is kept off the caller's thread
        thread(name = "stream-close") {
            clients.forEach { runCatching { it.close() } }
            clients.clear()
            threadPool.shutdownNow()
        }
        log("Streaming server stopped")
    }

    private fun handleClient(socket: Socket) {
        val clientIp = (socket.remoteSocketAddress as? InetSocketAddress)?.address?.hostAddress ?: "unknown"
        onActivity(activeRequests.incrementAndGet())
        try {
            socket.soTimeout = 15000
            val input = BufferedInputStream(socket.getInputStream())
            val out = BufferedOutputStream(socket.getOutputStream())

            val parts = (readLine(input) ?: return).split(" ")
            if (parts.size < 2) {
                return sendError(out, 400, "Bad Request", "Bad request")
            }
            val method = parts[0].uppercase()
            val rawPath = parts[1]

            val headers = mutableMapOf<String, String>()
            for (i in 0 until MAX_HEADERS) {
                val line = readLine(input)
                if (line.isNullOrBlank()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            when (val check = rateLimiter.checkRequest(clientIp)) {
                is RateLimitResult.Banned -> {
                    log("403: $clientIp is banned for ${check.remainingSeconds}s more")
                    return sendError(out, 403, "Forbidden", "Too many failed attempts. IP banned for ${check.remainingSeconds} more seconds.")
                }
                is RateLimitResult.RateExceeded -> {
                    log("429: $clientIp sent more than ${rules.requestsPerSecond} requests a second")
                    return sendError(out, 429, "Too Many Requests", "Rate limit exceeded. Please slow down.")
                }
                is RateLimitResult.Allowed -> {}
            }

            val path = rawPath.substringBefore('?')
            val query = parseQueryParams(rawPath.substringAfter('?', ""))

            if (method == "OPTIONS") return sendCorsOptionsResponse(out)

            val token = query["token"]
                ?: query["pin"]
                ?: headers["x-auth-token"]
                ?: headers["x-pin"]
                ?: headers["authorization"]?.removePrefix("Bearer ")?.trim()

            val current = rules
            val paired = token != null && sessions.isAuthorized(token)
            val usedPin = current.pinAuthEnabled && token != null && token == current.pin

            if (!paired && !usedPin) {
                val banned = rateLimiter.recordFailedAuth(clientIp)
                val message = if (!current.pinAuthEnabled && token == current.pin) {
                    "PIN authentication is currently disabled on the server. Please scan the QR code to pair, or turn ON the PIN toggle in the Android app."
                } else {
                    "Unauthorized: Invalid or missing token/PIN"
                }
                log("401: $clientIp was not recognised${if (banned) " and is now banned" else ""}")
                return sendError(out, 401, "Unauthorized", message)
            }

            rateLimiter.recordSuccessfulAuth(clientIp)
            if (paired) sessions.seen(token!!, clientIp)
            log("$method $path from $clientIp (range: ${headers["range"] ?: "none"})")

            when {
                path == "/files" && method == "GET" -> handleGetFiles(out)
                path.startsWith("/stream/") && (method == "GET" || method == "HEAD") ->
                    handleStream(out, path.removePrefix("/stream/"), method, headers["range"])
                path == "/status" && method == "GET" -> sendJson(
                    out, 200, "OK",
                    mapOf(
                        "server" to "LocalStream",
                        "status" to "online",
                        "https" to useHttps,
                        "authorizedDevices" to sessions.count,
                        "filesCount" to files.size
                    )
                )
                else -> sendError(out, 404, "Not Found", "Endpoint not found: $path")
            }
        } catch (_: SocketException) {
            // Players close connections while seeking
        } catch (e: Exception) {
            Log.d(TAG, "Request ended: ${e.message}")
        } finally {
            runCatching { socket.close() }
            clients.remove(socket)
            onActivity(activeRequests.decrementAndGet())
        }
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) {
            val next = input.read()
            if (next == -1) return if (line.isEmpty()) null else line.toString()
            if (next == '\n'.code) return line.toString()
            if (next != '\r'.code) line.append(next.toChar())
            if (line.length > MAX_LINE) throw IOException("Request line too long")
        }
    }

    private fun handleGetFiles(out: OutputStream) {
        sendJson(
            out, 200, "OK",
            files.map { mapOf("id" to it.id, "name" to it.name, "mimeType" to it.mimeType, "size" to it.size) }
        )
    }

    private fun handleStream(out: OutputStream, fileId: String, method: String, rangeHeader: String?) {
        val file = files.firstOrNull { it.id == fileId }
            ?: return sendError(out, 404, "Not Found", "File ID not found: $fileId")
        val media = try {
            openMedia(file)
        } catch (e: Exception) {
            Log.e(TAG, "Could not open ${file.name}", e)
            null
        } ?: return sendError(out, 500, "Internal Server Error", "Could not open file $fileId")

        media.use {
            val total = media.length
            val range = HttpRange.parse(rangeHeader, total)
            if (range == null) {
                out.write(
                    "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        .toByteArray(StandardCharsets.US_ASCII)
                )
                out.flush()
                return
            }

            val header = buildString {
                if (range.isPartial) {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Range: bytes ${range.start}-${range.end}/$total\r\n")
                } else {
                    append("HTTP/1.1 200 OK\r\n")
                }
                append("Content-Type: ${file.mimeType}\r\n")
                append("Content-Length: ${range.length}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("Access-Control-Expose-Headers: Content-Range, Content-Length, Accept-Ranges\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(header.toByteArray(StandardCharsets.US_ASCII))
            out.flush()
            if (method == "GET") copyRange(media.stream, range.start, range.length, out)
        }
    }

    private fun copyRange(stream: FileInputStream, offset: Long, length: Long, out: OutputStream) {
        stream.channel.position(offset)
        val buffer = ByteArray(BUFFER_SIZE)
        var remaining = length
        while (remaining > 0 && running) {
            val read = stream.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read == -1) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        out.flush()
    }

    private fun sendError(out: OutputStream, code: Int, status: String, message: String) =
        sendJson(out, code, status, mapOf("error" to message))

    private fun sendJson(out: OutputStream, code: Int, status: String, body: Any) {
        val data = gson.toJson(body).toByteArray(StandardCharsets.UTF_8)
        val header = "HTTP/1.1 $code $status\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${data.size}\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Access-Control-Allow-Headers: *\r\n" +
                "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                "Connection: close\r\n\r\n"
        out.write(header.toByteArray(StandardCharsets.US_ASCII))
        out.write(data)
        out.flush()
    }

    private fun sendCorsOptionsResponse(out: OutputStream) {
        val response = "HTTP/1.1 200 OK\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Access-Control-Allow-Headers: Range, X-PIN, X-Auth-Token, Authorization, Content-Type\r\n" +
                "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                "Access-Control-Max-Age: 86400\r\n" +
                "Content-Length: 0\r\n" +
                "Connection: close\r\n\r\n"
        out.write(response.toByteArray(StandardCharsets.US_ASCII))
        out.flush()
    }

    private fun parseQueryParams(queryString: String): Map<String, String> {
        if (queryString.isBlank()) return emptyMap()
        return queryString.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(pair.substring(0, idx), "UTF-8") to URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
        }.toMap()
    }

    private fun log(message: String) {
        Log.d(TAG, message)
        onLog(message)
    }
}
