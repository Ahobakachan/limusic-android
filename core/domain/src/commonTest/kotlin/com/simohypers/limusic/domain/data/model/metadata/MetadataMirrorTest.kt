package com.simohypers.limusic.domain.data.model.metadata

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class MetadataMirrorTest {
    @Test fun queuedCoverSurvivesRestartAndWaitsForTagAck() {
        val tags = MetadataMutation("tags", "dQw4w9WgXcQ", value = MirrorTrack("Song", "Artist"))
        val cover = MetadataMutation("artwork", tags.id, jpeg = "/9j/wAAICAABAAEB/9k=")
        val edit = PendingMetadataEdit("pc", "first", tags, followUp = cover)
        val restored = assertNotNull(parsePendingMetadataEdit(encodePendingMetadataEdit(edit)))
        assertEquals(edit.copy(status = "conflict"), restored.afterAck("conflict", "second"))
        val next = restored.afterAck("applied", "second")
        assertEquals(PendingMetadataEdit("pc", "second", cover), next)
        assertEquals("applied", next.afterAck("applied", "unused").status)
        assertNull(parsePendingMetadataEdit(encodePendingMetadataEdit(edit.copy(followUp = cover.copy(id = "abcdefghijk")))))
    }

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

    @Test
    fun discoverOnlyOneConsentingComputer() {
        kotlin.test.assertTrue(metadataAutoSource(null))
        kotlin.test.assertTrue(metadataAutoSource(METADATA_AUTO_SOURCE))
        kotlin.test.assertFalse(metadataAutoSource(""))
        kotlin.test.assertFalse(metadataSelectedSource(METADATA_AUTO_SOURCE))
        kotlin.test.assertTrue(metadataSelectedSource("pc-1"))
        kotlin.test.assertNull(uniqueMetadataOffer(emptyMap()))
        kotlin.test.assertNull(uniqueMetadataOffer(mapOf("pc-1" to false)))
        kotlin.test.assertEquals("pc-2", uniqueMetadataOffer(mapOf("pc-1" to false, "pc-2" to true)))
        kotlin.test.assertNull(uniqueMetadataOffer(mapOf("pc-1" to true, "pc-2" to true)))
    }

    @Test
    fun firstSnapshotMustNotClobberDraftText() {
        kotlin.test.assertEquals("PC title", rebaseMetadataText("Original", "Original", "PC title"))
        kotlin.test.assertEquals("My draft", rebaseMetadataText("Original", "My draft", "PC title"))
        kotlin.test.assertEquals("", rebaseMetadataText("Album", "", "PC album"))
    }

    @Test
    fun artistNamesDoNotDependOnLinks() {
        val plain = MirrorTrack("Track", "Unlinked")
        assertEquals("Unlinked", plain.displayArtists())
        assertNull(plain.displayCredits().single().id)
        val linked = "UC" + "a".repeat(22)
        val multi = plain.copy(artists = "", artistCredits = listOf(MirrorCredit("A", linked), MirrorCredit("B")))
        assertEquals("A & B", multi.displayArtists())
        assertEquals(listOf(MirrorCredit("A", linked), MirrorCredit("B")), normalizedMetadataCredits(multi.editableCredits()))
        assertEquals(listOf(MirrorCredit("B")), normalizedMetadataCredits(listOf(MirrorCredit(" B ", "fake"))))
    }

    @Test
    fun boundedAtomicBatchRoundTrip() {
        val value = MirrorTrack("Track", "Artist", album = "New album")
        val first = MetadataMutation("tags", "abcdefghijk", value = value)
        val second = MetadataMutation("tags", "abcdefghij2", value = value)
        val batch = MetadataMutation("batch", first.id, edits = listOf(first, second))
        kotlin.test.assertTrue(batch.valid())
        val pending = PendingMetadataEdit("desktop", "request", batch)
        assertEquals(pending, parsePendingMetadataEdit(encodePendingMetadataEdit(pending)))
        kotlin.test.assertFalse(batch.copy(edits = listOf(first, first)).valid())
        kotlin.test.assertFalse(batch.copy(edits = listOf(first, batch)).valid())
        kotlin.test.assertFalse(batch.copy(edits = List(101) { first }).valid())
    }

    @Test
    fun portableBackupOmitsNulls() {
        val snapshot = assertNotNull(parseMetadataSnapshot(raw))
        val encoded = encodePortableMetadataBackup(snapshot)
        kotlin.test.assertFalse(encoded.contains(":null"))
        assertEquals(snapshot, parseMetadataSnapshot(encoded))
    }
}
