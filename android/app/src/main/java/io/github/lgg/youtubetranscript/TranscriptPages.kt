package io.github.lgg.youtubetranscript

internal const val PREVIEW_PAGE_SIZE = 12_000

internal fun transcriptPages(text: String, limit: Int = PREVIEW_PAGE_SIZE): List<String> {
    require(limit >= 2)
    if (text.isEmpty()) return listOf("")
    val pages = ArrayList<String>()
    var start = 0
    while (start < text.length) {
        var end = (start.toLong() + limit).coerceAtMost(text.length.toLong()).toInt()
        if (end < text.length) {
            val newline = text.lastIndexOf('\n', end - 1)
            if (newline >= start + limit / 2) end = newline + 1
            if (Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
        }
        pages.add(text.substring(start, end))
        start = end
    }
    return pages
}
