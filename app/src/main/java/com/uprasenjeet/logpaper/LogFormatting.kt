package com.uprasenjeet.logpaper

/**
 * Parsed log filter configuration shared between [LogWallpaperService] and preview rendering.
 */
data class LogFilterSpec(
    val minLevel: Char = 'V',
    val exclusionTags: List<String> = emptyList(),
    val inclusionTags: List<String> = emptyList()
) {
    fun matches(level: Char, tag: String): Boolean {
        if (getSeverityIndex(level) < getSeverityIndex(minLevel)) {
            return false
        }
        if (exclusionTags.isNotEmpty() && exclusionTags.any { it.equals(tag, ignoreCase = true) }) {
            return false
        }
        if (inclusionTags.isNotEmpty() && !inclusionTags.any { it.equals(tag, ignoreCase = true) }) {
            return false
        }
        return true
    }

    companion object {
        fun parse(minLevelStr: String, tagsStr: String): LogFilterSpec {
            val minLvl = if (minLevelStr.isNotEmpty()) minLevelStr[0] else 'V'
            if (tagsStr.isEmpty()) {
                return LogFilterSpec(minLevel = minLvl)
            }
            val tagList = tagsStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            return LogFilterSpec(
                minLevel = minLvl,
                exclusionTags = tagList.filter { it.startsWith("-") && it.length > 1 }.map { it.substring(1) },
                inclusionTags = tagList.filter { !it.startsWith("-") }
            )
        }
    }
}

/**
 * Maps an Android logcat severity character to an ordered index for threshold comparison.
 */
fun getSeverityIndex(lvl: Char): Int {
    return when (lvl.uppercaseChar()) {
        'V' -> 0
        'D' -> 1
        'I' -> 2
        'W' -> 3
        'E' -> 4
        'F', 'A' -> 5
        else -> 0
    }
}

/**
 * Wraps [text] into lines of at most [maxChars] characters, preferring word boundaries near the end.
 */
fun wrapText(text: String, maxChars: Int): List<String> {
    if (text.isEmpty()) return listOf("")
    val safeMax = maxChars.coerceAtLeast(1)
    if (text.length <= safeMax) return listOf(text)
    val chunks = ArrayList<String>((text.length / safeMax) + 1)
    var idx = 0
    while (idx < text.length) {
        val end = idx + safeMax
        if (end >= text.length) {
            chunks.add(text.substring(idx))
            break
        }

        var spaceIdx = -1
        val minSearch = (idx + 4).coerceAtMost(end - 1)
        for (j in (end - 1) downTo (end - 8).coerceAtLeast(minSearch)) {
            if (text[j] == ' ') {
                spaceIdx = j
                break
            }
        }

        if (spaceIdx > idx) {
            chunks.add(text.substring(idx, spaceIdx))
            idx = spaceIdx + 1
        } else {
            chunks.add(text.substring(idx, end))
            idx = end
        }
    }
    return chunks
}
