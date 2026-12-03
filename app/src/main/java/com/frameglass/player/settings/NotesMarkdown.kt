package com.frameglass.player.settings

/*
 * Release notes as simple blocks (owner request of 2026-11-29). GitHub's notes are Markdown, written in Arabic from
 * docs/RELEASE-NOTES.md. The app shows them as plain text with headings, bullets and bold, and nothing more: no
 * WebView, no HTML, no link that opens by itself. Pure, so it is tested without a phone.
 */

/** A run of text, bold or not. */
internal data class NoteSpan(val text: String, val bold: Boolean = false)

internal sealed interface NoteBlock {
    val spans: List<NoteSpan>

    /** [level] is 1 for "#", up to 6. */
    data class Heading(val level: Int, override val spans: List<NoteSpan>) : NoteBlock

    /** [marker] is "1." for a numbered item, or null for a bullet. */
    data class Bullet(val marker: String?, override val spans: List<NoteSpan>) : NoteBlock
    data class Paragraph(override val spans: List<NoteSpan>) : NoteBlock
}

internal object NotesMarkdown {
    private val HEADING = Regex("""^(#{1,6})(?:\s+(.*))?$""")
    private val BULLET = Regex("""^\s{0,3}[-*+]\s+(.*)$""")
    private val NUMBERED = Regex("""^\s{0,3}(\d{1,3})[.)]\s+(.*)$""")
    private val RULE = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val COMMENT = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val TAG = Regex("""</?[A-Za-z][A-Za-z0-9]*(\s[^<>]*)?/?>""")
    private val LINK = Regex("""!?\[([^\]]*)]\([^)]*\)""")
    private val CODE = Regex("""`([^`]*)`""")
    private val ITALIC = Regex("""(?<![*\w])\*(?!\s)([^*]+?)(?<!\s)\*(?![*\w])""")
    private val BOLD = Regex("""\*\*(.+?)\*\*|__(.+?)__""")

    /** Latin letters and digits, with the spaces and signs between them, as in "Frame 1.0.130" or "APK". */
    private val LATIN = Regex("""[A-Za-z0-9](?:[A-Za-z0-9 ._\-+/:]*[A-Za-z0-9])?""")
    private const val LRI = '⁦'
    private const val PDI = '⁩'

    fun parse(markdown: String): List<NoteBlock> {
        val out = ArrayList<NoteBlock>()
        val paragraph = StringBuilder()
        var bullet: Pair<String?, StringBuilder>? = null

        fun flush() {
            if (paragraph.isNotBlank()) out += NoteBlock.Paragraph(spans(paragraph.toString()))
            paragraph.clear()
            bullet?.let { (marker, text) -> out += NoteBlock.Bullet(marker, spans(text.toString())) }
            bullet = null
        }

        val text = COMMENT.replace(markdown.replace("\r\n", "\n").replace('\r', '\n'), "")
        for (raw in text.split('\n')) {
            val line = raw.trimEnd()
            val heading = HEADING.find(line)
            val item = BULLET.find(line)
            val numbered = NUMBERED.find(line)
            when {
                line.isBlank() || RULE.matches(line) -> flush()
                heading != null -> {
                    flush()
                    val words = spans(heading.groupValues[2].trim().trimEnd('#').trim())
                    if (words.isNotEmpty()) out += NoteBlock.Heading(heading.groupValues[1].length, words)
                }
                item != null -> {
                    flush()
                    bullet = null to StringBuilder(item.groupValues[1])
                }
                numbered != null -> {
                    flush()
                    bullet = "${numbered.groupValues[1]}." to StringBuilder(numbered.groupValues[2])
                }
                // A line under a bullet carries it on, as an indented continuation or a soft wrap.
                bullet != null -> bullet!!.second.append(' ').append(line.trim())
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(line.trim().removePrefix(">").trim())
                }
            }
        }
        flush()
        return out
    }

    /** The inline marks of one block: bold is kept, links keep their words, code and italics become plain text. */
    fun spans(source: String): List<NoteSpan> {
        var text = TAG.replace(source, "")
        text = LINK.replace(text) { it.groupValues[1] }
        text = CODE.replace(text) { it.groupValues[1] }
        val out = ArrayList<NoteSpan>()
        var at = 0
        for (match in BOLD.findAll(text)) {
            plain(text.substring(at, match.range.first))?.let(out::add)
            val inner = match.groupValues[1].ifEmpty { match.groupValues[2] }
            plain(inner)?.let { out += it.copy(bold = true) }
            at = match.range.last + 1
        }
        plain(text.substring(at))?.let(out::add)
        return merged(out)
    }

    /** True when the first letter of [text] is Arabic, Hebrew or another right-to-left script. */
    fun isRtl(text: String): Boolean {
        for (char in text) {
            when (Character.getDirectionality(char)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            }
        }
        return false
    }

    /**
     * Each Latin run of right-to-left text in its own left-to-right isolate, as the Arabic strings of the app do, so
     * "Frame 1.0.130" or "APK" keeps its order inside an Arabic sentence.
     */
    fun isolateLatin(text: String): String = LATIN.replace(text) { "$LRI${it.value}$PDI" }

    private fun plain(text: String): NoteSpan? {
        val cleaned = ITALIC.replace(text) { it.groupValues[1] }.replace("\\*", "*").replace("\\_", "_")
        return if (cleaned.isEmpty()) null else NoteSpan(cleaned)
    }

    private fun merged(spans: List<NoteSpan>): List<NoteSpan> {
        val out = ArrayList<NoteSpan>()
        for (span in spans) {
            val last = out.lastOrNull()
            if (last != null && last.bold == span.bold) out[out.lastIndex] = last.copy(text = last.text + span.text) else out += span
        }
        return out
    }
}
