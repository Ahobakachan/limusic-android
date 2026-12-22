package com.simohypers.limusic.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

class DisplayTitleTest {
    @Test
    fun cleansUploaderSuffixesOnly() {
        val cases = mapOf(
            "Song (OFFICIAL AUDIO)" to "Song",
            "Song [Official Music Video] (ALBUM 2026)" to "Song",
            "Song (FULL ALBUM)" to "Song",
            "Song (Live) [Official Video]" to "Song (Live)",
            "Song (Remastered 2026)" to "Song (Remastered 2026)",
            "Song (Official Audio) (Remix)" to "Song (Official Audio) (Remix)",
            "(Official Audio)" to "(Official Audio)",
            "Song (Official Audio]" to "Song (Official Audio]",
            "曲 [OFFICIAL AUDIO]" to "曲",
        )
        cases.forEach { (source, expected) -> assertEquals(expected, displayTrackTitle(source), source) }
    }
}
