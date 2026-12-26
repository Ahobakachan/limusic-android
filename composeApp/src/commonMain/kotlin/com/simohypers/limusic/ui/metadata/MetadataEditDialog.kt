package com.simohypers.limusic.ui.metadata

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlin.io.encoding.Base64
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simohypers.limusic.domain.data.model.metadata.*
import com.simohypers.limusic.domain.manager.DataStoreManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import okio.ByteString.Companion.encodeUtf8
import kotlin.random.Random

data class MetadataEditSeed(val id: String, val original: MirrorTrack)

@Composable
fun MetadataEditDialog(seed: MetadataEditSeed, store: DataStoreManager, onDismiss: () -> Unit) {
    val mirror = LocalMetadataMirror.current
    val source by store.getString(METADATA_SOURCE).collectAsStateWithLifecycle(initialValue = null)
    val raw by store.metadataPendingEdit.collectAsStateWithLifecycle(initialValue = null)
    val pending = remember(raw) { parsePendingMetadataEdit(raw) }
    // Capture only a verified snapshot for the selected PC, not an empty CompositionLocal
    // placeholder. If the first sync finishes while the dialog is open, rebase untouched fields
    // without replacing anything the user already typed. Freeze subsequent revisions for CAS.
    val first = remember(seed) { mirror.takeIf { metadataSelectedSource(source) && it.source == source && it.revision.isNotBlank() } }
    var baseline by remember(seed) { mutableStateOf(first) }
    var initial by remember(seed) { mutableStateOf(first?.tracks?.get(seed.id) ?: seed.original) }
    var title by remember(seed) { mutableStateOf(initial.title) }
    var credits by remember(seed) { mutableStateOf(initial.editableCredits()) }
    var bindingIndex by remember(seed) { mutableStateOf<Int?>(null) }
    var album by remember(seed) { mutableStateOf(initial.album.orEmpty()) }
    var year by remember(seed) { mutableStateOf(initial.year.orEmpty()) }
    var lyrics by remember(seed) { mutableStateOf(initial.lyrics.orEmpty()) }
    LaunchedEffect(seed, source, mirror.source, mirror.revision) {
        if (baseline == null && metadataSelectedSource(source) && mirror.source == source && mirror.revision.isNotBlank()) {
            val latest = mirror.tracks[seed.id] ?: seed.original
            title = rebaseMetadataText(initial.title, title, latest.title)
            if (credits == initial.editableCredits() && bindingIndex == null) credits = latest.editableCredits()
            album = rebaseMetadataText(initial.album.orEmpty(), album, latest.album.orEmpty())
            year = rebaseMetadataText(initial.year.orEmpty(), year, latest.year.orEmpty())
            lyrics = rebaseMetadataText(initial.lyrics.orEmpty(), lyrics, latest.lyrics.orEmpty())
            initial = latest
            baseline = mirror
        }
    }
    val base = baseline?.tracks?.get(seed.id)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var selectedCover by remember { mutableStateOf<String?>(null) }
    var coverMode by remember { mutableStateOf<String?>(null) }
    val ready = metadataSelectedSource(source) && (baseline == null || baseline?.source == source) &&
        (pending == null || pending.status == "applied")
    val scope = rememberCoroutineScope()
    val baseHash = remember(seed, baseline) { baseline?.covers?.get(seed.id)?.encodeUtf8()?.sha256()?.hex() }
    fun queue(mutation: MetadataMutation, followUp: MetadataMutation? = null) {
        val target = source
        if (!ready || busy || target == null || !mutation.valid() || followUp?.valid() == false) { error = true; return }
        busy = true; error = false
        scope.launch {
            try {
                val current = store.metadataPendingEdit.firstValue()
                val old = parsePendingMetadataEdit(current)
                if (store.getString(METADATA_SOURCE).firstValue() != target || (old != null && old.status != "applied")) {
                    error = true
                } else {
                    // With no baseline, null means "only if PC still has no custom override".
                    // The PC never treats an unavailable snapshot as permission to overwrite.
                    val edit = PendingMetadataEdit(target, Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16), mutation, followUp = followUp)
                    val encoded = encodePendingMetadataEdit(edit)
                    if (encoded.encodeToByteArray().size <= METADATA_EDIT_MAX_BYTES &&
                        store.compareMetadataPendingEdit(current, encoded)) onDismiss() else error = true
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    val picker = rememberMetadataCoverPicker { jpeg -> if (jpeg == null) error = true else { selectedCover = jpeg; error = false } }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(Res.string.metadata_edit_title)) },
        text = {
            Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(when {
                    !metadataSelectedSource(source) -> Res.string.metadata_edit_no_source
                    pending != null && pending?.status != "applied" -> Res.string.metadata_edit_pending
                    baseline != null && baseline?.source != source -> Res.string.metadata_edit_changed_source
                    baseline == null -> Res.string.metadata_edit_no_baseline
                    else -> Res.string.metadata_edit_hint
                }))
                if (!ready || baseline == null) {
                    TextButton(enabled = !busy, onClick = {
                        scope.launch {
                            if (!metadataSelectedSource(store.getString(METADATA_SOURCE).firstValue()))
                                store.putString(METADATA_SOURCE, METADATA_AUTO_SOURCE)
                            store.putString(METADATA_REFRESH, Random.nextLong().toString())
                        }
                    }) { Text(stringResource(Res.string.metadata_sync_refresh)) }
                }
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(Res.string.metadata_edit_track)) }, singleLine = true, enabled = !busy)
                Text(stringResource(Res.string.metadata_edit_artists), style = MaterialTheme.typography.labelLarge)
                credits.forEachIndexed { index, credit ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        OutlinedTextField(
                            credit.text, { value ->
                                credits = credits.mapIndexed { i, c -> if (i == index) c.copy(text = value, id = c.id.takeIf { value == c.text }) else c }
                            },
                            label = { Text(stringResource(Res.string.metadata_edit_artist_number, index + 1)) },
                            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(if (credit.id != null) Res.string.metadata_edit_artist_bound else Res.string.metadata_edit_artist_unbound),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (credits.size > 1) {
                            Row {
                                for (delta in listOf(-1, 1)) {
                                    val to = index + delta
                                    TextButton(enabled = !busy && to in credits.indices, onClick = {
                                        credits = credits.toMutableList().apply { add(to, removeAt(index)) }
                                    }) {
                                        Text(stringResource(if (delta < 0) Res.string.move_up else Res.string.move_down))
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = !busy && credit.text.isNotBlank(), onClick = { bindingIndex = index }) {
                                Text(stringResource(Res.string.metadata_edit_artist_find))
                            }
                            if (credit.id != null) TextButton(enabled = !busy, onClick = {
                                credits = credits.mapIndexed { i, c -> if (i == index) c.copy(id = null) else c }
                            }) { Text(stringResource(Res.string.metadata_edit_artist_unlink)) }
                            if (credits.size > 1) TextButton(enabled = !busy, onClick = {
                                credits = credits.filterIndexed { i, _ -> i != index }
                            }) { Text(stringResource(Res.string.metadata_edit_artist_remove)) }
                        }
                    }
                }
                TextButton(enabled = !busy && credits.size < 30, onClick = { credits = credits + MirrorCredit("") }) {
                    Text(stringResource(Res.string.metadata_edit_artist_add))
                }
                OutlinedTextField(album, { album = it }, label = { Text(stringResource(Res.string.metadata_edit_album)) }, singleLine = true, enabled = !busy)
                OutlinedTextField(year, { year = it }, label = { Text(stringResource(Res.string.metadata_edit_year)) }, singleLine = true, enabled = !busy, isError = year.isNotEmpty() && !year.matches(Regex("[0-9]{4}")))
                OutlinedTextField(lyrics, { lyrics = it }, label = { Text(stringResource(Res.string.metadata_edit_lyrics)) }, minLines = 2, maxLines = 5, enabled = !busy)
                TextButton(enabled = ready && !busy && base != null, onClick = { queue(MetadataMutation("tags",seed.id,base = base)) }) { Text(stringResource(Res.string.metadata_edit_reset)) }
                HorizontalDivider()
                TextButton(enabled = !busy, onClick = picker) { Text(stringResource(Res.string.metadata_edit_choose_cover)) }
                TextButton(enabled = !busy, onClick = { coverMode = "yt" }) { Text(stringResource(Res.string.metadata_cover_yt)) }
                TextButton(enabled = !busy, onClick = { coverMode = "google" }) { Text(stringResource(Res.string.metadata_cover_google)) }
                if (selectedCover != null) {
                    val bytes = remember(selectedCover) { selectedCover?.let { runCatching { Base64.decode(it) }.getOrNull() } }
                    AsyncImage(bytes, contentDescription = stringResource(Res.string.metadata_edit_choose_cover),
                        contentScale = ContentScale.Crop, modifier = Modifier.size(120.dp))

                    TextButton(enabled = ready && !busy, onClick = { queue(MetadataMutation("artwork",seed.id,baseHash=baseHash,jpeg=selectedCover)) }) { Text(stringResource(Res.string.metadata_edit_send_cover)) }
                }
                TextButton(enabled = ready && !busy && baseHash != null, onClick = { queue(MetadataMutation("artwork",seed.id,baseHash=baseHash)) }) { Text(stringResource(Res.string.metadata_edit_remove_cover)) }
                if (error) Text(stringResource(Res.string.metadata_edit_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = ready && !busy && title.isNotBlank() && year.matches(Regex("(?:[0-9]{4})?")), onClick = {
                val normalized = normalizedMetadataCredits(credits)
                val unchanged = credits == initial.editableCredits()
                val value = initial.copy(title=title,
                    artists=if (unchanged) initial.artists else normalized.joinToString(" & ") { it.text },
                    artistId=initial.artistId.takeIf { unchanged },
                    artistCredits=if (unchanged) initial.artistCredits else normalized,
                    album=if (album == initial.album.orEmpty()) initial.album else album,
                    year=if (year == initial.year.orEmpty()) initial.year else year,
                    lyrics=if (lyrics == initial.lyrics.orEmpty()) initial.lyrics else lyrics)
                val cover = selectedCover?.let { MetadataMutation("artwork", seed.id, baseHash = baseHash, jpeg = it) }
                if (cover != null && value == initial) queue(cover)
                else queue(MetadataMutation("tags", seed.id, base, value), cover)
            }) { Text(stringResource(Res.string.metadata_edit_send)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
    val coverQuery = listOf(title, credits.joinToString(" ") { it.text }, album).filter { it.isNotBlank() }.joinToString(" ")
    if (coverMode == "yt") MetadataCatalogCoverPicker(coverQuery, { coverMode = null }) {
        selectedCover = it; error = false; coverMode = null
    }
    if (coverMode == "google") MetadataGoogleCoverPicker(coverQuery, { coverMode = null }) {
        selectedCover = it; error = false; coverMode = null
    }
    bindingIndex?.let { index ->
        credits.getOrNull(index)?.let { credit ->
            MetadataArtistPicker(query = credit.text, onDismiss = { bindingIndex = null }) { selected ->
                credits = credits.mapIndexed { i, c -> if (i == index) selected else c }
                bindingIndex = null
            }
        }
    }
}

@Composable
expect fun rememberMetadataCoverPicker(onResult: (String?) -> Unit): () -> Unit
private suspend fun <T> kotlinx.coroutines.flow.Flow<T>.firstValue(): T = first()
