package com.simohypers.limusic.ui.screen.library

import com.simohypers.limusic.domain.data.model.browse.album.Track
import com.simohypers.limusic.domain.data.model.searchResult.songs.Artist
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryGroupingTest {
    private val demo = Track(
        album = null, artists = listOf(Artist(null, "Frou Frou")), duration = "4:20",
        durationSeconds = null, isAvailable = true, isExplicit = false, likeStatus = null,
        thumbnails = null, title = "A New Kind Of Love (Demo)", videoId = "original",
        videoType = null, category = null, feedbackTokens = null, resultType = null,
    )

    @Test
    fun keepsPlaylistIdsAndEditions() {
        val file = demo.copy(videoId = "file", duration = "4:21")
        val live = file.copy(videoId = "live", title = "A New Kind Of Love (Live)")
        val groups = groupSearchTracks(listOf(file, live, demo), setOf("file", "live"))
        assertEquals(2, groups.size)
        assertEquals(listOf(demo, file), groups.getValue("original"))
        assertEquals(listOf(live), groups.getValue("live"))
    }

    @Test
    fun limitsTotalSpread() {
        val middle = demo.copy(videoId = "middle", duration = "4:22")
        val end = demo.copy(videoId = "end", duration = "4:24")
        val groups = groupSearchTracks(listOf(demo, middle, end), setOf("middle", "end"))
        assertEquals(listOf(demo, middle), groups.getValue("original"))
        assertEquals(2, groups.size)
    }
}
