package com.simohypers.limusic.viewModel

/** IDs refer to playlist occurrences, not recordings; duplicate videos remain separate. */
internal data class GroupMovePlan(val order: List<String>, val moves: List<Pair<String, String?>>)

internal fun planPlaylistGroupMove(order: List<String>, picked: Set<String>, position: Int): GroupMovePlan? {
    if (order.any { it.isBlank() } || order.toSet().size != order.size ||
        picked.isEmpty() || !order.containsAll(picked) || position !in 1..(order.size - picked.size + 1)
    ) return null
    val group = order.filter { it in picked }
    val rest = order.filterNot { it in picked }
    val at = position - 1
    val expected = rest.take(at) + group + rest.drop(at)
    val working = order.toMutableList()
    val moves = mutableListOf<Pair<String, String?>>()
    var before = rest.getOrNull(at)
    for (id in group.asReversed()) {
        val from = working.indexOf(id)
        val to = before?.let { working.indexOf(it) } ?: working.size
        if (from + 1 != to) {
            working.removeAt(from)
            working.add(if (to > from) to - 1 else to, id)
            moves += id to before
        }
        before = id
    }
    return GroupMovePlan(expected, moves).takeIf { working == expected }
}
