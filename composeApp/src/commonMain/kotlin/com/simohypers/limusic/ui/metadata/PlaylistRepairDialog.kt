package com.simohypers.limusic.ui.metadata

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.simohypers.limusic.domain.data.model.browse.album.Track
import com.simohypers.limusic.domain.data.model.metadata.metadataVideoId
import com.simohypers.limusic.domain.repository.SearchRepository
import com.simohypers.limusic.domain.utils.Resource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.lastOrNull
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private data class Replacement(val id: String, val title: String, val artist: String, val duration: String?, val cover: String?)

@Composable
fun PlaylistRepairDialog(original: Track, playlistIds: Set<String>, onDismiss: () -> Unit, onReplace: (String) -> Unit) {
    val repository = koinInject<SearchRepository>()
    var text by remember(original) { mutableStateOf(original.title + " " + original.artists.orEmpty().joinToString(" ") { it.name }) }
    var results by remember { mutableStateOf<List<Replacement>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        results = emptyList(); selected = null; failed = false
        if (text.isBlank()) { loading = false; return@LaunchedEffect }
        loading = true
        delay(400)
        try {
            coroutineScope {
                val songs = async { withTimeoutOrNull(20_000) { repository.getSearchDataSong(text.trim()).lastOrNull() } }
                val videos = async { withTimeoutOrNull(20_000) { repository.getSearchDataVideo(text.trim()).lastOrNull() } }
                val a = songs.await()
                val b = videos.await()
                val songRows = if (a is Resource.Success) a.data.orEmpty().map {
                    Replacement(it.videoId, it.title.orEmpty(), it.artists.orEmpty().joinToString(", ") { artist -> artist.name }, it.duration, it.thumbnails?.lastOrNull()?.url)
                } else emptyList()
                val videoRows = if (b is Resource.Success) b.data.orEmpty().map {
                    Replacement(it.videoId, it.title, it.artists.orEmpty().joinToString(", ") { artist -> artist.name }, it.duration, it.thumbnails?.lastOrNull()?.url)
                } else emptyList()
                results = (songRows + videoRows).filter { metadataVideoId(it.id) && it.id != original.videoId }
                    .distinctBy { it.id }.take(50)
                failed = a !is Resource.Success && b !is Resource.Success
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plus_repair_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.plus_repair_original, original.title, original.duration.orEmpty()), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(Res.string.plus_repair_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(Res.string.search)) })
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(Res.string.metadata_edit_error), color = MaterialTheme.colorScheme.error)
                else if (!loading && results.isEmpty()) Text(stringResource(Res.string.plus_repair_empty))
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(results, key = { it.id }) { row ->
                        val duplicate = row.id in playlistIds
                        Row(Modifier.fillMaxWidth().clickable(enabled = !duplicate) { selected = row.id }.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(row.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(row.title, maxLines = 2)
                                Text(listOf(row.artist, row.duration.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                if (duplicate) Text(stringResource(Res.string.plus_repair_duplicate), style = MaterialTheme.typography.labelSmall)
                            }
                            RadioButton(selected = selected == row.id, onClick = null, enabled = !duplicate)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = selected != null, onClick = { selected?.let(onReplace) }) { Text(stringResource(Res.string.plus_repair_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
