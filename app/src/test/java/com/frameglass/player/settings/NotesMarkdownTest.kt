package com.frameglass.player.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesMarkdownTest {
    /** The shape of docs/RELEASE-NOTES.md, with invented words. */
    private val notes = """
        ## الجديد في هذه النسخة

        - **ترتيب جديد:** اسحب القسم من طرفه وضعه حيث تريد.
        - نزّل ملف الـAPK وافتحه.

        ## طريقة التحديث

        نص أول
        يكمل هنا.
    """.trimIndent()

    @Test
    fun headingsBulletsAndParagraphsAreBlocks() {
        val blocks = NotesMarkdown.parse(notes)
        assertEquals(5, blocks.size)
        assertEquals(NoteBlock.Heading(2, listOf(NoteSpan("الجديد في هذه النسخة"))), blocks[0])
        assertEquals(
            NoteBlock.Bullet(null, listOf(NoteSpan("ترتيب جديد:", bold = true), NoteSpan(" اسحب القسم من طرفه وضعه حيث تريد."))),
            blocks[1],
        )
        assertEquals(NoteBlock.Bullet(null, listOf(NoteSpan("نزّل ملف الـAPK وافتحه."))), blocks[2])
        assertTrue(blocks[3] is NoteBlock.Heading)
        assertEquals(NoteBlock.Paragraph(listOf(NoteSpan("نص أول يكمل هنا."))), blocks[4])
    }

    @Test
    fun windowsLineEndsReadTheSame() {
        assertEquals(NotesMarkdown.parse(notes), NotesMarkdown.parse(notes.replace("\n", "\r\n")))
    }

    @Test
    fun numberedItemsKeepTheirNumberAndWrappedLinesStayInTheirItem() {
        val blocks = NotesMarkdown.parse("1. first\n   more of it\n2) second")
        assertEquals(NoteBlock.Bullet("1.", listOf(NoteSpan("first more of it"))), blocks[0])
        assertEquals(NoteBlock.Bullet("2.", listOf(NoteSpan("second"))), blocks[1])
    }

    @Test
    fun linksCodeItalicsAndHtmlBecomePlainText() {
        val spans = NotesMarkdown.spans("see [the page](https://example.com), `code`, *soft* and <b>tag</b>")
        assertEquals(listOf(NoteSpan("see the page, code, soft and tag")), spans)
    }

    @Test
    fun boldInBothSpellingsAndALoneStarStays() {
        assertEquals(
            listOf(NoteSpan("a "), NoteSpan("b", true), NoteSpan(" c "), NoteSpan("d", true), NoteSpan(" 2 * 3")),
            NotesMarkdown.spans("a **b** c __d__ 2 * 3"),
        )
    }

    @Test
    fun rulesCommentsAndEmptyHeadingsLeaveNothing() {
        assertEquals(emptyList<NoteBlock>(), NotesMarkdown.parse("---\n<!-- hidden -->\n#\n\n***"))
        assertEquals(emptyList<NoteBlock>(), NotesMarkdown.parse(""))
    }

    @Test
    fun theDirectionFollowsTheFirstLetter() {
        assertTrue(NotesMarkdown.isRtl("## الجديد"))
        assertTrue(NotesMarkdown.isRtl("1.0.130 الجديد"))
        assertFalse(NotesMarkdown.isRtl("## What is new"))
        assertFalse(NotesMarkdown.isRtl(""))
    }

    @Test
    fun latinRunsAreIsolatedWhole() {
        assertEquals("نزّل الـ⁦APK⁩ من ⁦Frame 1.0.130⁩.", NotesMarkdown.isolateLatin("نزّل الـAPK من Frame 1.0.130."))
        assertEquals("بلا لاتيني", NotesMarkdown.isolateLatin("بلا لاتيني"))
    }
}
