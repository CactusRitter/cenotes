package com.cenotes.app.ui.markdown

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Thousands of made-up editing sessions (writing, Enter, deleting, ticking, folding, dragging, pasting…), always the same
 * ones. Two things must hold after every single step: no letter is lost, and the note comes back from its Markdown exactly
 * as it was on screen.
 */
class EditorFuzzTest {
    /** All the user sees of the note. */
    private fun BlockEditorState.screen(): List<String> {
        val numbers = numberLabels()
        // Empty lines at the end are not stored: there is nothing in them.
        return blocks.dropLastWhile { it.type == BlockType.PARAGRAPH && it.value.text.isBlank() && it.depth == 0 }.map { b ->
            buildString {
                append("  ".repeat(b.depth)).append(b.type)
                if (b.type in NestableTypes) append(" indent=").append(b.indent)
                if (b.type == BlockType.TASK) append(if (b.checked) " [x]" else " [ ]")
                if (b.type == BlockType.NUMBERED) append(" n=").append(numbers[b.id])
                if (b.collapsed) append(" closed")
                if (b.type == BlockType.IMAGE) append(" ").append(b.imageName).append(if (b.small) " small" else "")
                // A space at the start of an item cannot be told from the one after its marker.
                append(" «").append(if (b.type == BlockType.PARAGRAPH || b.type == BlockType.CODE) b.value.text else b.value.text.trimStart()).append("»")
            }
        }
    }

    private fun BlockEditorState.letters() = blocks.joinToString("") { it.value.text }.filter { it.isLetter() }.toList().sorted()

    /** What the keyboard or the clipboard does with [text] at the cursor. */
    private fun BlockEditorState.type(block: EditorBlock, text: String, at: Int) {
        block.value = block.value.copy(selection = TextRange(at))
        onValueChange(block, TextFieldValue(block.value.text.replaceRange(at, at, text), TextRange(at + text.length)))
    }

    private val starts = listOf(
        "", "hola", "- [ ] pan\n- [ ] leche\n  - [ ] entera\n  - [x] sin\n- [x] huevos", "1. uno\n2. dos\n  1. sub\n3. tres",
        "# título\ntexto\n\n> cita\n---\nfin", "<details open>\n<summary>caja</summary>\n\ndentro\n1. uno\n2. dos\n\n</details>\nfuera",
        "<details>\n<summary>cerrada</summary>\n\n- [ ] dentro\n\n</details>\n- [ ] fuera", "```\ncodigo\n```\n![small](a.jpg)\n![](b.jpg)",
        "- a\n  - b\n    - c\n- d",
    )
    private val pastes = listOf("uno\ndos", "- a\n- b", "[ ] x\n[ ] y", "# t\ntexto\n\nmas", "```\nc = d\n```\nz", "1. p\n2. q", "<details>\n<summary>s</summary>\n\nt\n\n</details>\nu")

    private fun step(e: BlockEditorState, r: Random, log: StringBuilder): String? {
        val hidden = e.hiddenIds()
        val visible = e.blocks.filter { it.id !in hidden }
        val written = visible.filter { it.type != BlockType.IMAGE && it.type != BlockType.DIVIDER }
        val b = (written.ifEmpty { return null }).random(r)
        val i = e.blocks.indexOf(b)
        val at = if (r.nextBoolean()) b.value.text.length else r.nextInt(b.value.text.length + 1)
        e.focusedId = b.id
        e.lastFocusedId = b.id
        val tasks = visible.filter { it.type == BlockType.TASK }
        fun did(what: String) { log.append("\n    ").append(what).append(" @").append(i) }
        when (r.nextInt(18)) {
            0, 1, 2 -> listOf("a", "b c", "ñ ", "xyz").random(r).let { did("type '$it' at $at"); e.type(b, it, at); return it }
            3, 4, 5 -> { did("enter at $at"); e.type(b, "\n", at) }
            6 -> { did("backspace at start"); b.value = b.value.copy(selection = TextRange(0)); e.onBackspaceAtStart(b) }
            7 -> listOf(BlockType.TASK, BlockType.BULLET, BlockType.NUMBERED, BlockType.QUOTE, BlockType.CODE, BlockType.TOGGLE).random(r).let { did("toggle $it"); e.toggleType(it) }
            8 -> { did("heading"); e.cycleHeading() }
            9 -> { did("indent"); e.indentFocused() }
            10 -> { did("outdent"); e.outdentFocused() }
            11 -> tasks.randomOrNull(r)?.let { e.checkedToBottom = r.nextBoolean(); did("tick ${e.blocks.indexOf(it)} bottom=${e.checkedToBottom}"); e.toggleChecked(it) }
            12 -> tasks.filter { e.hasSubtasks(it) }.randomOrNull(r)?.let { did("fold ${e.blocks.indexOf(it)}"); e.toggleFold(it) }
            13 -> visible.filter { it.type == BlockType.TOGGLE }.randomOrNull(r)?.let { did("collapse ${e.blocks.indexOf(it)}"); e.toggleCollapsed(it) }
            14 -> if (tasks.size > 1) {
                val (from, to) = tasks.shuffled(r)
                val into = r.nextInt(3) == 0
                did("move ${e.blocks.indexOf(from)} to ${e.blocks.indexOf(to)} into=$into")
                if (into) e.moveInto(from, to) else e.moveItem(from, to, r.nextBoolean())
            }
            15 -> { did("divider"); e.insertDivider() }
            16 -> { did("images"); e.insertImages(listOf("p.jpg", "q.jpg").take(1 + r.nextInt(2))) }
            // Inside code marks are text ("2. q"), which reads the same but is a list once it is no code: see EditorListsTest.
            17 -> (if (b.type == BlockType.CODE) pastes.first() else pastes.random(r)).let { p ->
                did("paste ${p.replace("\n", "⏎")} at $at")
                e.type(b, p, at)
                // The letters of the Markdown itself (<details>…) are no text.
                return p.replace(Regex("</?(details|summary)>"), "")
            }
        }
        return ""
    }

    @Test fun nothingIsLostAndTheNoteComesBackAsItWasOnScreen() {
        val failures = LinkedHashMap<String, String>()
        for (seed in 0 until 6_000) {
            val r = Random(seed)
            val start = starts[seed % starts.size]
            val e = BlockEditorState(start)
            val log = StringBuilder("seed $seed, from «${start.replace("\n", "⏎")}»")
            for (n in 0 until 25) {
                val before = e.letters()
                val shown = e.screen()
                val added = step(e, r, log) ?: break
                val expected = (before + added.filter { it.isLetter() }.toList()).sorted()
                val kind = log.lines().last().trim().substringBefore(' ')
                if (e.letters() != expected) {
                    failures.putIfAbsent("letters after $kind", "$log\n  before $shown\n  now ${e.screen()}")
                    break
                }
                val back = BlockEditorState(e.toMarkdown()).screen()
                if (back != e.screen()) {
                    failures.putIfAbsent("screen after $kind", "$log\n  screen  ${e.screen()}\n  back    $back\n  markdown «${e.toMarkdown().replace("\n", "⏎")}»")
                    break
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.entries.joinToString("\n\n") { "${it.key}: ${it.value}" })
    }
}
