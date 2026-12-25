package com.simohypers.limusic.ui.screen.library

import androidx.compose.foundation.clickable
import com.simohypers.limusic.domain.data.model.browse.album.Track
import com.simohypers.limusic.viewModel.trackIds
import limusic.composeapp.generated.resources.library_downloads
import limusic.composeapp.generated.resources.youtube_liked_music
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

import com.simohypers.limusic.ui.metadata.LocalMetadataMirror
import com.simohypers.limusic.domain.data.model.metadata.displayArtists
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.simohypers.limusic.common.LibraryChipType
import com.simohypers.limusic.domain.data.entities.AlbumEntity
import com.simohypers.limusic.domain.data.entities.ArtistEntity
import com.simohypers.limusic.domain.data.entities.LocalPlaylistEntity
import com.simohypers.limusic.domain.data.entities.PlaylistEntity
import com.simohypers.limusic.domain.data.entities.PodcastsEntity
import com.simohypers.limusic.domain.data.model.searchResult.albums.AlbumsResult
import com.simohypers.limusic.domain.data.model.searchResult.artists.ArtistsResult
import com.simohypers.limusic.domain.data.model.searchResult.playlists.PlaylistsResult
import com.simohypers.limusic.domain.data.type.ArtistType
import com.simohypers.limusic.domain.data.type.PlaylistType
import com.simohypers.limusic.domain.utils.LocalResource
import com.simohypers.limusic.extension.copy
import com.simohypers.limusic.ui.component.ArtistFullWidthItems
import com.simohypers.limusic.ui.component.CenterLoadingBox
import com.simohypers.limusic.ui.component.Chip
import com.simohypers.limusic.ui.component.CollectionSearchRow
import com.simohypers.limusic.ui.component.LibrarySectionHeader
import com.simohypers.limusic.ui.component.PlaylistFullWidthItems
import com.simohypers.limusic.ui.component.SongFullWidthItems
import com.simohypers.limusic.ui.component.openLibraryItem
import com.simohypers.limusic.ui.icon.Album
import com.simohypers.limusic.ui.icon.GridView
import com.simohypers.limusic.ui.icon.LibraryMusic
import com.simohypers.limusic.ui.icon.LimusicIcons
import com.simohypers.limusic.ui.icon.PeopleAlt
import com.simohypers.limusic.ui.icon.QueueMusic
import com.simohypers.limusic.ui.navigation.destination.list.ArtistDestination
import com.simohypers.limusic.viewModel.LibraryViewModel
import com.simohypers.limusic.viewModel.SharedViewModel
import limusic.composeapp.generated.resources.Res
import limusic.composeapp.generated.resources.albums
import limusic.composeapp.generated.resources.all
import limusic.composeapp.generated.resources.artists
import limusic.composeapp.generated.resources.no_results_found
import limusic.composeapp.generated.resources.playlists
import limusic.composeapp.generated.resources.songs
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

enum class LibrarySearchFilter(
    val label: StringResource,
    val icon: ImageVector,
) {
    ALL(Res.string.all, LimusicIcons.GridView),
    PLAYLISTS(Res.string.playlists, LimusicIcons.QueueMusic),
    ALBUMS(Res.string.albums, LimusicIcons.Album),
    ARTISTS(Res.string.artists, LimusicIcons.PeopleAlt),
    SONGS(Res.string.songs, LimusicIcons.LibraryMusic),
    ;

    fun shows(kind: LibrarySearchFilter) = this == ALL || this == kind
}

private const val ALL_PREVIEW = 5

private data class SearchState(
    val filter: LibrarySearchFilter,
    val loading: Boolean,
    val hasResults: Boolean,
)

/**
 * Library search: songs, artists, playlists and albums of the library, narrowed by name as you type.
 * [viewModel] is the Library page's own, so the lists it already loaded are searched without
 * fetching them again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySearchScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: LibraryViewModel,
    initialFilter: String? = null,
    sharedViewModel: SharedViewModel = koinInject(),
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable(initialFilter) {
        mutableStateOf(initialFilter?.let { LibraryChipType.fromStringValue(it) }?.toSearchFilter() ?: LibrarySearchFilter.ALL)
    }

    val loggedIn by viewModel.youtubeLoggedIn.collectAsStateWithLifecycle(initialValue = false)
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val yourLocalPlaylist by viewModel.yourLocalPlaylist.collectAsStateWithLifecycle()
    val youTubePlaylist by viewModel.youTubePlaylist.collectAsStateWithLifecycle()
    val savedPlaylists by viewModel.savedPlaylists.collectAsStateWithLifecycle()
    val favoritePodcasts by viewModel.favoritePodcasts.collectAsStateWithLifecycle()
    val createdPlaylists by sharedViewModel.createdPlaylists.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedPlaylist.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadAllLibraryData()
        if (downloaded.data == null) viewModel.getDownloadedPlaylist()
    }

    // Keyboards add a space after a picked suggestion.
    val query = searchQuery.trim()
    val customTags = LocalMetadataMirror.current.tracks
    val wantsSongs = query.isNotEmpty() && selectedFilter.shows(LibrarySearchFilter.SONGS)
    val likedTitle = stringResource(Res.string.youtube_liked_music)
    val lists = remember(loggedIn, yourLocalPlaylist, youTubePlaylist, createdPlaylists, savedPlaylists, downloaded, likedTitle) {
        buildList<PlaylistType> {
            addAll(libraryPlaylists(loggedIn, yourLocalPlaylist.data.orEmpty(), youTubePlaylist.data.orEmpty(), createdPlaylists, savedPlaylists))
            addAll(downloaded.data.orEmpty().filter { it is LocalPlaylistEntity || it is PlaylistEntity })
            if (loggedIn) add(PlaylistEntity(id = "LM", title = likedTitle))
        }.distinctBy { it.searchKey() }
    }
    // A search session owns its index. Typing more characters never restarts the network walk.
    var indexed by remember(loggedIn, lists) { mutableStateOf<Map<PlaylistType, List<Track>>>(emptyMap()) }
    var downloads by remember(loggedIn) { mutableStateOf<List<Track>>(emptyList()) }
    LaunchedEffect(wantsSongs, lists, loggedIn) {
        if (!wantsSongs) return@LaunchedEffect
        delay(300)
        downloads = readSource { viewModel.searchDownloads() }.orEmpty()
        for (list in lists) {
            if (list in indexed) continue
            val remote = if (loggedIn && list !is LocalPlaylistEntity) {
                readSource { viewModel.searchPlaylistTracks(list.playlistBrowseId().removePrefix("VL")) }
            } else null
            val tracks = remote ?: readSource { viewModel.cachedSearchTracks(list.trackIds()) }.orEmpty()
            indexed = indexed + (list to tracks.distinctBy { it.videoId })
        }
    }
    val libraryIds = remember(songs) { songs.data.orEmpty().mapTo(hashSetOf()) { it.videoId } }
    val downloadIds = remember(downloads) { downloads.mapTo(hashSetOf()) { it.videoId } }
    val sources = remember(indexed) {
        indexed.flatMap { (list, tracks) -> tracks.map { it.videoId to list } }.groupBy({ it.first }, { it.second })
    }
    val catalog = remember(songs, indexed, downloads, wantsSongs) {
        buildList<Track> {
            addAll(songs.data.orEmpty())
            if (wantsSongs) {
                addAll(downloads)
                indexed.values.forEach { addAll(it) }
            }
        }.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    }
    // Keyed on songs too: a walk cut short by a page the Songs tab still had on its way picks up again.
    LaunchedEffect(wantsSongs, songs) { if (wantsSongs) viewModel.loadAllSongs() }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        CollectionSearchRow(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onClose = { navController.popBackStack() },
            // ✕ empties the box; on an empty box it leaves, like back.
            onClear = { if (searchQuery.isEmpty()) navController.popBackStack() else searchQuery = "" },
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )

        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 15.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LibrarySearchFilter.entries.forEach { filter ->
                Chip(
                    isAnimated = false,
                    isSelected = selectedFilter == filter,
                    text = stringResource(filter.label),
                    icon = filter.icon,
                ) { selectedFilter = filter }
            }
        }

        val foundSongs =
            remember(catalog, query, customTags) {
                catalog.filter { track ->
                    val custom = customTags[track.videoId]
                    custom?.title?.contains(query, ignoreCase = true) == true ||
                        custom?.displayArtists()?.contains(query, ignoreCase = true) == true ||
                        custom?.album?.contains(query, ignoreCase = true) == true ||
                        track.title.contains(query, ignoreCase = true) ||
                        track.artists?.any { it.name.contains(query, ignoreCase = true) } == true ||
                        track.album?.name?.contains(query, ignoreCase = true) == true
                }
            }
        val foundArtists =
            remember(artists, subscriptions, query) {
                (artists.data.orEmpty() + subscriptions.data.orEmpty())
                    .distinctBy { it.channelId() }
                    .filter { it.artistName().contains(query, ignoreCase = true) }
            }
        val foundPlaylists =
            remember(yourLocalPlaylist, youTubePlaylist, createdPlaylists, savedPlaylists, favoritePodcasts, loggedIn, query) {
                val all =
                    libraryPlaylists(loggedIn, yourLocalPlaylist.data.orEmpty(), youTubePlaylist.data.orEmpty(), createdPlaylists, savedPlaylists) +
                        favoritePodcasts.data.orEmpty()
                all.distinctBy { it.playlistBrowseId() }.filter { it.playlistTitle().contains(query, ignoreCase = true) }
            }
        val foundAlbums =
            remember(albums, query) {
                albums.data.orEmpty().filter { it.playlistTitle().contains(query, ignoreCase = true) }
            }

        val filter = selectedFilter
        val hasResults =
            (filter.shows(LibrarySearchFilter.SONGS) && foundSongs.isNotEmpty()) ||
                (filter.shows(LibrarySearchFilter.ARTISTS) && foundArtists.isNotEmpty()) ||
                (filter.shows(LibrarySearchFilter.PLAYLISTS) && foundPlaylists.isNotEmpty()) ||
                (filter.shows(LibrarySearchFilter.ALBUMS) && foundAlbums.isNotEmpty())
        val loading = listOf(songs, albums, artists, yourLocalPlaylist).any { it is LocalResource.Loading }

        AnimatedContent(
            targetState = SearchState(filter, loading = loading && !hasResults, hasResults = hasResults),
            transitionSpec = { fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200)) },
            label = "LibrarySearchAnimation",
        ) { state ->
            when {
                state.loading -> CenterLoadingBox(modifier = Modifier.fillMaxSize())
                !state.hasResults -> CenteredNote(stringResource(Res.string.no_results_found), innerPadding)
                else -> {
                    // One per list: the outgoing and incoming lists are both on screen while they fade.
                    val listState = rememberLazyListState()
                    LaunchedEffect(query) { listState.scrollToItem(0) }
                    val headed = state.filter == LibrarySearchFilter.ALL
                    // Before anything is typed, All is a preview of each kind; a header opens the rest.
                    val cap = if (headed && query.isEmpty()) ALL_PREVIEW else Int.MAX_VALUE
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = innerPadding.copy(top = 0.dp),
                    ) {
                        if (state.filter.shows(LibrarySearchFilter.SONGS) && foundSongs.isNotEmpty()) {
                            if (headed) {
                                item(key = "header_songs") {
                                    SectionHeader(LibrarySearchFilter.SONGS, Modifier.animateItem()) {
                                        selectedFilter = LibrarySearchFilter.SONGS
                                    }
                                }
                            }
                            items(foundSongs.take(cap), key = { "song_${it.videoId}" }) { track ->
                                Column(Modifier.animateItem()) {
                                    SongFullWidthItems(
                                        modifier = Modifier,
                                        track = track,
                                        isPlaying = track.videoId == nowPlaying,
                                        onClickListener = { videoId -> viewModel.playSearchSong(videoId, foundSongs) },
                                    )
                                    if (query.isNotEmpty()) {
                                        val labels = buildList {
                                            if (track.videoId in libraryIds) add(if (loggedIn) stringResource(Res.string.songs) else likedTitle)
                                            if (track.videoId in downloadIds) add(stringResource(Res.string.library_downloads))
                                        }
                                        if (labels.isNotEmpty()) Text(labels.joinToString(" · "), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodySmall)
                                        sources[track.videoId].orEmpty().forEach { list ->
                                            Text(
                                                list.playlistTitle(),
                                                modifier = Modifier.clickable {
                                                    val before = navController.currentBackStackEntry
                                                    navController.openLibraryItem(list)
                                                    navController.currentBackStackEntry?.takeIf { it != before }
                                                        ?.savedStateHandle?.set("libraryTrack", track.videoId)
                                                }.padding(horizontal = 16.dp, vertical = 10.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.filter.shows(LibrarySearchFilter.ARTISTS) && foundArtists.isNotEmpty()) {
                            if (headed) {
                                item(key = "header_artists") {
                                    SectionHeader(LibrarySearchFilter.ARTISTS, Modifier.animateItem()) {
                                        selectedFilter = LibrarySearchFilter.ARTISTS
                                    }
                                }
                            }
                            items(foundArtists.take(cap), key = { "artist_${it.channelId()}" }) { artist ->
                                ArtistFullWidthItems(
                                    data = artist,
                                    subtitle = (artist as? ArtistsResult)?.category?.takeIf { it.isNotEmpty() },
                                    modifier = Modifier.animateItem(),
                                    onClickListener = {
                                        val id = artist.channelId()
                                        if (id.isNotEmpty()) navController.navigate(ArtistDestination(channelId = id))
                                    },
                                )
                            }
                        }

                        if (state.filter.shows(LibrarySearchFilter.PLAYLISTS) && foundPlaylists.isNotEmpty()) {
                            if (headed) {
                                item(key = "header_playlists") {
                                    SectionHeader(LibrarySearchFilter.PLAYLISTS, Modifier.animateItem()) {
                                        selectedFilter = LibrarySearchFilter.PLAYLISTS
                                    }
                                }
                            }
                            items(foundPlaylists.take(cap), key = { "playlist_${it.playlistBrowseId()}" }) { playlist ->
                                PlaylistFullWidthItems(
                                    data = playlist,
                                    modifier = Modifier.animateItem(),
                                    onClickListener = { navController.openLibraryItem(playlist) },
                                )
                            }
                        }

                        if (state.filter.shows(LibrarySearchFilter.ALBUMS) && foundAlbums.isNotEmpty()) {
                            if (headed) {
                                item(key = "header_albums") {
                                    SectionHeader(LibrarySearchFilter.ALBUMS, Modifier.animateItem()) {
                                        selectedFilter = LibrarySearchFilter.ALBUMS
                                    }
                                }
                            }
                            items(foundAlbums.take(cap), key = { "album_${it.playlistBrowseId()}" }) { album ->
                                PlaylistFullWidthItems(
                                    data = album,
                                    modifier = Modifier.animateItem(),
                                    onClickListener = { navController.openLibraryItem(album) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    kind: LibrarySearchFilter,
    modifier: Modifier,
    onMore: () -> Unit,
) {
    LibrarySectionHeader(
        icon = kind.icon,
        title = stringResource(kind.label),
        modifier = modifier.padding(top = 4.dp, bottom = 4.dp),
        onMore = onMore,
    )
}

@Composable
private fun CenteredNote(
    text: String,
    innerPadding: PaddingValues,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun PlaylistType.searchKey() =
    if (this is LocalPlaylistEntity) "local:$id" else "yt:" + playlistBrowseId().removePrefix("VL")

private suspend fun readSource(block: suspend () -> List<Track>?): List<Track>? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

private fun PlaylistType.playlistTitle(): String =
    when (this) {
        is LocalPlaylistEntity -> title
        is PlaylistsResult -> title
        is AlbumEntity -> title
        is PlaylistEntity -> title
        is PodcastsEntity -> title
        is AlbumsResult -> title
        else -> ""
    }

private fun PlaylistType.playlistBrowseId(): String =
    when (this) {
        is LocalPlaylistEntity -> id.toString()
        is PlaylistsResult -> browseId
        is AlbumEntity -> browseId
        is PlaylistEntity -> id
        is PodcastsEntity -> podcastId
        is AlbumsResult -> browseId
        else -> ""
    }

private fun ArtistType.artistName(): String =
    when (this) {
        is ArtistEntity -> name
        is ArtistsResult -> artist
        else -> ""
    }

// Podcasts are searched with the playlists. Downloads holds albums and playlists alike, so it opens
// on everything. shortcut: a download that isn't saved to the library isn't searched; add
// downloadedPlaylist to the playlists and albums if someone misses it.
private fun LibraryChipType.toSearchFilter(): LibrarySearchFilter =
    when (this) {
        LibraryChipType.YOUR_LIBRARY, LibraryChipType.DOWNLOADED_PLAYLIST -> LibrarySearchFilter.ALL
        LibraryChipType.LOCAL_PLAYLIST, LibraryChipType.FAVORITE_PODCAST -> LibrarySearchFilter.PLAYLISTS
        LibraryChipType.ALBUMS -> LibrarySearchFilter.ALBUMS
        LibraryChipType.ARTISTS -> LibrarySearchFilter.ARTISTS
        LibraryChipType.SONGS -> LibrarySearchFilter.SONGS
    }
