package com.simohypers.limusic.ui.component

// Presentation only; retain original metadata for matching, scrobbling and sync.
private const val LABEL = """(?:official(?:\s+music)?\s+(?:audio|video)|full\s+album|album\s+\d{4})"""
private val uploaderLabel = Regex(
    """\s*(?:\(\s*$LABEL\s*\)|\[\s*$LABEL\s*\])\s*$""",
    RegexOption.IGNORE_CASE,
)

internal fun displayTrackTitle(title: String): String {
    var cleaned = title.trimEnd()
    while (uploaderLabel.containsMatchIn(cleaned)) {
        cleaned = uploaderLabel.replace(cleaned, "").trimEnd()
    }
    return cleaned.ifBlank { title }
}
