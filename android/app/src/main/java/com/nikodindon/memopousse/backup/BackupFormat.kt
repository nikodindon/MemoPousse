package com.nikodindon.memopousse.backup

import com.nikodindon.memopousse.review.*
import java.io.*
import java.nio.charset.CodingErrorAction
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant

/** V1 canonical JSON: sorted object keys / UUID arrays, integer decimals, UTF-8, control chars as \u00xx. */
object BackupFormat {
    private fun obj(vararg pairs: Pair<String, Any?>) = linkedMapOf(*pairs)
    private fun <T> rows(items: List<T>, id: (T) -> String, row: (T) -> Any?): List<Any?> {
        val ordered = items.sortedBy(id)
        return object : AbstractList<Any?>() {
            override val size get() = ordered.size
            override fun get(index: Int): Any? = row(ordered[index])
        }
    }
    private fun card(c: ReviewCard) = obj("id" to c.id, "capture_id" to c.captureId, "question" to c.question, "answer" to c.answer,
        "created_at" to c.createdAt, "modified_at" to c.modifiedAt, "revision" to c.revision, "origin" to c.origin)
    private fun payload(p: BackupPayload): Map<String, Any?> = obj(
        "captures" to rows(p.captures, { it.id }) { obj("id" to it.id, "original_text" to it.originalText, "created_at" to it.createdAt, "language" to it.language) },
        "review_cards" to rows(p.cards, { it.id }, ::card),
        "review_sessions" to rows(p.sessions, { it.id }) { obj("id" to it.id, "created_at" to it.createdAt, "state" to it.state, "finished_at" to it.finishedAt) },
        "review_steps" to rows(p.steps, { it.id }) { obj("id" to it.id, "session_id" to it.sessionId, "card_id" to it.cardId, "position" to it.position,
            "card_revision" to it.cardRevision, "revealed" to it.revealed, "state" to it.state) },
        "review_events" to rows(p.events, { it.id }) { obj("id" to it.id, "card_id" to it.cardId, "session_id" to it.sessionId, "card_revision" to it.cardRevision,
            "occurred_at" to it.occurredAt, "sequence" to it.sequence, "rating" to it.rating, "question" to it.question, "answer" to it.answer) },
    )
    private fun writeJson(value: Any?, writer: Writer) {
        when (value) {
            null -> writer.write("null")
            is String -> {
                writer.write("\"")
                var start = 0
                value.forEachIndexed { index, c ->
                    val escape = when {
                        c == '"' -> "\\\""
                        c == '\\' -> "\\\\"
                        c < ' ' -> "\\u" + c.code.toString(16).padStart(4, '0')
                        else -> null
                    }
                    if (escape != null) {
                        if (index > start) writer.write(value, start, index - start)
                        writer.write(escape); start = index + 1
                    }
                }
                if (start < value.length) writer.write(value, start, value.length - start)
                writer.write("\"")
            }
            is Long, is Int, is Boolean -> writer.write(value.toString())
            is Map<*, *> -> {
                writer.write("{")
                value.entries.sortedBy { it.key as String }.forEachIndexed { index, e ->
                    if (index > 0) writer.write(",")
                    writeJson(e.key, writer); writer.write(":"); writeJson(e.value, writer)
                }
                writer.write("}")
            }
            is List<*> -> {
                writer.write("[")
                value.forEachIndexed { index, row -> if (index > 0) writer.write(","); writeJson(row, writer) }
                writer.write("]")
            }
            else -> throw BackupFailure("INVALID")
        }
    }
    private val sink get() = object : OutputStream() { override fun write(b: Int) {} ; override fun write(b: ByteArray, off: Int, len: Int) {} }
    private fun hash(value: Any?): String {
        val digest = MessageDigest.getInstance("SHA-256")
        OutputStreamWriter(DigestOutputStream(sink, digest), Charsets.UTF_8).use { writeJson(value, it) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    fun payloadHash(p: BackupPayload): String = hash(payload(p))
    fun write(p: BackupPayload, createdAt: Long, output: OutputStream): String {
        BackupValidator.validate(p)
        if (createdAt !in 0..BackupLimits.LAST_DATE) throw BackupFailure("INVALID")
        val tree = payload(p)
        val checksum = hash(tree)
        val root = obj("format" to "memopousse-backup", "schema_version" to 1, "created_at" to Instant.ofEpochMilli(createdAt).toString(),
            "application_schema_version" to 5, "payload" to tree, "integrity" to obj("algorithm" to "SHA-256", "payload_sha256" to checksum))
        val writer = OutputStreamWriter(LimitedOutput(output), Charsets.UTF_8)
        writeJson(root, writer); writer.flush() // Caller owns and must successfully close the stream.
        return checksum
    }
    fun bytes(p: BackupPayload, createdAt: Long = 0): ByteArray = ByteArrayOutputStream().also { write(p, createdAt, it) }.toByteArray()

    private class LimitedOutput(private val output: OutputStream) : OutputStream() {
        private var count = 0
        override fun write(b: Int) { if (++count > BackupLimits.BYTES) throw BackupFailure("LIMIT"); output.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len > BackupLimits.BYTES - count) throw BackupFailure("LIMIT")
            count += len; output.write(b, off, len)
        }
    }
    fun read(input: InputStream): BackupArchive {
        val bounded = object : FilterInputStream(input) {
            var count = 0
            override fun read(): Int {
                val value = super.read()
                if (value >= 0 && ++count > BackupLimits.BYTES) throw BackupFailure("LIMIT")
                return value
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val n = `in`.read(buffer, offset, minOf(length, BackupLimits.BYTES - count + 1))
                if (n > 0) { count += n; if (count > BackupLimits.BYTES) throw BackupFailure("LIMIT") }
                return n
            }
        }
        return try {
            val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            decode(StrictJson(InputStreamReader(bounded, decoder).buffered()).parse())
        } catch (_: java.nio.charset.CharacterCodingException) { throw BackupFailure("INVALID") }
    }
    @Suppress("UNCHECKED_CAST")
    private fun objectValue(value: Any?, vararg keys: String): Map<String, Any?> {
        val obj = value as? Map<String, Any?> ?: throw BackupFailure("INVALID")
        if (obj.keys != keys.toSet()) throw BackupFailure("INVALID")
        return obj
    }
    private fun Map<String, Any?>.string(key: String) = this[key] as? String ?: throw BackupFailure("INVALID")
    private fun Map<String, Any?>.long(key: String) = this[key] as? Long ?: throw BackupFailure("INVALID")
    private fun Map<String, Any?>.int(key: String): Int {
        val value = long(key); if (value !in Int.MIN_VALUE..Int.MAX_VALUE) throw BackupFailure("INVALID"); return value.toInt()
    }
    private fun Map<String, Any?>.bool(key: String) = this[key] as? Boolean ?: throw BackupFailure("INVALID")
    private fun <T> Map<String, Any?>.rows(key: String, block: (Any?) -> T): List<T> =
        (this[key] as? List<*>)?.map(block) ?: throw BackupFailure("INVALID")
    private fun decode(parsed: Any?): BackupArchive {
        val root = objectValue(parsed, "format", "schema_version", "created_at", "application_schema_version", "payload", "integrity")
        if (root.string("format") != "memopousse-backup" || root.long("schema_version") != 1L || root.long("application_schema_version") != 5L) throw BackupFailure("UNSUPPORTED")
        val created = try {
            val time = Instant.parse(root.string("created_at"))
            if (time.nano % 1000000 != 0) throw BackupFailure("INVALID")
            time.toEpochMilli()
        } catch (_: java.time.DateTimeException) { throw BackupFailure("INVALID") } catch (_: ArithmeticException) { throw BackupFailure("INVALID") }
        if (created !in 0..BackupLimits.LAST_DATE) throw BackupFailure("INVALID")
        val data = objectValue(root["payload"], "captures", "review_cards", "review_sessions", "review_steps", "review_events")
        val p = BackupPayload(
            data.rows("captures") { value -> objectValue(value, "id", "original_text", "created_at", "language").let { BackupCapture(it.string("id"), it.string("original_text"), it.long("created_at"), it.string("language")) } },
            data.rows("review_cards") { value -> objectValue(value, "id", "capture_id", "question", "answer", "created_at", "modified_at", "revision", "origin").let {
                ReviewCard(it.string("id"), it.string("capture_id"), it.string("question"), it.string("answer"), it.long("created_at"), it.long("modified_at"), it.long("revision"), it.string("origin")) } },
            data.rows("review_sessions") { value -> objectValue(value, "id", "created_at", "state", "finished_at").let { ReviewSession(it.string("id"), it.long("created_at"), it.string("state"), it.long("finished_at")) } },
            data.rows("review_steps") { value -> objectValue(value, "id", "session_id", "card_id", "position", "card_revision", "revealed", "state").let {
                ReviewStep(it.string("id"), it.string("session_id"), it.string("card_id"), it.int("position"), it.long("card_revision"), it.bool("revealed"), it.string("state")) } },
            data.rows("review_events") { value -> objectValue(value, "id", "card_id", "session_id", "card_revision", "occurred_at", "sequence", "rating", "question", "answer").let {
                ReviewEvent(it.string("id"), it.string("card_id"), it.string("session_id"), it.long("card_revision"), it.long("occurred_at"), it.long("sequence"), it.int("rating"), it.string("question"), it.string("answer")) } },
        )
        BackupValidator.validate(p)
        val integrity = objectValue(root["integrity"], "algorithm", "payload_sha256")
        val expected = integrity.string("payload_sha256")
        if (integrity.string("algorithm") != "SHA-256" || !expected.matches(Regex("[0-9a-f]{64}"))) throw BackupFailure("INVALID")
        val actual = payloadHash(p)
        if (!MessageDigest.isEqual(actual.toByteArray(Charsets.US_ASCII), expected.toByteArray(Charsets.US_ASCII))) throw BackupFailure("INTEGRITY")
        return BackupArchive(created, p, actual)
    }
}
