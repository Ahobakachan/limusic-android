package com.simohypers.limusic.viewModel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class PlaylistGroupMoveTest {
    @Test fun dropBetweenRows() {
        val group = setOf(3, 1)
        assertEquals(1, groupDropPosition(5, group, 0))
        assertEquals(2, groupDropPosition(5, group, 2))
        assertEquals(4, groupDropPosition(5, group, 5))
        assertNull(groupDropPosition(5, setOf(1, 2), 3))
        assertNull(groupDropPosition(5, group, 6))
    }
    @Test
    fun movesPreserveOccurrencesAndGroupOrder() {
        val rows = listOf("a", "b", "c", "d", "e")
        for (mask in 1 until (1 shl rows.size)) {
            val picked = rows.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toSet()
            for (position in 1..(rows.size - picked.size + 1)) {
                val plan = assertNotNull(planPlaylistGroupMove(rows, picked, position))
                val actual = rows.toMutableList()
                for ((id, before) in plan.moves) {
                    actual.remove(id)
                    actual.add(before?.let { actual.indexOf(it) } ?: actual.size, id)
                }
                assertEquals(plan.order, actual)
                assertEquals(rows.filter { it in picked }, actual.drop(position - 1).take(picked.size))
                assertEquals(rows.filterNot { it in picked }, actual.filterNot { it in picked })
            }
        }
        assertNull(planPlaylistGroupMove(listOf("a", "a"), setOf("a"), 1))
        assertNull(planPlaylistGroupMove(rows, setOf("z"), 1))
        assertNull(planPlaylistGroupMove(rows, setOf("a"), 6))
    }
}
