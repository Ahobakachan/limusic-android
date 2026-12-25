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
import com.simohypers.limusic.domain.repository.SearchRepository
import com.simohypers.limusic.domain.utils.Resource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.lastOrNull
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private data class CoverCandidate(val url: String, val title: String)

@Composable
fun MetadataCatalogCoverPicker(query: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val repository = koinInject<SearchRepository>()
    var text by remember { mutableStateOf(query) }
    var results by remember { mutableStateOf<List<CoverCandidate>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(text) {
        results = emptyList(); failed = false
        val term = text.trim()
        if (term.isEmpty()) { loading = false; return@LaunchedEffect }
        loading = true
        delay(300)
        try {
            coroutineScope {
                val albums = async { withTimeoutOrNull(20_000) { repository.getSearchDataAlbum(term).lastOrNull() } }
                val songs = async { withTimeoutOrNull(20_000) { repository.getSearchDataSong(term).lastOrNull() } }
                val a = albums.await()
                val b = songs.await()
                val albumCovers = if (a is Resource.Success) a.data.orEmpty().mapNotNull { item ->
                    item.thumbnails.lastOrNull()?.url?.let { CoverCandidate(it, item.title) }
                } else emptyList()
                val songCovers = if (b is Resource.Success) b.data.orEmpty().mapNotNull { item ->
                    item.thumbnails?.lastOrNull()?.url?.let { CoverCandidate(it, item.title.orEmpty()) }
                } else emptyList()
                results = (albumCovers + songCovers).distinctBy { it.url }.take(40)
                failed = a !is Resource.Success && b !is Resource.Success
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.metadata_cover_yt)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(Res.string.metadata_cover_search)) },
                    singleLine = true, enabled = !downloading, modifier = Modifier.fillMaxWidth())
                if (loading || downloading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(Res.string.metadata_cover_error), color = MaterialTheme.colorScheme.error)
                else if (!loading && results.isEmpty()) Text(stringResource(Res.string.metadata_cover_empty))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(results, key = { it.url }) { candidate ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !downloading) {
                            downloading = true; failed = false
                            scope.launch {
                                try {
                                    val jpeg = downloadMetadataCover(candidate.url)
                                    if (jpeg == null) failed = true else onSelect(jpeg)
                                } finally { downloading = false }
                            }
                        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(candidate.url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(70.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(candidate.title, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
}

internal expect suspend fun downloadMetadataCover(url: String): String?

@Composable
expect fun MetadataGoogleCoverPicker(query: String, onDismiss: () -> Unit, onSelect: (String) -> Unit)
