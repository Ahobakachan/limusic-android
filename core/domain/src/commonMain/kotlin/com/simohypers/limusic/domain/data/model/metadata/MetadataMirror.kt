package com.simohypers.limusic.domain.data.model.metadata

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

const val METADATA_SOURCE = "plus_metadata_source"
// null is a fresh installation; "" is an explicit opt-out. Re-discovery is explicit.
const val METADATA_AUTO_SOURCE = "@auto"
fun metadataAutoSource(source: String?) = source == null || source == METADATA_AUTO_SOURCE
fun metadataSelectedSource(source: String?) = !source.isNullOrBlank() && !metadataAutoSource(source)
/** Only one granted offer may be selected automatically. */
fun uniqueMetadataOffer(answers: Map<String, Boolean>): String? = answers.filterValues { it }.keys.singleOrNull()
/** Keep the typed value; otherwise display the newly received baseline. */
fun rebaseMetadataText(previous: String, typed: String, latest: String): String = if (typed == previous) latest else typed
const val METADATA_SYNC_STATUS = "plus_metadata_status"
const val METADATA_REFRESH = "plus_metadata_refresh"
const val METADATA_CLEAR = "plus_metadata_clear"
const val METADATA_MAX_BYTES = 16 * 1024 * 1024
const val METADATA_CHUNK_BYTES = 48 * 1024
const val METADATA_MAX_CHUNKS = (METADATA_MAX_BYTES + METADATA_CHUNK_BYTES - 1) / METADATA_CHUNK_BYTES
private val videoId = Regex("[A-Za-z0-9_-]{11}")
private val revisionId = Regex("[a-f0-9]{64}")
private val channelId = Regex("UC[A-Za-z0-9_-]{22}")

@Serializable
data class MirrorCredit(val text: String, val id: String? = null)

@Serializable
data class MirrorTrack(
    val title: String,
    val artists: String,
    val artistId: String? = null,
    val artistCredits: List<MirrorCredit>? = null,
    val album: String? = null,
    val year: String? = null,
    val lyrics: String? = null,
) {
    fun valid() = title.length <= 16384 && artists.length <= 16384 &&
        (album?.length ?: 0) <= 16384 && (lyrics?.length ?: 0) <= 50000 &&
        (year == null || year.matches(Regex("(?:[0-9]{4})?"))) &&
        (artistId == null || artistId.matches(channelId)) &&
        (artistCredits == null || artistCredits.size <= 30 && artistCredits.all {
            it.text.isNotBlank() && it.text.length <= 16384 && (it.id == null || it.id.matches(channelId))
        })
}
/** An artist name is display data; an optional UC channel ID is navigation data. */
fun metadataChannelId(id: String?) = id?.takeIf { it.matches(channelId) }
fun MirrorTrack.displayCredits(): List<MirrorCredit> =
    artistCredits.orEmpty().filter { it.text.isNotBlank() }.takeIf { it.isNotEmpty() }
        ?: artists.takeIf { it.isNotBlank() }?.let { listOf(MirrorCredit(it, metadataChannelId(artistId))) }.orEmpty()
fun MirrorTrack.displayArtists(): String = displayCredits().joinToString(" & ") { it.text }
fun MirrorTrack.editableCredits(): List<MirrorCredit> = displayCredits().ifEmpty { listOf(MirrorCredit("")) }
fun normalizedMetadataCredits(credits: List<MirrorCredit>): List<MirrorCredit> =
    credits.filter { it.text.isNotBlank() }.take(30).map { MirrorCredit(it.text.trim(), metadataChannelId(it.id)) }

@Serializable
data class MirrorMetadataRow(val id: String, val value: MirrorTrack)
@Serializable
data class MirrorArtworkRow(val id: String, val jpeg: String)

@Serializable
data class MetadataSnapshot(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val metadata: List<MirrorMetadataRow>,
    val artwork: List<MirrorArtworkRow>,
) {
    fun valid(): Boolean = format == "limusic-plus-metadata" && version == 1 && exportedAt == 0L &&
        metadata.size <= 100000 && artwork.size <= 100000 &&
        metadata.map { it.id }.toSet().size == metadata.size &&
        artwork.map { it.id }.toSet().size == artwork.size &&
        metadata.all { it.id.matches(videoId) && it.value.valid() } &&
        artwork.all { it.id.matches(videoId) && validMirrorJpeg(it.jpeg) }
}

@Serializable
data class MetadataMirror(val source: String, val revision: String, val snapshot: MetadataSnapshot) {
    val tracks: Map<String, MirrorTrack> get() = snapshot.metadata.associate { it.id to it.value }
    val covers: Map<String, String> get() = snapshot.artwork.associate { it.id to it.jpeg }
}

private val mirrorJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun parseMetadataSnapshot(raw: String): MetadataSnapshot? =
    if (raw.length > METADATA_MAX_BYTES) null else runCatching {
        mirrorJson.decodeFromString<MetadataSnapshot>(raw).takeIf { it.valid() }
    }.getOrNull()

/** The portable desktop reader expects optional fields to be absent, not JSON null. */
fun encodePortableMetadataBackup(snapshot: MetadataSnapshot): String {
    require(snapshot.valid())
    val json = Json { encodeDefaults = true; explicitNulls = false }
    return json.encodeToString(MetadataSnapshot.serializer(), snapshot).also {
        require(it.encodeToByteArray().size <= METADATA_MAX_BYTES)
    }
}

fun encodeMetadataMirror(mirror: MetadataMirror): String = mirrorJson.encodeToString(MetadataMirror.serializer(), mirror)

fun parseMetadataMirror(raw: String?): MetadataMirror? =
    raw?.takeIf { it.length <= METADATA_MAX_BYTES * 2 }?.let {
        runCatching { mirrorJson.decodeFromString<MetadataMirror>(it).takeIf { m ->
            m.source.isNotBlank() && m.source.length <= 128 && m.revision.matches(revisionId) && m.snapshot.valid()
        } }.getOrNull()
    }

private fun validMirrorJpeg(encoded: String): Boolean {
    if (encoded.isEmpty() || encoded.length > 2796204 || encoded.length % 4 != 0 ||
        !encoded.matches(Regex("[A-Za-z0-9+/]+={0,2}"))) return false
    val b = runCatching { Base64.decode(encoded) }.getOrNull() ?: return false
    if (b.size < 4 || b.size > 2 * 1024 * 1024) return false
    fun byte(i: Int) = b[i].toInt() and 255
    if (byte(0) != 255 || byte(1) != 216 || byte(b.size - 2) != 255 || byte(b.size - 1) != 217) return false
    var i = 2
    while (i < b.size - 1) {
        if (byte(i++) != 255) return false
        while (i < b.size && byte(i) == 255) i++
        if (i >= b.size) return false
        val marker = byte(i++)
        if (marker == 218 || marker == 217 || i + 2 > b.size) return false
        val length = byte(i) * 256 + byte(i + 1)
        if (length < 2 || i + length > b.size) return false
        if (marker in 192..207 && marker !in listOf(196, 200, 204)) {
            if (length < 8) return false
            val h = byte(i + 3) * 256 + byte(i + 4)
            val w = byte(i + 5) * 256 + byte(i + 6)
            return w in 1..720 && w == h
        }
        i += length
    }
    return false
}

const val METADATA_EDIT_MAX_BYTES = 4 * 1024 * 1024
fun metadataVideoId(id: String) = id.matches(videoId)

@Serializable
data class MetadataMutation(
    val kind: String,
    val id: String,
    val base: MirrorTrack? = null,
    val value: MirrorTrack? = null,
    val baseHash: String? = null,
    val jpeg: String? = null,
    val edits: List<MetadataMutation>? = null,
) {
    fun valid(): Boolean = metadataVideoId(id) && when (kind) {
        "tags" -> (base?.valid() ?: true) && (value?.let { it.valid() && it.title.isNotBlank() } ?: true) && jpeg == null && baseHash == null && edits == null
        "artwork" -> base == null && value == null && edits == null && (baseHash?.matches(revisionId) ?: true) && (jpeg?.let(::validMirrorJpeg) ?: true)
        "batch" -> base == null && value == null && baseHash == null && jpeg == null &&
            edits != null && edits.size in 1..100 && edits.first().id == id &&
            edits.map { it.id }.distinct().size == edits.size && edits.all { it.kind == "tags" && it.valid() }
        else -> false
    }
}
@Serializable
data class PendingMetadataEdit(val source: String, val request: String, val mutation: MetadataMutation, val status: String = "queued",
    // Local queue only. Desktop clients continue to receive one v1 mutation per request.
    val followUp: MetadataMutation? = null,
) {
    fun afterAck(result: String, nextRequest: String): PendingMetadataEdit =
        if (result == "applied" && followUp != null) PendingMetadataEdit(source, nextRequest, followUp)
        else copy(status = result)
}
fun encodeMetadataMutation(mutation: MetadataMutation) = mirrorJson.encodeToString(MetadataMutation.serializer(), mutation)
fun encodePendingMetadataEdit(edit: PendingMetadataEdit) = mirrorJson.encodeToString(PendingMetadataEdit.serializer(), edit)
fun parsePendingMetadataEdit(raw: String?): PendingMetadataEdit? =
    raw?.takeIf { it.length <= METADATA_EDIT_MAX_BYTES }?.let {
        runCatching { mirrorJson.decodeFromString<PendingMetadataEdit>(it).takeIf { e ->
            e.source.isNotBlank() && e.source.length <= 128 && e.request.matches(Regex("[A-Za-z0-9_-]{1,64}")) &&
                e.status in listOf("queued", "applied", "conflict", "denied", "invalid", "error") && e.mutation.valid() &&
                (e.followUp == null || (e.mutation.kind == "tags" && e.followUp.kind == "artwork" &&
                    e.followUp.id == e.mutation.id && e.followUp.jpeg != null && e.followUp.valid()))
        } }.getOrNull()
    }
