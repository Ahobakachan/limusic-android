package com.simohypers.limusic.ui.metadata

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simohypers.limusic.domain.data.model.browse.album.Track
import com.simohypers.limusic.domain.data.model.metadata.*
import com.simohypers.limusic.domain.manager.DataStoreManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.random.Random

/** A single compare-and-swap batch: no partial writes on a concurrent PC edit. */
@Composable
fun BatchMetadataEditDialog(tracks: List<Track>, onDismiss: () -> Unit, store: DataStoreManager = koinInject()) {
    val source by store.getString(METADATA_SOURCE).collectAsStateWithLifecycle(initialValue = null)
    val raw by store.metadataPendingEdit.collectAsStateWithLifecycle(initialValue = null)
    val pending = remember(raw) { parsePendingMetadataEdit(raw) }
    val mirror = LocalMetadataMirror.current
    var baseline by remember(tracks) { mutableStateOf<MirrorDisplay?>(null) }
    LaunchedEffect(source, mirror.source, mirror.revision) {
        if (baseline == null && metadataSelectedSource(source) && mirror.source == source && mirror.revision.isNotBlank())
            baseline = mirror
    }
    var setArtist by remember { mutableStateOf(false) }
    var setAlbum by remember { mutableStateOf(false) }
    var setYear by remember { mutableStateOf(false) }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = baseline != null && source == baseline?.source && (pending == null || pending.status == "applied")
    val valid = (setArtist || setAlbum || setYear) && (!setArtist || artist.isNotBlank()) &&
        (!setYear || year.matches(Regex("(?:[0-9]{4})?")))
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(Res.string.metadata_batch_title)) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.metadata_batch_hint, tracks.size))
                if (!ready) Text(stringResource(if (pending != null && pending.status != "applied") Res.string.metadata_edit_pending else Res.string.metadata_edit_no_baseline))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(setArtist, { setArtist = it }, enabled = !busy)
                    Text(stringResource(Res.string.metadata_batch_artist))
                }
                if (setArtist) OutlinedTextField(artist, { artist = it }, singleLine = true, enabled = !busy,
                    label = { Text(stringResource(Res.string.metadata_edit_artists)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(setAlbum, { setAlbum = it }, enabled = !busy)
                    Text(stringResource(Res.string.metadata_batch_album))
                }
                if (setAlbum) OutlinedTextField(album, { album = it }, singleLine = true, enabled = !busy,
                    label = { Text(stringResource(Res.string.metadata_edit_album)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(setYear, { setYear = it }, enabled = !busy)
                    Text(stringResource(Res.string.metadata_batch_year))
                }
                if (setYear) OutlinedTextField(year, { year = it }, singleLine = true, enabled = !busy,
                    label = { Text(stringResource(Res.string.metadata_edit_year)) })
                if (error) Text(stringResource(Res.string.metadata_edit_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = ready && valid && !busy, onClick = {
                val snapshot = baseline ?: return@TextButton
                val edits = tracks.distinctBy { it.videoId }.map { track ->
                    val base = snapshot.tracks[track.videoId]
                    val original = base ?: MirrorTrack(title = track.title,
                        artists = track.artists.orEmpty().joinToString(", ") { it.name },
                        artistCredits = track.artists.orEmpty().filter { it.name.isNotBlank() }.take(30)
                            .map { MirrorCredit(it.name, metadataChannelId(it.id)) }.takeIf { it.isNotEmpty() },
                        album = track.album?.name, year = track.year?.takeIf { it.matches(Regex("[0-9]{4}")) })
                    val value = original.copy(
                        artists = if (setArtist) artist.trim() else original.artists,
                        artistId = if (setArtist) null else original.artistId,
                        artistCredits = if (setArtist) listOf(MirrorCredit(artist.trim())) else original.artistCredits,
                        album = if (setAlbum) album.trim() else original.album,
                        year = if (setYear) year else original.year,
                    )
                    MetadataMutation("tags", track.videoId, base, value)
                }
                val mutation = MetadataMutation("batch", edits.firstOrNull()?.id.orEmpty(), edits = edits)
                if (!mutation.valid()) { error = true; return@TextButton }
                busy = true; error = false
                scope.launch {
                    try {
                        val current = store.metadataPendingEdit.first()
                        val old = parsePendingMetadataEdit(current)
                        val edit = PendingMetadataEdit(snapshot.source, Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16), mutation)
                        val encoded = encodePendingMetadataEdit(edit)
                        if (store.getString(METADATA_SOURCE).first() == snapshot.source &&
                            (old == null || old.status == "applied") && encoded.encodeToByteArray().size <= METADATA_EDIT_MAX_BYTES &&
                            store.compareMetadataPendingEdit(current, encoded)) onDismiss() else error = true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(Res.string.metadata_edit_send)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
}
