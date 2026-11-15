package com.nikodindon.memopousse

import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.sync.*
import java.net.ServerSocket
import java.net.InetAddress
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class HttpSyncApiTest {
    private lateinit var server: LoopbackServer
    private var code = 200
    private var response = ""
    private var delay = 0L
    private var count = 0
    private var received = ""
    private var authorization = ""
    private lateinit var auth: Credentials
    private val api = HttpSyncApi(true, 2000)
    private val note = RawCapture(UUID.randomUUID().toString(), "  Source 🌱\n", 100, "fr")
    private fun validCapture() = JSONObject().put("id", note.id).put("original_text", note.originalText)
        .put("text", note.originalText).put("language", note.language).put("revision", 1)
        .put("created_at", "2026-01-01T00:00:00+00:00").put("updated_at", "2026-01-01T00:00:00+00:00")

    @Before fun start() {
        server = LoopbackServer()
        server.handler = { request ->
            count++
            authorization = request.headers["authorization"].orEmpty()
            received = request.body
            Reply(code, response, delay = delay)
        }
        auth = Credentials("http://127.0.0.1:${server.port}", "synthetic-" + "x".repeat(32))
    }
    @After fun stop() { server.close() }

    @Test fun validatesReadinessAndCompatibility() {
        response = """{"status":"ready","sync_protocol":1}"""
        assertNull(api.ready(auth))
        response = """{"status":"ready"}"""
        assertEquals(SyncFailure.INCOMPATIBLE, api.ready(auth))
    }
    @Test fun serializesLosslesslyAndAcceptsOnlyValidated200Or201() {
        response = validCapture().toString()
        for (status in listOf(200, 201)) {
            code = status
            assertNull(api.send(auth, note, "CREATE"))
            val json = JSONObject(received)
            assertEquals(note.originalText, json.getString("original_text"))
            assertEquals(note.id, json.getString("id"))
            assertEquals("Bearer ${auth.token}", authorization)
        }
        response = validCapture().put("id", UUID.randomUUID().toString()).toString()
        assertEquals(SyncFailure.INCOMPATIBLE, api.send(auth, note, "CREATE"))
    }
    @Test fun mapsAuthenticationConflictsAndRetryableFailures() {
        for ((status, expected) in listOf(401 to SyncFailure.AUTH, 403 to SyncFailure.AUTH,
            409 to SyncFailure.CONFLICT, 410 to SyncFailure.CONFLICT, 500 to SyncFailure.RETRY,
            503 to SyncFailure.RETRY, 429 to SyncFailure.RETRY, 422 to SyncFailure.INCOMPATIBLE)) {
            code = status
            assertEquals(expected, api.send(auth, note, "CREATE"))
        }
    }
    @Test fun modifiedRemoteCaptureIsNotSilentlyConfirmed() {
        response = validCapture().put("revision", 2).put("text", "Remote edit").toString()
        assertEquals(SyncFailure.CONFLICT, api.send(auth, note, "CREATE"))
    }
    @Test fun tombstoneAcknowledgmentAndPayloadHaveNoNoteText() {
        response = """{"id":"${note.id}","revision":1,"deleted":true,"protocol_version":1}"""
        assertNull(api.send(auth, note, "DELETE"))
        val json = JSONObject(received)
        assertEquals(1, json.getInt("revision"))
        assertFalse(json.has("original_text"))
        response = """{"id":"${note.id}","deleted":false,"protocol_version":1}"""
        assertEquals(SyncFailure.INCOMPATIBLE, api.send(auth, note, "DELETE"))
    }
    @Test fun malformedAndOversizedBodiesCannotConfirmSync() {
        for (body in listOf("not-json", "[]", "{}", " ".repeat(262_145))) {
            response = body
            assertEquals(SyncFailure.INCOMPATIBLE, api.send(auth, note, "CREATE"))
        }
    }
    @Test fun revisionsUseStrictSigned64BitIntegers() {
        response = validCapture().put("revision", Long.MAX_VALUE).put("text", "Remote edit").toString()
        assertEquals(SyncFailure.CONFLICT, api.send(auth, note, "CREATE"))
        response = """{"id":"${note.id}","revision":${Long.MAX_VALUE},"deleted":true,"protocol_version":1}"""
        assertNull(api.send(auth, note, "DELETE"))
        response = """{"id":"${note.id}","revision":1.5,"deleted":true,"protocol_version":1}"""
        assertEquals(SyncFailure.INCOMPATIBLE, api.send(auth, note, "DELETE"))
    }
    @Test fun maximumEscapedSourceStillFitsBoundedReply() {
        val source = "\u0001".repeat(19_999) + "X"
        val large = note.copy(originalText = source)
        response = validCapture().put("original_text", source).put("text", source).toString()
        assertNull(api.send(auth, large, "CREATE"))
        assertEquals(source, JSONObject(received).getString("original_text"))
    }
    @Test fun incompleteMetadataCannotConfirmCreate() {
        for (json in listOf(validCapture().put("created_at", "bad"),
            validCapture().apply { remove("updated_at") }, validCapture().put("revision", "1"))) {
            response = json.toString()
            assertEquals(SyncFailure.INCOMPATIBLE, api.send(auth, note, "CREATE"))
        }
    }
    @Test fun timeoutIsRetryableAndSecretsAreRedacted() {
        delay = 800
        assertEquals(SyncFailure.RETRY, HttpSyncApi(true, 100).ready(auth))
        assertFalse(auth.toString().contains(auth.token))
    }
    @Test fun redirectsNeverForwardBearerToAnotherOrigin() {
        var leaked = false
        val other = LoopbackServer()
        other.handler = { leaked = true; Reply(204, "") }
        try {
            server.handler = { Reply(302, "", mapOf("Location" to "http://127.0.0.1:${other.port}/")) }
            assertEquals(SyncFailure.INCOMPATIBLE, api.ready(auth))
            assertFalse(leaked)
        } finally { other.close() }
    }

    @Test fun noRequestWithoutValidConfiguration() {
        assertEquals(SyncFailure.URL, api.ready(Credentials("http://example.net", auth.token)))
        assertEquals(SyncFailure.AUTH, api.ready(Credentials(auth.url, "")))
        assertEquals(0, count)
    }
    @Test fun untrustedTlsCertificateIsRejected() {
        val directory = Files.createTempDirectory("memopousse-tls-test")
        val keyfile = directory.resolve("test.p12")
        val password = "synthetic-password"
        val process = ProcessBuilder("${System.getProperty("java.home")}/bin/keytool", "-genkeypair", "-alias", "test",
            "-keyalg", "RSA", "-keysize", "2048", "-keystore", keyfile.toString(), "-storetype", "PKCS12",
            "-storepass", password, "-keypass", password, "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1", "-validity", "1")
            .redirectErrorStream(true).start()
        process.inputStream.use { it.readBytes() }
        assertEquals(0, process.waitFor())
        val keys = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(keyfile).use { load(it, password.toCharArray()) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, password.toCharArray()) }
        val ssl = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        val https = LoopbackServer(ssl.serverSocketFactory.createServerSocket(0, 50, InetAddress.getByName("127.0.0.1")))
        try {
            assertEquals(SyncFailure.TLS, HttpSyncApi(true, 5000).ready(Credentials("https://127.0.0.1:${https.port}", auth.token)))
        } finally { https.close(); Files.deleteIfExists(keyfile); Files.deleteIfExists(directory) }

    }
}


private data class Request(val headers: Map<String, String>, val body: String)
private data class Reply(val code: Int, val body: String, val headers: Map<String, String> = emptyMap(), val delay: Long = 0)

private class LoopbackServer(private val socket: ServerSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) : AutoCloseable {
    val port: Int get() = socket.localPort
    @Volatile var handler: (Request) -> Reply = { Reply(204, "") }
    private val executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    init {
        executor.execute {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: IOException) { break }
                executor.execute {
                    client.use {
                        try {
                            it.soTimeout = 5000
                            val input = it.getInputStream().buffered()
                            line(input) // request line
                            val headers = mutableMapOf<String, String>()
                            while (true) {
                                val header = line(input)
                                if (header.isEmpty()) break
                                val separator = header.indexOf(':')
                                headers[header.substring(0, separator).lowercase()] = header.substring(separator + 1).trim()
                            }
                            val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
                            var read = 0
                            while (read < body.size) {
                                val n = input.read(body, read, body.size - read)
                                if (n < 0) throw IOException("Incomplete test request")
                                read += n
                            }
                            val reply = handler(Request(headers, body.toString(Charsets.UTF_8)))
                            if (reply.delay > 0) Thread.sleep(reply.delay)
                            val bytes = reply.body.toByteArray(Charsets.UTF_8)
                            val start = "HTTP/1.1 ${reply.code} Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n" +
                                reply.headers.entries.joinToString("") { e -> "${e.key}: ${e.value}\r\n" } + "\r\n"
                            it.getOutputStream().write(start.toByteArray(Charsets.UTF_8) + bytes)
                        } catch (_: IOException) { /* Expected for timeouts and rejected TLS. */ }
                        catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                    }
                }
            }
        }
    }
    private fun line(input: InputStream): String {
        val result = StringBuilder()
        while (result.length < 16_384) {
            val next = input.read()
            if (next < 0) throw IOException("EOF")
            if (next == 10) return result.toString().trimEnd('\r')
            result.append(next.toChar())
        }
        throw IOException("Test header too long")
    }
    override fun close() { socket.close(); executor.shutdownNow() }
}
