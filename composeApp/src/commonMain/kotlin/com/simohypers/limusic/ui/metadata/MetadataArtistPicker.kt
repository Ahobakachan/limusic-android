package com.simohypers.limusic.ui.metadata

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.foundation.shape.CircleShape
import com.simohypers.limusic.domain.data.model.metadata.MirrorCredit
import com.simohypers.limusic.domain.data.model.metadata.metadataChannelId
import com.simohypers.limusic.domain.data.model.searchResult.artists.ArtistsResult
import com.simohypers.limusic.domain.repository.SearchRepository
import com.simohypers.limusic.domain.utils.Resource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.withTimeoutOrNull
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Search real YT Music artist results. Bind only the explicitly selected channel, never a guess. */
@Composable
fun MetadataArtistPicker(query: String, onDismiss: () -> Unit, onSelect: (MirrorCredit) -> Unit) {
    val repository = koinInject<SearchRepository>()
    var text by remember(query) { mutableStateOf(query) }
    var results by remember { mutableStateOf<List<ArtistsResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(text, attempt) {
        results = emptyList(); failed = false; searched = false
        val term = text.trim()
        if (term.isEmpty()) { loading = false; return@LaunchedEffect }
        loading = true
        delay(300)
        try {
            val result = withTimeoutOrNull(20_000) { repository.getSearchDataArtist(term).lastOrNull() }
            if (result is Resource.Success) {
                results = result.data.orEmpty().filter { metadataChannelId(it.browseId) != null && it.artist.isNotBlank() }
                    .distinctBy { it.browseId }.take(20)
                searched = true
            } else failed = true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.metadata_edit_artist_find)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(Res.string.metadata_edit_artists)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    failed -> {
                        Text(stringResource(Res.string.metadata_edit_artist_error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { attempt++ }) { Text(stringResource(Res.string.metadata_edit_retry)) }
                    }
                    searched && results.isEmpty() -> Text(stringResource(Res.string.metadata_edit_artist_empty))
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(results, key = { it.browseId }) { result ->
                        Row(Modifier.fillMaxWidth().clickable { onSelect(MirrorCredit(result.artist, result.browseId)) }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = result.thumbnails.lastOrNull()?.url, contentDescription = null,
                                contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(result.artist, style = MaterialTheme.typography.bodyLarge)
                                if (result.category.isNotBlank()) Text(result.category, style = MaterialTheme.typography.bodySmall)
                                Text(result.browseId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
}
