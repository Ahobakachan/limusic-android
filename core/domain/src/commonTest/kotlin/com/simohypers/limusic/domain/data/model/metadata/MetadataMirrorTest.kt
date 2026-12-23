package com.simohypers.limusic.domain.data.model.metadata

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class MetadataMirrorTest {
    private val raw = """{"format":"limusic-plus-metadata","version":1,"exportedAt":0,"metadata":[{"id":"dQw4w9WgXcQ","value":{"title":"Track","artists":"A & B","album":"Album","year":"2024","lyrics":"line"}}],"artwork":[]}"""
    @Test fun compatibleWithDesktop() {
        val snapshot = assertNotNull(parseMetadataSnapshot(raw))
        val mirror = MetadataMirror("desktop", "a".repeat(64), snapshot)
        assertEquals("A & B", parseMetadataMirror(encodeMetadataMirror(mirror))?.tracks?.get("dQw4w9WgXcQ")?.artists)
    }
    @Test fun rejectsLocalPathsAndInvalidFields() {
        assertNull(parseMetadataSnapshot(raw.replace("dQw4w9WgXcQ", "LOCAL:/music/private.mp3")))
        assertNull(parseMetadataSnapshot(raw.replace("2024", "bad")))
        assertNull(parseMetadataSnapshot(raw.replace("\"artwork\":[]", "\"artwork\":[{\"id\":\"dQw4w9WgXcQ\",\"jpeg\":\"PHN2Zz4=\"}]")))
    }
}
