package com.cenotes.app.ui.markdown

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lists, checkboxes, folding, dragging, code and collapsible blocks in the editor. */
class EditorListsTest {
    private fun editor(markdown: String) = BlockEditorState(markdown)
    private fun BlockEditorState.at(text: String) = blocks.first { it.value.text == text }
    private fun BlockEditorState.focus(text: String) = at(text).also { onFocus(it, true) }
    private fun BlockEditorState.put(text: String, into: EditorBlock, at: Int = into.value.text.length) {
        into.value = into.value.copy(selection = TextRange(at))
        onValueChange(into, TextFieldValue(into.value.text.replaceRange(at, at, text), TextRange(at + text.length)))
    }

    // ---- Checkboxes ----

    @Test fun tickingAnItemTicksWhatIsUnderIt() {
        val e = editor("- [ ] compra\n  - [ ] pan\n  - [ ] leche\n- [ ] otra")
        e.toggleChecked(e.at("compra"))
        assertEquals("- [x] compra\n  - [x] pan\n  - [x] leche\n- [ ] otra", e.toMarkdown())
        e.toggleChecked(e.at("pan"))
        assertEquals("- [ ] compra\n  - [ ] pan\n  - [x] leche\n- [ ] otra", e.toMarkdown())
        e.toggleChecked(e.at("pan"))
        assertTrue(e.at("compra").checked)
        assertEquals(2 to 2, e.subtaskProgress(e.at("compra")))
    }

    @Test fun tickedItemsSinkWithWhatIsUnderThem() {
        val e = editor("- [ ] a\n  - [ ] a1\n- [ ] b\n- [ ] c\n\n- [ ] otra lista")
        e.checkedToBottom = true
        e.toggleChecked(e.at("a"))
        assertEquals("- [ ] b\n- [ ] c\n- [x] a\n  - [x] a1\n\n- [ ] otra lista", e.toMarkdown())
        e.toggleChecked(e.at("a"))
        // Back among the unticked ones, which keep their order.
        assertEquals("- [ ] b\n- [ ] c\n- [ ] a\n  - [ ] a1\n\n- [ ] otra lista", e.toMarkdown())
    }

    @Test fun anItemOnlyGoesUnderTheOneAboveIt() {
        val e = editor("- [ ] a\n- [ ] b\ntexto")
        assertFalse(e.canIndent(e.focus("a")))
        assertTrue(e.canIndent(e.focus("b")))
        e.indentFocused()
        assertFalse(e.canIndent(e.at("b")))
        assertEquals("- [ ] a\n  - [ ] b\ntexto", e.toMarkdown())
        e.outdentFocused()
        assertEquals("- [ ] a\n- [ ] b\ntexto", e.toMarkdown())
        assertFalse(e.canIndent(e.focus("texto")))
    }

    // ---- Folding ----

    @Test fun aFoldedItemHidesItsOwnAndIsStillFoldedNextTime() {
        val e = editor("- [ ] a\n  - [ ] a1\n- [ ] b")
        e.focus("a1")
        e.toggleFold(e.at("a"))
        assertEquals(setOf(e.at("a1").id), e.hiddenIds())
        assertEquals("the keyboard leaves what is hidden", e.at("a").id, e.pendingFocus)
        assertEquals("- [ ] a <!--fold-->\n  - [ ] a1\n- [ ] b", e.toMarkdown())
        assertEquals(1, editor(e.toMarkdown()).hiddenIds().size)
    }

    @Test fun whatIsAddedAfterAFoldedItemGoesAfterWhatItHides() {
        val folded = "- [ ] a <!--fold-->\n  - [ ] a1\n- [ ] b"
        val enter = editor(folded)
        enter.put("\n", enter.at("a"))
        assertEquals("- [ ] a <!--fold-->\n  - [ ] a1\n- [ ] \n- [ ] b", enter.toMarkdown())
        val divider = editor(folded)
        divider.focus("a")
        divider.insertDivider()
        assertEquals("- [ ] a <!--fold-->\n  - [ ] a1\n---\n\n- [ ] b", divider.toMarkdown())
    }

    @Test fun aFoldedItemKeepsTheSpaceAtItsEnd() {
        val note = "- [ ] pan  <!--fold-->\n  - [ ] integral"
        assertEquals("pan ", editor(note).blocks[0].value.text)
        assertEquals(note, editor(note).toMarkdown())
    }

    // ---- Dragging ----

    @Test fun draggingAnItemTakesWhatIsUnderIt() {
        val e = editor("- [ ] a\n  - [ ] a1\n- [ ] b\n- [ ] c")
        e.moveItem(e.at("a"), e.at("b"), after = true)
        assertEquals("- [ ] b\n- [ ] a\n  - [ ] a1\n- [ ] c", e.toMarkdown())
        e.moveItem(e.at("c"), e.at("b"), after = false)
        assertEquals("- [ ] c\n- [ ] b\n- [ ] a\n  - [ ] a1", e.toMarkdown())
        // Not into itself.
        e.moveItem(e.at("a"), e.at("a1"), after = true)
        e.moveInto(e.at("a"), e.at("a1"))
        assertEquals("- [ ] c\n- [ ] b\n- [ ] a\n  - [ ] a1", e.toMarkdown())
    }

    @Test fun droppingAnItemOnAnotherPutsItInside() {
        val e = editor("- [ ] a <!--fold-->\n  - [ ] a1\n- [ ] b\n  - [ ] b1")
        e.moveInto(e.at("b"), e.at("a"))
        assertEquals("- [ ] a <!--fold-->\n  - [ ] a1\n  - [ ] b\n    - [ ] b1", e.toMarkdown())
    }

    @Test fun talkBackMovesPastWhatIsUnderAnItem() {
        val e = editor("- [ ] a\n  - [ ] a1\n- [ ] b\n\n- [ ] lejos")
        assertEquals("b", e.siblingTask(e.at("a"), up = false)!!.value.text)
        assertEquals("a", e.siblingTask(e.at("b"), up = true)!!.value.text)
        assertNull(e.siblingTask(e.at("b"), up = false))
        assertNull(e.siblingTask(e.at("a1"), up = true))
    }

    // ---- Numbers ----

    @Test fun aListAfterACollapsibleBlockHasItsOwnNumbers() {
        val note = "<details open>\n<summary>caja</summary>\n\n1. x\n2. y\n\n</details>\n1. z\n2. w"
        val e = editor(note)
        assertEquals(1, e.numberLabels()[e.at("z").id])
        assertEquals(note, e.toMarkdown())
    }

    @Test fun numbersFollowWhenALineGoesInBetween() {
        val e = editor("1. a\n2. b")
        e.put("\n", e.at("a"))
        assertEquals("1. a\n2. \n3. b", e.toMarkdown())
    }

    // ---- Shortcuts ----

    @Test fun whatIsTypedAtTheStartOfALineGivesItsKind() {
        for ((typed, markdown) in listOf(
            "# t" to "# t", "## t" to "## t", "### t" to "### t", "- a" to "- a", "* a" to "- a", "1. a" to "1. a", "> c" to "> c",
            "[] a" to "- [ ] a", "[ ] a" to "- [ ] a", "- [x] a" to "- [x] a", "#no" to "#no", "-no" to "-no", "1.no" to "1.no",
        )) {
            val e = editor("")
            typed.forEach { c -> e.blocks[0].let { b -> e.put(c.toString(), b) } }
            assertEquals("typed «$typed»", markdown, e.toMarkdown())
        }
    }

    // ---- Code ----

    @Test fun codeCanHaveCodeMarksInIt() {
        val e = editor("")
        e.blocks[0].type = BlockType.CODE
        e.blocks[0].value = TextFieldValue("así se escribe:\n```\nval a = 1\n```")
        val markdown = e.toMarkdown() + "\ndetrás"
        assertEquals(listOf(BlockType.CODE, BlockType.PARAGRAPH), editor(markdown).blocks.map { it.type })
        assertEquals(e.blocks[0].value.text, editor(markdown).blocks[0].value.text)
        assertEquals(markdown, editor(markdown).toMarkdown())
        assertEquals("the same outside the editor", listOf(MdBlock.Code(e.blocks[0].value.text), MdBlock.Paragraph("detrás")), parseMarkdown(markdown))
    }

    @Test fun aLineWithSomeCodeInItDoesNotTurnTheRestIntoCode() {
        val note = "```ls``` lista los archivos\nsegunda\n- [ ] tercera"
        assertEquals(listOf(BlockType.PARAGRAPH, BlockType.PARAGRAPH, BlockType.TASK), editor(note).blocks.map { it.type })
        assertEquals(note, editor(note).toMarkdown())
        assertEquals(3, parseMarkdown(note).size)
    }

    @Test fun codeIsReadAsLinesOnceItIsNoCode() {
        val e = editor("```\nuno\n- dos\ntres\n```")
        val code = e.blocks[0]
        code.value = code.value.copy(selection = TextRange(0))
        assertTrue(e.onBackspaceAtStart(code))
        assertEquals(listOf("uno", "dos", "tres"), e.blocks.map { it.value.text })
        assertEquals("uno\n- dos\ntres", e.toMarkdown())
        // As a list, an item for each line, and the cursor stays in its line.
        val list = editor("```\npan\n[ ] leche\n```")
        list.blocks[0].value = list.blocks[0].value.copy(selection = TextRange(2))
        list.onFocus(list.blocks[0], true)
        list.toggleType(BlockType.BULLET)
        assertEquals("- pan\n- [ ] leche", list.toMarkdown())
        assertEquals(list.at("pan").id, list.pendingFocus)
        assertEquals(TextRange(2), list.at("pan").value.selection)
    }

    @Test fun twoEmptyLinesEndTheCode() {
        val e = editor("```\na\n```")
        e.put("\n", e.blocks[0])
        e.put("\n", e.blocks[0])
        assertEquals(listOf(BlockType.CODE, BlockType.PARAGRAPH), e.blocks.map { it.type })
        assertEquals("a", e.blocks[0].value.text)
    }

    // ---- Collapsible blocks ----

    @Test fun enterInACollapsibleBlockStaysInsideUntilAnEmptyLine() {
        val e = editor("<details open>\n<summary>caja</summary>\n\n</details>")
        e.put("\n", e.at("caja"))
        e.put("dentro", e.blocks[1])
        e.put("\n", e.blocks[1])
        assertEquals(listOf(0, 1, 1), e.blocks.map { it.depth })
        e.put("\n", e.blocks[2])
        assertEquals("the empty line steps out", listOf(0, 1, 0), e.blocks.map { it.depth })
    }

    @Test fun picturesOnAClosedBlockGoAfterAllOfIt() {
        val e = editor("<details>\n<summary>caja</summary>\n\ndentro\n\n\n</details>\nfuera")
        e.focus("caja")
        e.insertImages(listOf("a.jpg", "b.jpg"))
        assertEquals("<details>\n<summary>caja</summary>\n\ndentro\n\n\n</details>\n![small](a.jpg)\n![small](b.jpg)\n\nfuera", e.toMarkdown())
    }

    @Test fun picturesGoUnderTheWholeListAndInPlaceOfAnEmptyLine() {
        val list = editor("- [ ] a\n- [ ] b\nfin")
        list.focus("a")
        list.insertImages(listOf("a.jpg"))
        assertEquals("- [ ] a\n- [ ] b\n![](a.jpg)\n\nfin", list.toMarkdown())
        val empty = editor("arriba\n")
        empty.onFocus(empty.blocks[1], true)
        empty.insertImages(listOf("a.jpg"))
        assertEquals("arriba\n![](a.jpg)", empty.toMarkdown())
        assertEquals(listOf("a.jpg"), empty.imageNames())
    }

    // ---- Dictation, links ----

    @Test fun dictatedTextGetsItsSpace() {
        val e = editor("hola\n---")
        e.insertText(null, " mundo ")
        assertEquals("hola mundo\n---", BlockEditorState("hola\n---").also { it.blocks[0].value = TextFieldValue("hola", TextRange(4)); it.insertText(null, " mundo ") }.toMarkdown())
        e.insertText(e.blocks[0].id, "  ")
        assertEquals("nothing said, nothing changed", BlockType.DIVIDER, e.blocks.last().type)
    }

    @Test fun aLinkTakesThePlaceOfTheSelection() {
        val e = editor("mira esto ya")
        e.insertLink(e.blocks[0].id, TextRange(9, 5), "esto", "https://a.es")
        assertEquals("mira [esto](https://a.es) ya", e.toMarkdown())
        e.insertLink(e.blocks[0].id, TextRange(0), "", "https://b.es")
        assertEquals("[https://b.es](https://b.es)mira [esto](https://a.es) ya", e.toMarkdown())
    }
}
