package ru.mesh.expressive.util

import androidx.core.text.HtmlCompat

private val homeworkMarkup = Regex("""</?[a-zA-Z][a-zA-Z0-9]*(?:\s[^<>]*)?\s*/?>|&(?:#[xX][0-9a-fA-F]+|#\d+|[a-zA-Z][a-zA-Z0-9]+);""")

fun String.asHomeworkPlainText(): String {
    if (!homeworkMarkup.containsMatchIn(this)) return trim()
    val html = if ('<' in this) this else replace("\n", "<br>")
    return HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT)
        .toString()
        .replace('\u00a0', ' ')
        .trim()
}
