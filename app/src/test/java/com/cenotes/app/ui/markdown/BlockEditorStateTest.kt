package com.cenotes.app.ui.markdown

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The editor never changes text the user did not touch, and takes in pasted text as what it is. */
class BlockEditorStateTest {
    private fun roundTrip(markdown: String) = BlockEditorState(markdown).toMarkdown()

    @Test fun notesComeBackAsTheyWere() {
        for (note in listOf(
            "2024. Un buen año",
            "1. a\n\n2. b\n\n3. c",
            "3) c\n4) d",
            "+ 200 nómina\n+ 50 regalo",
            "* uno\n* dos",
            "* [ ] uno\n+ [x] dos",
            "#### Pequeño\ntexto",
            "```kotlin\nval a = 1\n```",
            "```\nsin lenguaje\n```\ndetrás",
            "1. a\n  1. x\n  2. y\n2. b\n  1. z",
            "- a\n  1. x\n- b\n  1. y",
            "<details open>\n<summary>Título</summary>\n\n1. dentro\n\n</details>\nfuera",
            "# H\n> cita\n---\n![small](img.jpg)\n- [x] hecho\n  - [x] sub",
        )) assertEquals(note, roundTrip(note))
    }

    @Test fun aListIsStillNumberedFromItsStart() {
        val e = BlockEditorState("1. a\n2. b\n3. c")
        e.blocks.removeAt(0)
        assertEquals("1. b\n2. c", e.toMarkdown())
        assertEquals("5. a\n6. b", roundTrip("5. a\n9. b"))
    }

    @Test fun changingALineToAnotherKindForgetsHowItWasWritten() {
        val e = BlockEditorState("```kotlin\na\n```")
        e.focusedId = e.blocks[0].id
        e.toggleType(BlockType.BULLET)
        assertEquals("- a", e.toMarkdown())
    }

    /** Puts [text] in block [index] in place of the selection, as the keyboard or the clipboard does. */
    private fun BlockEditorState.put(index: Int, text: String, start: Int = blocks[index].value.text.length, end: Int = start) {
        val b = blocks[index]
        b.value = b.value.copy(selection = TextRange(start, end))
        onValueChange(b, TextFieldValue(b.value.text.replaceRange(start, end, text), TextRange(start + text.length)))
    }

    @Test fun pastedMarkdownKeepsItsFormat() {
        val bold = BlockEditorState("")
        bold.put(0, "**A**\n**B**")
        assertEquals("**A**\n**B**", bold.toMarkdown())
        val list = BlockEditorState("")
        list.put(0, "* a\n* b\n* c")
        assertEquals("* a\n* b\n* c", list.toMarkdown())
        val code = BlockEditorState("antes")
        code.blocks[0].value = TextFieldValue("antes", TextRange(5))
        code.put(0, "\n```\nx = 1\n\ny = 2\n```\ndespués")
        assertEquals("antes\n```\nx = 1\n\ny = 2\n```\ndespués", code.toMarkdown())
        // Everything after the code is still what it was when the note is opened again.
        assertEquals(code.toMarkdown(), roundTrip(code.toMarkdown()))
    }

    @Test fun linesPastedInAChecklistBecomeItsItems() {
        val e = BlockEditorState("- [ ] pan")
        e.put(0, "\nleche\n\nhuevos\n[x] sal")
        assertEquals("- [ ] pan\n- [ ] leche\n- [ ] huevos\n- [x] sal", e.toMarkdown())
    }

    @Test fun pastingInTheMiddleOfALineKeepsBothHalves() {
        val e = BlockEditorState("Hola mundo")
        e.put(0, "uno\ndos ", start = 5)
        assertEquals("Hola uno\ndos mundo", e.toMarkdown())
        assertEquals(TextRange(4), e.blocks[1].value.selection)
        assertEquals(e.blocks[1].id, e.pendingFocus)
    }

    @Test fun enterStillWorksAsBefore() {
        val e = BlockEditorState("- [ ] **pan**")
        e.put(0, "\n", start = 5) // between "**pan" and its hidden closing marks
        assertEquals("- [ ] **pan**\n- [ ] ", e.toMarkdown())
        // The keyboard finishing the word at the same time as the Enter.
        val k = BlockEditorState("hol")
        k.put(0, "a\n")
        assertEquals(listOf("hola", ""), k.blocks.map { it.value.text })
        // Enter on an empty item ends the list.
        val end = BlockEditorState("- a\n- ")
        end.put(1, "\n")
        assertEquals(BlockType.PARAGRAPH, end.blocks[1].type)
    }

    @Test fun backspaceNeverPutsTextInsideSomethingClosed() {
        val e = BlockEditorState("<details>\n<summary>Título</summary>\n\ndentro\n\n</details>\nfuera")
        val outside = e.blocks.last()
        outside.value = outside.value.copy(selection = TextRange(0))
        assertTrue(e.onBackspaceAtStart(outside))
        assertEquals(3, e.blocks.size) // nothing joined yet: it only opened, to show where the text would go
        assertFalse(e.blocks[0].collapsed)
    }
}
