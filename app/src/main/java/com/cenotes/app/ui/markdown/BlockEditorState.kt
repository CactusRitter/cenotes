package com.cenotes.app.ui.markdown

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

enum class BlockType { PARAGRAPH, H1, H2, H3, TASK, BULLET, NUMBERED, QUOTE, CODE, DIVIDER, IMAGE, TOGGLE }

/** How many collapsible blocks can sit inside one another. */
const val MaxToggleDepth = 3

/** Blocks that continue on Enter. */
private val ContinuingTypes = setOf(BlockType.TASK, BlockType.BULLET, BlockType.NUMBERED, BlockType.QUOTE)

/** Blocks whose text goes on when a pasted line of the same kind meets it. */
private val JoinableTypes = ContinuingTypes + BlockType.PARAGRAPH

/** Blocks of one line of text, where one can go on writing. */
private val WrittenTypes = setOf(
    BlockType.PARAGRAPH, BlockType.H1, BlockType.H2, BlockType.H3, BlockType.TASK, BlockType.BULLET, BlockType.NUMBERED, BlockType.QUOTE,
)

/** Blocks that can be nested (sub-tasks, sub-bullets). */
val NestableTypes = setOf(BlockType.TASK, BlockType.BULLET, BlockType.NUMBERED)

const val MaxIndent = 4

/** One piece of the note as the user sees it: a paragraph, a heading, a checkbox item, an image… */
@Stable
class EditorBlock(
    val id: Long,
    type: BlockType,
    checked: Boolean = false,
    indent: Int = 0,
    value: TextFieldValue = TextFieldValue(""),
    imageName: String = "",
    small: Boolean = false,
) {
    private var kind by mutableStateOf(type)
    var type: BlockType
        get() = kind
        set(new) {
            if (new != kind) {
                mark = ""
                first = 0
                collapsed = false // what was closed was the other kind of line
            }
            kind = new
        }

    /**
     * How the note wrote this kind of block, when it is not the usual way ("+" or "*" for a bullet, "####" for a heading,
     * the language of a block of code), so that editing one line of a note does not rewrite the others.
     */
    var mark = ""

    /** For a NUMBERED block that starts a list: the number it starts at, when it is not 1 ("2024. A good year"). */
    var first by mutableStateOf(0)
    var checked by mutableStateOf(checked)
    var indent by mutableStateOf(indent)
    /** Text with inline Markdown (`**bold**`…); the markers are hidden on screen. */
    var value by mutableStateOf(value)
    /** For IMAGE blocks: file name inside the app's image folder. */
    var imageName by mutableStateOf(imageName)
    /** For IMAGE blocks: thumbnail (true) or wide (false). */
    var small by mutableStateOf(small)
    /** How many collapsible blocks this one is inside (0 = none). Its lines follow the TOGGLE they belong to. */
    var depth by mutableStateOf(0)
    /** For TOGGLE blocks: its lines are hidden. */
    var collapsed by mutableStateOf(false)
}

/**
 * State of the visual (WYSIWYG) editor. The note is edited as a list of blocks and is
 * converted to and from Markdown, which stays the storage format.
 */
@Stable
class BlockEditorState(markdown: String) {
    private var nextId = 0L
    val blocks = mutableStateListOf<EditorBlock>()

    /** Block that currently has the keyboard (null when the title or nothing is focused). */
    var focusedId by mutableStateOf<Long?>(null)

    /** Last text block that had the keyboard; where images and links go after a dialog/picker. */
    var lastFocusedId by mutableStateOf<Long?>(null)

    /** Block that should receive focus on the next frame (after a split, merge, etc.). */
    var pendingFocus by mutableStateOf<Long?>(null)

    init {
        load(markdown)
    }

    val focused: EditorBlock? get() = blocks.firstOrNull { it.id == focusedId }

    fun onFocus(block: EditorBlock, focused: Boolean) {
        if (focused) {
            focusedId = block.id
            lastFocusedId = block.id
        } else if (focusedId == block.id) {
            focusedId = null
        }
    }

    fun load(markdown: String) {
        blocks.clear()
        blocks += parseBlocks(markdown)
        if (blocks.isEmpty()) blocks += block(BlockType.PARAGRAPH)
        normalizeDepths()
        recomputeParents()
    }

    /**
     * Keeps the collapsible structure valid: a line can only be one level deeper than the collapsible block it
     * follows, never deeper than the line before (so taking a block out of a collapsible takes the rest along).
     */
    fun normalizeDepths() {
        var allowed = 0
        for (b in blocks) {
            if (b.depth > allowed) b.depth = allowed
            if (b.depth < 0) b.depth = 0
            allowed = if (b.type == BlockType.TOGGLE) minOf(b.depth + 1, MaxToggleDepth) else b.depth
        }
    }

    /** Index of the last line inside the collapsible block at [index] (itself when it is empty). */
    fun toggleEnd(index: Int): Int {
        val depth = blocks[index].depth
        var end = index
        while (end + 1 < blocks.size && blocks[end + 1].depth > depth) end++
        return end
    }

    /** Opens or closes a collapsible block. */
    fun toggleCollapsed(block: EditorBlock) {
        block.collapsed = !block.collapsed
        // A closed block hides its lines: the keyboard leaves them for the block's title.
        if (block.collapsed) {
            val index = blocks.indexOf(block)
            val hiddenIds = (index + 1..toggleEnd(index)).map { blocks[it].id }.toSet()
            if (focusedId in hiddenIds) pendingFocus = block.id
        }
    }

    private fun block(type: BlockType, text: String = "", checked: Boolean = false, indent: Int = 0, cursor: Int = 0) =
        EditorBlock(nextId++, type, checked, indent, TextFieldValue(text, TextRange(cursor.coerceIn(0, text.length))))

    // ---- Markdown <-> blocks ----

    private fun parseBlocks(markdown: String): List<EditorBlock> {
        if (markdown.isEmpty()) return emptyList()
        val out = mutableListOf<EditorBlock>()
        val lines = markdown.split('\n')
        var depth = 0 // how many collapsible blocks the current line is inside
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            // A collapsible block: `<details>` (closed) or `<details open>`, then `<summary>Title</summary>`.
            val details = DetailsOpenRegex.matchEntire(line)
            if (details != null) {
                val summary = lines.getOrNull(i + 1)?.let { SummaryRegex.matchEntire(it) }
                out += block(BlockType.TOGGLE, summary?.groupValues?.get(1).orEmpty()).also {
                    it.collapsed = details.groupValues[1].isBlank()
                    it.depth = depth
                }
                depth++
                i += if (summary != null) 2 else 1
                if (lines.getOrNull(i)?.isEmpty() == true) i++ // the blank line written after the title
                continue
            }
            if (DetailsCloseRegex.matches(line)) {
                depth = maxOf(0, depth - 1)
                i++
                continue
            }
            // The blank line written before `</details>`.
            if (line.isEmpty() && depth > 0 && lines.getOrNull(i + 1)?.let { DetailsCloseRegex.matches(it) } == true) {
                i++
                continue
            }
            if (FenceRegex.matches(line)) {
                val language = line.trim().trimStart('`').trim()
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !closesFence(line, lines[i])) code += lines[i++]
                out += block(BlockType.CODE, code.joinToString("\n")).also { it.depth = depth; it.mark = language }
                i++
                continue
            }
            val image = ImageRegex.matchEntire(line)
            val task = TaskRegex.matchEntire(line)
            val heading = HeadingRegex.matchEntire(line)
            val bullet = BulletRegex.matchEntire(line)
            val numbered = NumberedRegex.matchEntire(line)
            val quote = QuoteRegex.matchEntire(line)
            out += when {
                image != null -> EditorBlock(
                    nextId++, BlockType.IMAGE, imageName = image.groupValues[2], small = image.groupValues[1] == "small",
                )
                task != null -> block(
                    BlockType.TASK, task.groupValues[3], task.groupValues[2] != " ",
                    indentLevel(task.groupValues[1]).coerceAtMost(MaxIndent),
                ).also {
                    it.collapsed = task.groupValues[4].isNotEmpty()
                    it.mark = line.trimStart().take(1).takeIf { m -> m != "-" }.orEmpty()
                }
                heading != null -> block(
                    when (heading.groupValues[1].length) { 1 -> BlockType.H1; 2 -> BlockType.H2; else -> BlockType.H3 },
                    heading.groupValues[2],
                ).also { if (heading.groupValues[1].length > 3) it.mark = heading.groupValues[1] }
                RuleRegex.matches(line) -> block(BlockType.DIVIDER)
                bullet != null -> block(
                    BlockType.BULLET, bullet.groupValues[3],
                    indent = indentLevel(bullet.groupValues[1]).coerceAtMost(MaxIndent),
                ).also { it.mark = bullet.groupValues[2].takeIf { m -> m != "-" }.orEmpty() }
                numbered != null -> block(
                    BlockType.NUMBERED, numbered.groupValues[4],
                    indent = indentLevel(numbered.groupValues[1]).coerceAtMost(MaxIndent),
                ).also {
                    it.mark = numbered.groupValues[3].takeIf { m -> m != "." }.orEmpty()
                    // Only the first of a list says where it starts; the others just follow.
                    if (!continuesList(out, it.indent, depth)) it.first = numbered.groupValues[2].toIntOrNull()?.takeIf { n -> n != 1 } ?: 0
                }
                quote != null -> block(BlockType.QUOTE, quote.groupValues[1])
                else -> block(BlockType.PARAGRAPH, line)
            }.also { it.depth = depth }
            i++
        }
        return out
    }

    /** Whether a numbered line at [indent] that comes after [blocks] goes on with their numbering. */
    private fun continuesList(blocks: List<EditorBlock>, indent: Int, depth: Int): Boolean {
        for (b in blocks.asReversed()) {
            if (b.depth != depth || b.type !in NestableTypes || b.indent < indent) return false
            if (b.indent == indent && b.type == BlockType.NUMBERED) return true
        }
        return false
    }

    fun toMarkdown(): String {
        // Numbering restarts per nesting level, like in any word processor.
        val counters = IntArray(MaxIndent + 1)
        val out = mutableListOf<String>()
        var open = 0 // collapsible blocks written and not closed yet
        fun close() {
            out += ""
            out += "</details>"
            open--
        }
        for ((i, b) in blocks.withIndex()) {
            while (open > b.depth) close()
            if (b.type == BlockType.TOGGLE) {
                counters.fill(0)
                out += if (b.collapsed) "<details>" else "<details open>"
                out += "<summary>${b.value.text}</summary>"
                out += ""
                open++
                continue
            }
            out += line(b, counters, blocks.getOrNull(i - 1)) +
                if (b.type == BlockType.TASK && b.collapsed && hasSubtasks(b)) FoldMark else ""
        }
        while (open > 0) close()
        return out.joinToString("\n").trimEnd('\n').let { if (it.isBlank()) "" else it }
    }

    private fun line(b: EditorBlock, counters: IntArray, before: EditorBlock?): String {
            val text = b.value.text
            val pad = "  ".repeat(b.indent)
            count(b, counters, before)
            return when (b.type) {
                BlockType.PARAGRAPH -> text
                BlockType.H1 -> "# $text"
                BlockType.H2 -> "## $text"
                BlockType.H3 -> "${b.mark.ifEmpty { "###" }} $text"
                BlockType.TASK -> "$pad${b.mark.ifEmpty { "-" }} [${if (b.checked) "x" else " "}] $text"
                BlockType.BULLET -> "$pad${b.mark.ifEmpty { "-" }} $text"
                BlockType.NUMBERED -> "$pad${counters[b.indent]}${b.mark.ifEmpty { "." }} $text"
                BlockType.QUOTE -> "> $text"
                BlockType.CODE -> fenceFor(text).let { "$it${b.mark}\n$text\n$it" }
                BlockType.DIVIDER -> "---"
                BlockType.IMAGE -> "![${if (b.small) "small" else ""}](${b.imageName})"
                BlockType.TOGGLE -> text // written by toMarkdown itself
            }
    }

    /** Moves the numbering of each nesting level on past [b]. */
    private fun count(b: EditorBlock, counters: IntArray, before: EditorBlock?) {
        // A list after a collapsible block does not go on with the numbers of the one inside it.
        if (before != null && before.depth != b.depth) counters.fill(0)
        if (b.type == BlockType.NUMBERED) {
            counters[b.indent] = if (counters[b.indent] == 0 && b.first > 0) b.first else counters[b.indent] + 1
        } else if (b.type !in NestableTypes) {
            counters.fill(0)
            return
        }
        // Under the next item the sub-items count from the start again.
        for (l in b.indent + 1..MaxIndent) counters[l] = 0
    }

    /** Number shown in front of each NUMBERED block (per nesting level). */
    fun numberLabels(): Map<Long, Int> {
        val counters = IntArray(MaxIndent + 1)
        val labels = HashMap<Long, Int>()
        blocks.forEachIndexed { i, b ->
            count(b, counters, blocks.getOrNull(i - 1))
            if (b.type == BlockType.NUMBERED) labels[b.id] = counters[b.indent]
        }
        return labels
    }

    // ---- Editing ----

    fun onValueChange(block: EditorBlock, new: TextFieldValue) {
        val index = blocks.indexOf(block)
        if (index < 0) return

        if (block.type == BlockType.CODE) {
            // Inside code, Enter is a normal line break; Enter on an empty last line leaves the block.
            if (new.text.endsWith("\n\n") && new.selection.start == new.text.length) {
                block.value = TextFieldValue(new.text.dropLast(2), TextRange(new.text.length - 2))
                insertAfter(index, block(BlockType.PARAGRAPH).also { it.depth = block.depth })
            } else {
                block.value = new
            }
            return
        }

        if ('\n' in new.text && pasteLines(index, block, new)) return

        if ('\n' in new.text) {
            val parts = new.text.split('\n').toMutableList()
            // Enter right after a bold/italic word: the hidden closing markers stay with that word.
            for (p in 1 until parts.size) {
                val lead = parts[p].takeWhile { it in "*_~`" }
                if (lead.isNotEmpty() && parts[p - 1].contains(lead)) {
                    parts[p - 1] += lead
                    parts[p] = parts[p].drop(lead.length)
                }
            }
            // Enter on an empty list item: first step out of a sub-list, then end the list.
            if (parts.size == 2 && parts.all { it.isEmpty() } && block.type in ContinuingTypes) {
                if (block.indent > 0) {
                    block.indent--
                } else {
                    block.type = BlockType.PARAGRAPH
                    block.checked = false
                }
                block.value = TextFieldValue("")
                recomputeParents()
                return
            }
            val empty = parts.size == 2 && parts.all { it.isEmpty() }
            // Enter on an empty collapsible title: it becomes a normal line (and its lines step out).
            if (empty && block.type == BlockType.TOGGLE) {
                block.type = BlockType.PARAGRAPH
                block.value = TextFieldValue("")
                recomputeParents()
                return
            }
            // Enter on an empty last line inside a collapsible block: the next lines go after the block.
            if (empty && block.type == BlockType.PARAGRAPH && block.depth > 0 &&
                (blocks.getOrNull(index + 1)?.depth ?: 0) < block.depth
            ) {
                block.depth--
                block.value = TextFieldValue("")
                recomputeParents()
                return
            }
            val nextType = if (block.type in ContinuingTypes) block.type else BlockType.PARAGRAPH
            // After an open collapsible title, the new line goes inside it; after a closed one, after all its lines.
            var insertAt = index + 1
            var depth = block.depth
            if (block.type == BlockType.TOGGLE) {
                if (block.collapsed) insertAt = toggleEnd(index) + 1 else depth = block.depth + 1
            }
            // After a folded item, the new one goes after its hidden sub-items (not in between).
            if (block.type == BlockType.TASK && block.collapsed && hasSubtasks(block)) {
                insertAt = maxOf(index, descendants(index).last) + 1
            }
            block.value = TextFieldValue(parts[0], TextRange(parts[0].length))
            var last: EditorBlock? = null
            parts.drop(1).forEach { text ->
                val nb = block(nextType, text, indent = if (nextType in NestableTypes) block.indent else 0)
                nb.depth = depth
                applyShortcut(nb)
                blocks.add(insertAt++, nb)
                last = nb
            }
            // Plain Enter: cursor at the start of the new line. Paste: at the end of what was pasted.
            val target = last!!
            if (parts.size > 2) target.value = target.value.copy(selection = TextRange(target.value.text.length))
            pendingFocus = target.id
            recomputeParents()
            return
        }

        block.value = new
        applyShortcut(block)
    }

    /**
     * Several lines put into [block] at once (pasted, not Enter): they are read as Markdown, so lists, checkboxes and
     * blocks of code come in as such. In a list, plain lines become items of it. False if this was only an Enter.
     */
    private fun pasteLines(index: Int, block: EditorBlock, new: TextFieldValue): Boolean {
        val old = block.value
        val before = old.text.take(old.selection.min)
        val after = old.text.drop(old.selection.max)
        if (new.text.length < before.length + after.length || !new.text.startsWith(before) || !new.text.endsWith(after)) return false
        val pasted = new.text.substring(before.length, new.text.length - after.length)
        // One line and a break at its end is an Enter (the keyboard may finish or correct the word at the same time).
        if ('\n' !in pasted.trim('\n')) return false

        val inList = block.type in ContinuingTypes
        val items = parseBlocks(pasted.trimEnd('\n')).toMutableList()
        items.forEach { b ->
            if (b.type == BlockType.PARAGRAPH) applyShortcut(b) // "[ ] milk", without its dash
            if (inList && b.type == BlockType.PARAGRAPH && b.depth == 0) {
                b.type = block.type
                if (block.type in NestableTypes) b.indent = block.indent
            }
        }
        // Blank lines between pasted lines would be empty checkboxes.
        if (inList) items.removeAll { it.type == block.type && it.value.text.isBlank() }
        if (items.isEmpty()) return false

        // Where they go, as after an Enter: inside an open collapsible title, after everything of a closed one.
        var insertAt = index + 1
        var depth = block.depth
        if (block.type == BlockType.TOGGLE) {
            if (block.collapsed) insertAt = toggleEnd(index) + 1 else depth = block.depth + 1
        }
        if (block.type == BlockType.TASK && block.collapsed && hasSubtasks(block)) insertAt = maxOf(index, descendants(index).last) + 1
        items.forEach { it.depth += depth }

        val lead = items.first()
        when {
            // Pasted in an empty line: what is pasted takes its place.
            old.text.isEmpty() && block.type != BlockType.TOGGLE -> {
                blocks.removeAt(index)
                insertAt = index
            }
            // The first line goes on with the one the cursor was in (unless what was pasted begins with a line break).
            (lead.type == block.type && lead.type in JoinableTypes || lead.type == BlockType.PARAGRAPH && lead.depth == depth) &&
                !(inList && pasted.startsWith('\n')) -> {
                val text = before + lead.value.text
                block.value = TextFieldValue(text, TextRange(text.length))
                items.removeAt(0)
            }
            else -> block.value = TextFieldValue(before, TextRange(before.length))
        }
        blocks.addAll(insertAt, items)

        // What was after the cursor goes after what was pasted, and the cursor stays in between.
        val last = items.lastOrNull() ?: block
        val target = if (last.type in WrittenTypes) last else block(BlockType.PARAGRAPH).also {
            it.depth = last.depth
            blocks.add(blocks.indexOf(last) + 1, it)
        }
        val cursor = target.value.text.length
        target.value = TextFieldValue(target.value.text + after, TextRange(cursor))
        pendingFocus = target.id
        recomputeParents()
        return true
    }

    /** Markdown shortcuts typed at the start of a line turn into real formatting. */
    private fun applyShortcut(block: EditorBlock) {
        val text = block.value.text
        fun convert(prefixLen: Int, type: BlockType, checked: Boolean = false) {
            block.type = type
            block.checked = checked
            if (type !in NestableTypes) block.indent = 0
            val rest = text.substring(prefixLen)
            block.value = TextFieldValue(rest, TextRange((block.value.selection.start - prefixLen).coerceIn(0, rest.length)))
            recomputeParents()
        }
        val taskPrefix = Regex("""^(?:[-*+]\s+)?\[( |x|X)?]\s""").find(text)
        val numberPrefix = Regex("""^\d+[.)]\s""").find(text)
        when (block.type) {
            BlockType.PARAGRAPH -> when {
                taskPrefix != null -> convert(taskPrefix.value.length, BlockType.TASK, taskPrefix.groupValues[1].isNotBlank())
                text.startsWith("### ") -> convert(4, BlockType.H3)
                text.startsWith("## ") -> convert(3, BlockType.H2)
                text.startsWith("# ") -> convert(2, BlockType.H1)
                Regex("""^[-*+]\s""").containsMatchIn(text) -> convert(2, BlockType.BULLET)
                numberPrefix != null -> convert(numberPrefix.value.length, BlockType.NUMBERED)
                text.startsWith("> ") -> convert(2, BlockType.QUOTE)
                text.startsWith("```") && '`' !in text.drop(3) -> convert(3, BlockType.CODE)
                text == "---" -> {
                    block.type = BlockType.DIVIDER
                    block.value = TextFieldValue("")
                    val index = blocks.indexOf(block)
                    if (index >= 0) insertAfter(index, block(BlockType.PARAGRAPH).also { it.depth = block.depth })
                }
            }
            // "- " already became a bullet; typing "[ ] " right after makes it a checkbox.
            BlockType.BULLET -> Regex("""^\[( |x|X)?]\s""").find(text)?.let {
                convert(it.value.length, BlockType.TASK, it.groupValues[1].isNotBlank())
            }
            else -> Unit
        }
    }

    private fun insertAfter(index: Int, block: EditorBlock) {
        blocks.add(index + 1, block)
        pendingFocus = block.id
    }

    /** Backspace with the cursor at the very start of a block. Returns true if it was handled. */
    fun onBackspaceAtStart(block: EditorBlock): Boolean {
        if (block.value.selection != TextRange(0)) return false
        val index = blocks.indexOf(block)
        if (index < 0) return false
        if (block.indent > 0) {
            block.indent--
            recomputeParents()
            return true
        }
        if (block.type != BlockType.PARAGRAPH) {
            // First backspace removes the formatting (checkbox, bullet…), like in Notion.
            if (block.type == BlockType.CODE) {
                codeTo(block, BlockType.PARAGRAPH)
                return true
            }
            block.type = BlockType.PARAGRAPH
            block.checked = false
            recomputeParents()
            return true
        }
        if (index == 0) return false
        // The line above is inside something closed: it opens first, or this text would vanish into it.
        if (blocks[index - 1].id in hiddenIds()) {
            for (i in 0 until index) {
                val b = blocks[i]
                val end = if (b.type == BlockType.TOGGLE) toggleEnd(i) else descendants(i).last
                if (b.collapsed && end >= index - 1) b.collapsed = false
            }
            return true
        }
        val prev = blocks[index - 1]
        when (prev.type) {
            BlockType.DIVIDER -> {
                blocks.removeAt(index - 1)
                return true
            }
            // Images are only removed on purpose, from their own menu.
            BlockType.IMAGE -> return true
            else -> Unit
        }
        val join = prev.value.text.length
        prev.value = TextFieldValue(prev.value.text + block.value.text, TextRange(join))
        blocks.removeAt(index)
        pendingFocus = prev.id
        recomputeParents()
        return true
    }

    // ---- Checklists with sub-tasks ----

    /** Indices of the blocks nested under [index] (deeper indent, directly below it). */
    private fun descendants(index: Int): IntRange {
        val parent = blocks[index]
        var end = index
        while (end + 1 < blocks.size && blocks[end + 1].type in NestableTypes && blocks[end + 1].indent > parent.indent &&
            blocks[end + 1].depth == parent.depth
        ) end++
        return index + 1..end
    }

    /** Whether the item has sub-items below it (what makes it a dropdown). */
    fun hasSubtasks(block: EditorBlock): Boolean {
        val index = blocks.indexOf(block)
        return index >= 0 && !descendants(index).isEmpty()
    }

    /** Sub-tasks done and in total under [block], at any depth. */
    fun subtaskProgress(block: EditorBlock): Pair<Int, Int> {
        val index = blocks.indexOf(block)
        if (index < 0) return 0 to 0
        val tasks = descendants(index).map { blocks[it] }.filter { it.type == BlockType.TASK }
        return tasks.count { it.checked } to tasks.size
    }

    /** Folds or unfolds an item with sub-items. */
    fun toggleFold(block: EditorBlock) {
        block.collapsed = !block.collapsed
        if (block.collapsed) {
            val index = blocks.indexOf(block)
            if (index >= 0 && focusedId in descendants(index).map { blocks[it].id }.toSet()) pendingFocus = block.id
        }
    }

    /** Settings → Notes: ticked items sink to the end of their list, and unticked ones come back up (like Keep). */
    var checkedToBottom = false

    /** Ticking a task ticks all its sub-tasks; the parents then follow their children. */
    fun toggleChecked(block: EditorBlock) {
        val index = blocks.indexOf(block)
        if (index < 0) return
        val checked = !block.checked
        block.checked = checked
        for (i in descendants(index)) if (blocks[i].type == BlockType.TASK) blocks[i].checked = checked
        recomputeParents()
        if (checkedToBottom) sortChecked()
    }

    /**
     * Within every run of tasks that sit next to each other at the same level, the unticked ones go first and the ticked
     * ones last, each keeping its order and taking its sub-tasks along. Sub-task lists are sorted the same way.
     */
    private fun sortChecked() {
        val sorted = arrange(blocks.toList())
        if (sorted.map { it.id } != blocks.map { it.id }) {
            blocks.clear()
            blocks.addAll(sorted)
        }
    }

    /** One item of a list together with the items nested under it. */
    private class ListItem(val head: EditorBlock, val nested: List<EditorBlock>)

    private fun arrange(list: List<EditorBlock>): List<EditorBlock> {
        if (list.isEmpty()) return list
        val base = list.minOf { if (it.type in NestableTypes) it.indent else 0 }
        val units = mutableListOf<ListItem>()
        var i = 0
        while (i < list.size) {
            val head = list[i]
            var end = i
            if (head.type in NestableTypes && head.indent == base) {
                while (end + 1 < list.size && list[end + 1].type in NestableTypes && list[end + 1].indent > base &&
                    list[end + 1].depth == head.depth
                ) end++
            }
            units += ListItem(head, arrange(list.subList(i + 1, end + 1)))
            i = end + 1
        }
        val result = mutableListOf<EditorBlock>()
        val run = mutableListOf<ListItem>()
        fun flush() {
            (run.filterNot { it.head.checked } + run.filter { it.head.checked }).forEach { result += it.head; result += it.nested }
            run.clear()
        }
        for (u in units) {
            if (u.head.type == BlockType.TASK && u.head.indent == base) {
                // A list inside a collapsible block and one outside it are sorted apart.
                if (run.isNotEmpty() && run.first().head.depth != u.head.depth) flush()
                run += u
            } else {
                flush()
                result += u.head
                result += u.nested
            }
        }
        flush()
        return result
    }

    /**
     * Moves [block] (with the items nested under it) next to [target]: just before it, or after it and its own
     * nested items. The moved item takes the target's level. Used when an item is dragged by its handle.
     */
    fun moveItem(block: EditorBlock, target: EditorBlock, after: Boolean) {
        if (block.id == target.id) return
        val from = blocks.indexOf(block)
        if (from < 0) return
        val last = maxOf(from, descendants(from).last)
        if (blocks.indexOf(target) in from..last) return
        val unit = blocks.subList(from, last + 1).toList()
        repeat(unit.size) { blocks.removeAt(from) }
        val t = blocks.indexOf(target)
        if (t < 0) {
            blocks.addAll(from, unit)
            return
        }
        val at = if (after) maxOf(t, descendants(t).last) + 1 else t
        val shift = target.indent - block.indent
        unit.forEach {
            it.indent = (it.indent + shift).coerceIn(0, MaxIndent)
            it.depth = target.depth
        }
        blocks.addAll(at, unit)
        recomputeParents()
    }

    /**
     * Moves [block] (with its sub-items) into [target] as its last sub-item. Used when an item is dropped on a folded
     * item. The fold stays as the user left it.
     */
    fun moveInto(block: EditorBlock, target: EditorBlock) {
        if (block.id == target.id) return
        val from = blocks.indexOf(block)
        if (from < 0) return
        val last = maxOf(from, descendants(from).last)
        if (blocks.indexOf(target) in from..last) return
        if (target.indent >= MaxIndent) {
            moveItem(block, target, after = true)
            return
        }
        val unit = blocks.subList(from, last + 1).toList()
        repeat(unit.size) { blocks.removeAt(from) }
        val t = blocks.indexOf(target)
        if (t < 0) {
            blocks.addAll(from, unit)
            return
        }
        val at = maxOf(t, descendants(t).last) + 1
        val shift = target.indent + 1 - block.indent
        unit.forEach {
            it.indent = (it.indent + shift).coerceIn(0, MaxIndent)
            it.depth = target.depth
        }
        blocks.addAll(at, unit)
        recomputeParents()
    }

    /**
     * The checklist item next to [block] at its own level (above when [up], else below), skipping sub-items; null at the
     * start or end of its list. Lets TalkBack move items without dragging.
     */
    fun siblingTask(block: EditorBlock, up: Boolean): EditorBlock? {
        val index = blocks.indexOf(block)
        if (index < 0) return null
        var i = index
        while (true) {
            i += if (up) -1 else 1
            val b = blocks.getOrNull(i) ?: return null
            if (b.type != BlockType.TASK || b.depth != block.depth || b.indent < block.indent) return null
            if (b.indent == block.indent) return b
        }
    }

    /** A task with sub-tasks is done exactly when all of its sub-tasks are done. */
    fun recomputeParents() {
        normalizeDepths()
        for (i in blocks.indices.reversed()) {
            val b = blocks[i]
            if (b.type != BlockType.TASK) continue
            val children = descendants(i).map { blocks[it] }.filter { it.type == BlockType.TASK }
            if (children.isNotEmpty()) b.checked = children.all { it.checked }
            if (descendants(i).isEmpty()) b.collapsed = false // nothing left to fold
        }
    }

    fun canIndent(block: EditorBlock?): Boolean {
        if (block == null || block.type !in NestableTypes || block.indent >= MaxIndent) return false
        val index = blocks.indexOf(block)
        val prev = blocks.getOrNull(index - 1) ?: return false
        // A sub-item needs an item above it, at most one level shallower.
        return prev.type in NestableTypes && prev.indent >= block.indent && prev.depth == block.depth
    }

    fun indentFocused() {
        val b = focused ?: return
        if (!canIndent(b)) return
        b.indent++
        recomputeParents()
    }

    fun outdentFocused() {
        val b = focused ?: return
        if (b.indent == 0) return
        b.indent--
        recomputeParents()
    }

    // ---- Toolbar ----

    /** Switch the focused block to [type], or back to plain text if it already is. */
    fun toggleType(type: BlockType) {
        val b = focused ?: return
        // Collapsible blocks go at most MaxToggleDepth deep.
        if (type == BlockType.TOGGLE && b.type != BlockType.TOGGLE && b.depth >= MaxToggleDepth) return
        if (b.type == BlockType.CODE && type != BlockType.TOGGLE) {
            codeTo(b, if (type == BlockType.CODE) BlockType.PARAGRAPH else type)
            return
        }
        b.type = if (b.type == type) BlockType.PARAGRAPH else type
        b.checked = false
        if (b.type !in NestableTypes) b.indent = 0
        if (b.type == BlockType.TOGGLE) {
            b.collapsed = false
            // A title is one line.
            if ('\n' in b.value.text) b.value = TextFieldValue(b.value.text.replace('\n', ' '), b.value.selection)
        }
        if (b.type == BlockType.BULLET) applyShortcut(b) // "[ ] milk" with a bullet is a checkbox
        recomputeParents()
    }

    /**
     * Code is the only block with several lines: as anything else each line is a block of its own. Plain lines are read as
     * Markdown, which is what they are from then on; the cursor stays where it was.
     */
    private fun codeTo(block: EditorBlock, type: BlockType) {
        val index = blocks.indexOf(block)
        if (index < 0) return
        fun parts(text: String): List<EditorBlock> {
            val lines = text.split('\n')
            return when {
                type in ContinuingTypes -> lines.map { line -> block(type, line).also(::applyShortcut) } // "- [ ] x" is a checkbox
                type == BlockType.PARAGRAPH -> parseBlocks(text).ifEmpty { listOf(block(type)) }
                else -> listOf(block(type, lines[0])) + if (lines.size > 1) parseBlocks(lines.drop(1).joinToString("\n")) else emptyList()
            }
        }
        val new = parts(block.value.text)
        val upTo = parts(block.value.text.take(block.value.selection.start))
        new.forEach { it.depth += block.depth }
        blocks.removeAt(index)
        blocks.addAll(index, new)
        new.getOrNull(upTo.lastIndex)?.takeIf { it.type in WrittenTypes }?.let {
            it.value = it.value.copy(selection = TextRange(upTo.last().value.text.length.coerceAtMost(it.value.text.length)))
            pendingFocus = it.id
        }
        recomputeParents()
    }

    /** Whether a block is hidden because a collapsible block it is inside is closed. */
    fun hiddenIds(): Set<Long> {
        val hidden = HashSet<Long>()
        var closedAt = Int.MAX_VALUE // depth of the closed collapsible block being skipped
        for (b in blocks) {
            if (b.depth > closedAt) {
                hidden += b.id
                continue
            }
            closedAt = if (b.type == BlockType.TOGGLE && b.collapsed) b.depth else Int.MAX_VALUE
        }
        // Sub-items of a folded checklist item.
        for ((i, b) in blocks.withIndex()) {
            if (b.type == BlockType.TASK && b.collapsed && b.id !in hidden) {
                for (j in descendants(i)) hidden += blocks[j].id
            }
        }
        return hidden
    }

    /** Puts a dividing line under the line being written, and a new line after it. */
    fun insertDivider() {
        val b = focused ?: return
        var index = blocks.indexOf(b)
        if (index < 0) return
        var depth = b.depth
        if (b.type == BlockType.TOGGLE) {
            if (b.collapsed) index = toggleEnd(index) else depth++
        }
        // Under a folded item: after what it hides, not in between.
        if (b.type == BlockType.TASK && b.collapsed) index = maxOf(index, descendants(index).last)
        blocks.add(index + 1, block(BlockType.DIVIDER).also { it.depth = depth })
        insertAfter(index + 1, block(BlockType.PARAGRAPH).also { it.depth = depth })
        recomputeParents()
    }

    /** "H": text → H1 → H2 → H3 → text. */
    fun cycleHeading() {
        val b = focused ?: return
        if (b.type == BlockType.CODE) {
            codeTo(b, BlockType.H1)
            return
        }
        b.type = when (b.type) {
            BlockType.H1 -> BlockType.H2
            BlockType.H2 -> BlockType.H3
            BlockType.H3 -> BlockType.PARAGRAPH
            else -> BlockType.H1
        }
        b.checked = false
        b.indent = 0
        recomputeParents()
    }

    /** Adds [text] as lines of their own right after [block] (the text read in a picture goes under it). */
    fun insertTextAfter(block: EditorBlock, text: String) {
        val index = blocks.indexOf(block)
        if (index < 0) return
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return
        val added = lines.map { block(BlockType.PARAGRAPH, it, cursor = it.length).also { b -> b.depth = block.depth } }
        blocks.addAll(index + 1, added)
        pendingFocus = added.last().id
    }

    /**
     * Puts dictated [text] where the cursor was in block [id] (or at the end of the last line of text), with a space
     * before it when needed, and gives that line the keyboard again.
     */
    fun insertText(id: Long?, text: String) {
        if (text.isBlank()) return
        val b = blocks.firstOrNull { it.id == id }
            ?: blocks.lastOrNull { it.type != BlockType.IMAGE && it.type != BlockType.DIVIDER } ?: return
        val v = b.value
        val s = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val e = maxOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val before = v.text.substring(0, s)
        val insert = (if (before.isNotEmpty() && !before.endsWith(" ")) " " else "") + text.trim()
        b.value = TextFieldValue(before + insert + v.text.substring(e), TextRange(s + insert.length))
        pendingFocus = b.id
    }

    fun editFocused(transform: (TextFieldValue) -> TextFieldValue) {
        val b = focused ?: return
        b.value = transform(b.value)
    }

    /** Replaces the selection of block [id] with a Markdown link. */
    fun insertLink(id: Long, selection: TextRange, label: String, url: String) {
        val b = blocks.firstOrNull { it.id == id } ?: return
        val t = b.value.text
        val start = minOf(selection.start, selection.end).coerceIn(0, t.length)
        val end = maxOf(selection.start, selection.end).coerceIn(0, t.length)
        val md = "[${label.ifBlank { url }}]($url)"
        b.value = TextFieldValue(t.substring(0, start) + md + t.substring(end), TextRange(start + md.length))
        pendingFocus = b.id
    }

    // ---- Images ----

    /**
     * Inserts images below the block the user was writing in. Images never go inside a list:
     * if that block is part of a list, they go below the whole list.
     */
    fun insertImages(names: List<String>) {
        if (names.isEmpty()) return
        var index = blocks.indexOfFirst { it.id == lastFocusedId }.takeIf { it >= 0 } ?: blocks.lastIndex
        if (blocks[index].type in ContinuingTypes) {
            val d = blocks[index].depth
            while (index + 1 < blocks.size && blocks[index + 1].type in ContinuingTypes && blocks[index + 1].depth == d) index++
        }
        var depth = blocks[index].depth
        val anchor = blocks[index]
        // On a collapsible title: inside it when open, after it when closed.
        if (anchor.type == BlockType.TOGGLE) {
            if (anchor.collapsed) index = toggleEnd(index) else depth++
        }
        // Writing in an empty line: the images take its place (the empty line moves below them).
        val insertAt = if (anchor.type == BlockType.PARAGRAPH && anchor.value.text.isEmpty()) index else index + 1
        val small = names.size > 1 // several at once look best as a gallery row
        names.forEachIndexed { i, name ->
            blocks.add(insertAt + i, EditorBlock(nextId++, BlockType.IMAGE, imageName = name, small = small).also { it.depth = depth })
        }
        val after = insertAt + names.size
        val next = blocks.getOrNull(after)
        if (next == null || next.type != BlockType.PARAGRAPH || next.value.text.isNotEmpty() || next.depth != depth) {
            blocks.add(after, block(BlockType.PARAGRAPH).also { it.depth = depth })
        }
        pendingFocus = blocks[after].id
    }

    fun removeImage(block: EditorBlock) {
        blocks.remove(block)
        if (blocks.isEmpty()) blocks += block(BlockType.PARAGRAPH)
    }

    fun imageNames(): List<String> = blocks.filter { it.type == BlockType.IMAGE }.map { it.imageName }

    // ---- Focus helpers ----

    /** Tap on the empty area under the note: continue writing at the end. */
    fun focusEnd() {
        val last = blocks.lastOrNull()
        if (last != null && last.type == BlockType.PARAGRAPH && last.depth == 0) {
            last.value = last.value.copy(selection = TextRange(last.value.text.length))
            pendingFocus = last.id
        } else {
            insertAfter(blocks.lastIndex, block(BlockType.PARAGRAPH))
        }
    }

    fun focusFirst() {
        blocks.firstOrNull { it.type != BlockType.IMAGE && it.type != BlockType.DIVIDER }?.let { pendingFocus = it.id }
    }
}
