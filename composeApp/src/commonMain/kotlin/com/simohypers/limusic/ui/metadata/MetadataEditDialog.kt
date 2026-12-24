package com.simohypers.limusic.ui.metadata

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    // Hold the exact baseline while editing, even if a new snapshot arrives.
    val baseline = remember(seed) { mirror }
    val base = remember(seed) { baseline.tracks[seed.id] }
    val initial = base ?: seed.original
    var title by remember(seed) { mutableStateOf(initial.title) }
    var artists by remember(seed) { mutableStateOf(initial.artists) }
    var album by remember(seed) { mutableStateOf(initial.album.orEmpty()) }
    var year by remember(seed) { mutableStateOf(initial.year.orEmpty()) }
    var lyrics by remember(seed) { mutableStateOf(initial.lyrics.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var selectedCover by remember { mutableStateOf<String?>(null) }
    val ready = !source.isNullOrBlank() && baseline.source == source && baseline.revision.isNotBlank() &&
        (pending == null || pending.status == "applied")
    val scope = rememberCoroutineScope()
    val baseHash = remember(seed) { baseline.covers[seed.id]?.encodeUtf8()?.sha256()?.hex() }
    fun queue(mutation: MetadataMutation) {
        if (!ready || busy || !mutation.valid()) { error = true; return }
        busy = true; error = false
        scope.launch {
            try {
                val current = store.metadataPendingEdit.firstValue()
                val old = parsePendingMetadataEdit(current)
                if (store.getString(METADATA_SOURCE).firstValue() != baseline.source || (old != null && old.status != "applied")) {
                    error = true
                } else {
                    val edit = PendingMetadataEdit(baseline.source, Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16), mutation)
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
                Text(stringResource(if (ready) Res.string.metadata_edit_hint else Res.string.metadata_edit_not_ready))
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(Res.string.metadata_edit_track)) }, singleLine = true, enabled = ready && !busy)
                OutlinedTextField(artists, { artists = it }, label = { Text(stringResource(Res.string.metadata_edit_artists)) }, singleLine = true, enabled = ready && !busy)
                OutlinedTextField(album, { album = it }, label = { Text(stringResource(Res.string.metadata_edit_album)) }, singleLine = true, enabled = ready && !busy)
                OutlinedTextField(year, { year = it }, label = { Text(stringResource(Res.string.metadata_edit_year)) }, singleLine = true, enabled = ready && !busy, isError = year.isNotEmpty() && !year.matches(Regex("[0-9]{4}")))
                OutlinedTextField(lyrics, { lyrics = it }, label = { Text(stringResource(Res.string.metadata_edit_lyrics)) }, minLines = 2, maxLines = 5, enabled = ready && !busy)
                TextButton(enabled = ready && !busy && base != null, onClick = { queue(MetadataMutation("tags",seed.id,base = base)) }) { Text(stringResource(Res.string.metadata_edit_reset)) }
                HorizontalDivider()
                TextButton(enabled = ready && !busy, onClick = picker) { Text(stringResource(Res.string.metadata_edit_choose_cover)) }
                if (selectedCover != null) {
                    TextButton(enabled = ready && !busy, onClick = { queue(MetadataMutation("artwork",seed.id,baseHash=baseHash,jpeg=selectedCover)) }) { Text(stringResource(Res.string.metadata_edit_send_cover)) }
                }
                TextButton(enabled = ready && !busy && baseHash != null, onClick = { queue(MetadataMutation("artwork",seed.id,baseHash=baseHash)) }) { Text(stringResource(Res.string.metadata_edit_remove_cover)) }
                if (error) Text(stringResource(Res.string.metadata_edit_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = ready && !busy && title.isNotBlank() && year.matches(Regex("(?:[0-9]{4})?")), onClick = {
                val value = initial.copy(title=title, artists=artists,
                    artistId=initial.artistId.takeIf { artists == initial.artists },
                    artistCredits=initial.artistCredits.takeIf { artists == initial.artists },
                    album=if (album == initial.album.orEmpty()) initial.album else album,
                    year=if (year == initial.year.orEmpty()) initial.year else year,
                    lyrics=if (lyrics == initial.lyrics.orEmpty()) initial.lyrics else lyrics)
                queue(MetadataMutation("tags", seed.id, base, value))
            }) { Text(stringResource(Res.string.metadata_edit_send)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
}

@Composable
expect fun rememberMetadataCoverPicker(onResult: (String?) -> Unit): () -> Unit
private suspend fun <T> kotlinx.coroutines.flow.Flow<T>.firstValue(): T = first()
