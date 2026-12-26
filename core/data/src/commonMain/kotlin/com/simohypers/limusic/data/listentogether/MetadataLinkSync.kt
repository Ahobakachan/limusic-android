package com.simohypers.limusic.data.listentogether

import com.simohypers.limusic.domain.data.model.metadata.*
import com.simohypers.limusic.domain.manager.DataStoreManager
import com.simohypers.limusic.listentogether.DeviceLinkSession
import com.simohypers.limusic.listentogether.LinkConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import okio.ByteString.Companion.toByteString

/** Receives a complete read-only desktop snapshot. Old cache stays visible until SHA-256,
 * schema and chunk bounds all pass; a failed transfer never clears the offline copy. */
@OptIn(ExperimentalTime::class)
internal class MetadataLinkSync(
    private val session: DeviceLinkSession,
    private val store: DataStoreManager,
    private val scope: CoroutineScope,
) {
    private data class Transfer(
        val source: String,
        val request: String,
        val known: String,
        var revision: String = "",
        var total: Int = 0,
        val chunks: MutableList<ByteArray> = mutableListOf(),
        var size: Int = 0,
        var sentAt: Long = 0,
        var retries: Int = 0,
    )
    private data class Upload(
        val raw: String, val edit: PendingMetadataEdit, val bytes: ByteArray, val digest: String,
        var index: Int = 0, var sentAt: Long = 0, var retries: Int = 0,
    ) {
        val total = (bytes.size + METADATA_CHUNK_BYTES - 1) / METADATA_CHUNK_BYTES
    }
    private var upload: Upload? = null
    private var uploadAt = 0L
    private val lock = Mutex()
    private var transfer: Transfer? = null
    private data class Discovery(val request: String, val peers: Set<String>, val deadline: Long,
        val answers: MutableMap<String, Boolean> = mutableMapOf())
    private var discovery: Discovery? = null
    private var discoverAt = 0L
    private var lastSource: String? = null
    private var lastRefresh = ""
    private var nextAt = 0L
    private var lastStatus = ""
    private var cachedRaw: String? = null
    private var cachedMirror: MetadataMirror? = null
    private val revisionPattern = Regex("[a-f0-9]{64}")

    fun start() {
        scope.launch {
            while (true) {
                try { lock.withLock { tick() } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { transfer = null; upload = null; nextAt = now() + 60_000; status("error") }
                delay(3_000)
            }
        }
    }

    private fun now() = Clock.System.now().toEpochMilliseconds()
    private suspend fun status(value: String) {
        if (lastStatus == value) return
        store.putString(METADATA_SYNC_STATUS, value)
        lastStatus = value
    }
    private fun online(source: String): Boolean {
        val link = session.state.value
        return session.metadataSecureRelay() && link.connection == LinkConnection.CONNECTED &&
            link.users.any { it.userId == source && it.userId != link.selfId && it.isConnected }
    }
    private suspend fun tick() {
        if (store.getString(METADATA_CLEAR).first() == "true") {
            transfer = null
            store.putMetadataMirror("")
            store.putString(METADATA_CLEAR, "")
            cachedRaw = null
            cachedMirror = null
        }
        val source = store.getString(METADATA_SOURCE).first()
        val refresh = store.getString(METADATA_REFRESH).first().orEmpty()
        if (source != lastSource || refresh != lastRefresh) {
            transfer = null
            upload = null
            uploadAt = 0
            discovery = null
            discoverAt = 0
            nextAt = 0
            lastSource = source
            lastRefresh = refresh
        }
        if (metadataAutoSource(source)) {
            transfer = null; upload = null
            discover(source)
            return
        }
        if (source.isNullOrBlank()) { transfer = null; upload = null; discovery = null; status("off"); return }
        if (!session.metadataSecureRelay()) { transfer = null; upload = null; status("insecure"); return }
        if (!online(source)) { transfer = null; upload = null; uploadAt = 0; nextAt = 0; status("waiting"); return }
        if (sendPending(source)) return
        val t = transfer
        if (t != null) {
            if (now() - t.sentAt >= 15_000) {
                if (t.retries++ >= 3) {
                    transfer = null; nextAt = now() + 60_000; status("unavailable")
                } else send(t)
            }
            return
        }
        if (now() < nextAt) return
        val raw = store.metadataMirror.first()
        if (raw != cachedRaw) {
            cachedMirror = parseMetadataMirror(raw)
            cachedRaw = raw
        }
        val known = cachedMirror?.takeIf { it.source == source }?.revision.orEmpty()
        val fresh = Transfer(source, Random.nextLong().toULong().toString(16) + now().toString(16), known)
        transfer = fresh
        status("syncing")
        send(fresh)
    }
    private suspend fun discover(source: String?) {
        val link = session.state.value
        if (!session.metadataSecureRelay()) { discovery = null; status("insecure"); return }
        val peers = if (link.connection == LinkConnection.CONNECTED)
            link.users.filter { it.userId != link.selfId && it.isConnected }.map { it.userId }.toSet()
        else emptySet()
        if (peers.isEmpty()) { discovery = null; discoverAt = 0; status("waiting"); return }
        val active = discovery
        if (active != null) {
            if (active.peers != peers) { discovery = null; discoverAt = 0; return }
            if (now() < active.deadline && active.answers.size < peers.size) return
            // Do not guess if two computers have granted access, or change an explicit selection.
            val unique = uniqueMetadataOffer(active.answers)
            val allowedCount = active.answers.values.count { it }
            discovery = null
            discoverAt = now() + 10_000
            when {
                unique != null -> {
                    if (store.compareMetadataSource(source, unique)) { nextAt = 0; status("syncing") }
                }
                allowedCount > 1 -> status("choose")
                active.answers.isNotEmpty() -> status("denied")
                else -> status("no_offer")
            }
            return
        }
        if (now() < discoverAt) return
        val request = Random.nextLong().toULong().toString(16) + now().toString(16)
        discovery = Discovery(request, peers, now() + 5_000)
        status("discovering")
        for (peer in peers) session.sync(peer, buildJsonObject {
            put("kind", "sync_metadata_probe"); put("v", 1); put("request", request)
        })
    }

    suspend fun receiveOffer(from: String, a: JsonObject) = lock.withLock {
        val active = discovery ?: return@withLock
        if (!metadataAutoSource(store.getString(METADATA_SOURCE).first()) ||
            !online(from) || from !in active.peers || a.str("request") != active.request || a.long("v") != 1L) return@withLock
        active.answers[from] = a.bool("read")
    }

    private suspend fun sendPending(source: String): Boolean {
        val raw = store.metadataPendingEdit.first()
        var u = upload
        if (u?.raw != raw) { upload = null; u = null }
        if (u == null) {
            val edit = parsePendingMetadataEdit(raw)?.takeIf { it.status == "queued" && it.source == source } ?: return false
            if (now() < uploadAt) return false
            val bytes = encodeMetadataMutation(edit.mutation).encodeToByteArray()
            if (bytes.size !in 1..METADATA_EDIT_MAX_BYTES) {
                store.compareMetadataPendingEdit(raw, encodePendingMetadataEdit(edit.copy(status = "invalid")))
                return false
            }
            u = Upload(raw!!, edit, bytes, bytes.toByteString().sha256().hex())
            upload = u
            transfer = null
            sendEdit(u)
        } else if (now() - u.sentAt >= 15_000) {
            if (u.retries++ >= 3) { upload = null; uploadAt = now() + 60_000; return false }
            sendEdit(u)
        }
        return true
    }
    private fun sendEdit(u: Upload) {
        u.sentAt = now()
        val chunk = u.bytes.copyOfRange(u.index * METADATA_CHUNK_BYTES, minOf(u.bytes.size, (u.index + 1) * METADATA_CHUNK_BYTES))
        session.sync(u.edit.source, buildJsonObject {
            put("kind", "sync_metadata_edit"); put("v", 1); put("request", u.edit.request)
            put("digest", u.digest); put("index", u.index); put("total", u.total); put("chunk", Base64.encode(chunk))
        })
    }
    suspend fun receiveEditAck(from: String, a: JsonObject) = lock.withLock {
        val u = upload ?: return@withLock
        if (from != u.edit.source || !online(from) || store.getString(METADATA_SOURCE).first() != from ||
            store.metadataPendingEdit.first() != u.raw || a.str("request") != u.edit.request ||
            a.str("digest") != u.digest || a.long("v") != 1L || a.long("index") != u.index.toLong()) return@withLock
        when (val result = a.str("status") ?: return@withLock) {
            "next" -> { if (u.index < u.total - 1) { u.index++; u.retries = 0; sendEdit(u) }; Unit }
            "restart" -> { upload = null; uploadAt = now() + 3_000 }
            "applied", "conflict", "denied", "invalid", "error" -> {
                if (result == "applied" && u.index != u.total - 1) return@withLock
                store.compareMetadataPendingEdit(u.raw, encodePendingMetadataEdit(u.edit.afterAck(result, Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16))))
                upload = null; uploadAt = 0; transfer = null; nextAt = 0
            }
            else -> Unit
        }
    }

    private fun send(t: Transfer) {
        t.sentAt = now()
        session.sync(t.source, buildJsonObject {
            put("kind", "sync_metadata_pull"); put("v", 1); put("request", t.request)
            put("revision", if (t.chunks.isEmpty()) t.known else t.revision)
            put("index", t.chunks.size)
        })
    }

    suspend fun receive(from: String, a: JsonObject) = lock.withLock {
        val t = transfer ?: return@withLock
        if (from != t.source || store.getString(METADATA_SOURCE).first() != from ||
            store.getString(METADATA_REFRESH).first().orEmpty() != lastRefresh ||
            !online(from) || a.str("request") != t.request ||
            a.long("v") != 1L || a.long("index") != t.chunks.size.toLong()) return@withLock
        val error = a.str("error")
        if (error != null) {
            transfer = null; nextAt = now() + 60_000
            status(when (error) {
                "too_large" -> "too_large"
                "snapshot_error" -> "snapshot_error"
                "denied" -> "denied"
                else -> "unavailable"
            })
            return@withLock
        }
        val revision = a.str("revision").orEmpty()
        if (!revision.matches(revisionPattern)) return@withLock
        if (a.bool("unchanged")) {
            if (t.chunks.isEmpty() && revision == t.known && revision.isNotEmpty()) {
                transfer = null; nextAt = now() + 60_000; status("ready")
            }
            return@withLock
        }
        val totalLong = a.long("total")
        if (totalLong !in 1L..METADATA_MAX_CHUNKS.toLong()) return@withLock
        val total = totalLong.toInt()
        val encoded = a.str("chunk") ?: return@withLock
        if (total !in 1..METADATA_MAX_CHUNKS || encoded.length > METADATA_CHUNK_BYTES * 4 / 3 ||
            encoded.length % 4 != 0 || !encoded.matches(Regex("[A-Za-z0-9+/]+={0,2}"))) return@withLock
        val chunk = runCatching { Base64.decode(encoded) }.getOrNull() ?: return@withLock
        if (chunk.isEmpty() || chunk.size > METADATA_CHUNK_BYTES || t.chunks.size >= total ||
            (t.chunks.size < total - 1 && chunk.size != METADATA_CHUNK_BYTES) ||
            t.size + chunk.size > METADATA_MAX_BYTES) return@withLock
        if (t.chunks.isEmpty()) { t.revision = revision; t.total = total }
        if (t.revision != revision || t.total != total) return@withLock
        t.chunks.add(chunk); t.size += chunk.size; t.retries = 0
        if (t.chunks.size < t.total) { send(t); return@withLock }
        transfer = null
        nextAt = now() + 60_000
        val bytes = ByteArray(t.size)
        var offset = 0
        for (part in t.chunks) { part.copyInto(bytes, offset); offset += part.size }
        if (bytes.toByteString().sha256().hex() != revision) { status("integrity_error"); return@withLock }
        val snapshot = parseMetadataSnapshot(bytes.decodeToString(throwOnInvalidSequence = true))
        if (snapshot == null) { status("invalid_snapshot"); return@withLock }
        // Check the opt-in again immediately before publishing the local copy.
        if (store.getString(METADATA_SOURCE).first() != from ||
            store.getString(METADATA_REFRESH).first().orEmpty() != lastRefresh) return@withLock
        store.putMetadataMirror(encodeMetadataMirror(MetadataMirror(from, revision, snapshot)))
        status("ready")
    }
}
