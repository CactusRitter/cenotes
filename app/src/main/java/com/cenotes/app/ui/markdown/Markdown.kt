package com.cenotes.app.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/**
 * A small, line-based Markdown dialect for notes: headings, checklists (`- [ ]` / `- [x]`),
 * bullet and numbered lists, quotes, fenced code, rules, and inline bold/italic/strike/code/links.
 * Every block remembers the source line it came from, so checkboxes can be toggled in place.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Task(val checked: Boolean, val text: String, val indent: Int, val line: Int) : MdBlock
    data class Bullet(val text: String, val indent: Int) : MdBlock
    data class Numbered(val number: String, val text: String, val indent: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data object Rule : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Image(val name: String, val small: Boolean) : MdBlock
    /** The title of a collapsible block (its lines follow it, unless it is closed). */
    data class Toggle(val text: String, val collapsed: Boolean) : MdBlock
    data object Blank : MdBlock
}

/** `![small](img_x.jpg)` — the alt text only says how big it is shown. */
internal val ImageRegex = Regex("""^!\[(small)?]\(([^)\s]+)\)\s*$""")

/** File name of the first image in a note (for the thumbnail on its card). */
fun firstImage(source: String): String? =
    source.lineSequence().firstNotNullOfOrNull { ImageRegex.matchEntire(it)?.groupValues?.get(2) }

/** The note without its image lines (for backups that leave pictures out). */
fun withoutImages(source: String): String =
    linesWithCode(source).filterNot { (line, code) -> !code && ImageRegex.matches(line) }.joinToString("\n") { it.first }

/** Every line of the note and whether it belongs to a block of code, where a checkbox or a picture is just text. */
private fun linesWithCode(source: String): List<Pair<String, Boolean>> {
    var opening: String? = null // the line that began the block of code being read
    return source.lines().map { line ->
        val inside = opening
        when {
            inside != null -> (line to true).also { if (closesFence(inside, line)) opening = null }
            FenceRegex.matches(line) -> (line to true).also { opening = line }
            else -> line to false
        }
    }
}

/** Plain text for widgets: no Markdown markers, checkboxes as ☐ / ☑, no images. */
fun markdownToPlainText(source: String): String =
    parseMarkdown(source).mapNotNull { block ->
        when (block) {
            is MdBlock.Task -> "  ".repeat(block.indent) + (if (block.checked) "☑ " else "☐ ") + stripInline(block.text)
            is MdBlock.Bullet -> "  ".repeat(block.indent) + "• " + stripInline(block.text)
            is MdBlock.Numbered -> "  ".repeat(block.indent) + block.number + " " + stripInline(block.text)
            is MdBlock.Heading -> stripInline(block.text)
            is MdBlock.Quote -> stripInline(block.text)
            is MdBlock.Paragraph -> stripInline(block.text)
            is MdBlock.Code -> block.text
            is MdBlock.Toggle -> (if (block.collapsed) "▸ " else "▾ ") + stripInline(block.text)
            MdBlock.Rule, MdBlock.Blank, is MdBlock.Image -> null
        }
    }.joinToString("\n")

private val WrittenLink = Regex("""\[([^\]]+)]\(([^)\s]+)\)""")

/**
 * The note as it is read, to take text out of it: without Markdown marks, with its blank lines, with the lines of the closed
 * blocks too, and with the address of each link beside its name (alone, the name would lose it).
 */
fun markdownToReadingText(source: String): String =
    parseMarkdown(source.lines().joinToString("\n") { if (DetailsOpenRegex.matches(it)) "<details open>" else it }).mapNotNull { block ->
        fun line(text: String) = stripInline(text.replace(WrittenLink) { m -> if (m.groupValues[1] == m.groupValues[2]) m.groupValues[2] else m.groupValues[1] + " (" + m.groupValues[2] + ")" })
        when (block) {
            is MdBlock.Task -> "  ".repeat(block.indent) + (if (block.checked) "☑ " else "☐ ") + line(block.text)
            is MdBlock.Bullet -> "  ".repeat(block.indent) + "• " + line(block.text)
            is MdBlock.Numbered -> "  ".repeat(block.indent) + block.number + " " + line(block.text)
            is MdBlock.Heading -> line(block.text)
            is MdBlock.Quote -> line(block.text)
            is MdBlock.Paragraph -> line(block.text)
            is MdBlock.Toggle -> "▸ " + line(block.text)
            is MdBlock.Code -> block.text
            MdBlock.Rule -> "———"
            MdBlock.Blank -> ""
            is MdBlock.Image -> null
        }
    }.joinToString("\n").trim('\n')

private fun stripInline(text: String): String =
    inlineMarkdown(text, InlineColors(androidx.compose.ui.graphics.Color.Unspecified, androidx.compose.ui.graphics.Color.Unspecified), links = false).text

fun imageNames(source: String): List<String> =
    source.lineSequence().mapNotNull { ImageRegex.matchEntire(it)?.groupValues?.get(2) }.toList()

private val LinkAtRegex = Regex("""\[([^\]\n]+)]\(([^)\s]+)\)|https?://[^\s)]+|www\.[^\s)]+""")

/** The URL of the link the cursor is on (Markdown link or bare address), or null. */
fun linkAt(text: String, cursor: Int): String? {
    for (m in LinkAtRegex.findAll(text)) {
        if (cursor in m.range.first..m.range.last + 1) {
            val url = m.groups[2]?.value ?: m.value
            return if (url.startsWith("www.")) "https://$url" else url
        }
    }
    return null
}

/**
 * A checklist item. A folded item (one with sub-items that is shown closed) ends in an invisible HTML comment, which
 * Markdown viewers ignore; it is group 4 and never part of the text (group 3).
 */
internal val TaskRegex = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s?(.*?)( ?<!--fold-->)?$""")

/** Written at the end of a folded checklist item. */
internal const val FoldMark = " <!--fold-->"
internal val BulletRegex = Regex("""^(\s*)([-*+])\s+(.*)$""")
internal val NumberedRegex = Regex("""^(\s*)(\d+)([.)])\s+(.*)$""")
internal val HeadingRegex = Regex("""^(#{1,6})\s+(.*)$""")
internal val QuoteRegex = Regex("""^>\s?(.*)$""")
internal val RuleRegex = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
/** Starts a block of code. "```a``` b" is a line with some code in it, not the start of a block (it would take the rest of the note along). */
internal val FenceRegex = Regex("""^\s*`{3,}[^`]*$""")

private val FenceMarks = Regex("""^\s*(`{3,})\s*$""")

/** Whether [line] ends the block of code that [opening] began: marks alone, and at least as many (code may have marks in it). */
internal fun closesFence(opening: String, line: String): Boolean {
    val marks = FenceMarks.matchEntire(line)?.groupValues?.get(1) ?: return false
    return marks.length >= opening.trimStart().takeWhile { it == '`' }.length
}

/** The marks to write around [code]: three, or more when it has a line of them itself. */
internal fun fenceFor(code: String): String =
    "`".repeat(maxOf(3, code.lineSequence().maxOf { (FenceMarks.matchEntire(it)?.groupValues?.get(1)?.length ?: 0) + 1 }))

/** A collapsible block, stored the standard way: `<details open>`, `<summary>Title</summary>`, its lines, `</details>`. */
internal val DetailsOpenRegex = Regex("""^\s*<details(\s+open)?\s*>\s*$""", RegexOption.IGNORE_CASE)
internal val SummaryRegex = Regex("""^\s*<summary>(.*)</summary>\s*$""", RegexOption.IGNORE_CASE)
internal val DetailsCloseRegex = Regex("""^\s*</details>\s*$""", RegexOption.IGNORE_CASE)

internal fun indentLevel(spaces: String) = spaces.replace("\t", "    ").length / 2

/** The note's blocks, for showing it outside the editor. Lines inside a closed collapsible block are left out. */
fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.split('\n')
    val blocks = mutableListOf<MdBlock>()
    var depth = 0 // collapsible blocks the line is inside
    var hiddenFrom = Int.MAX_VALUE // depth from which lines are hidden (inside a closed block)
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val details = DetailsOpenRegex.matchEntire(line)
        if (details != null) {
            val summary = lines.getOrNull(i + 1)?.let { SummaryRegex.matchEntire(it) }
            val collapsed = details.groupValues[1].isBlank()
            if (depth < hiddenFrom) {
                blocks += MdBlock.Toggle(summary?.groupValues?.get(1).orEmpty(), collapsed)
                if (collapsed) hiddenFrom = depth + 1
            }
            depth++
            i += if (summary != null) 2 else 1
            continue
        }
        if (DetailsCloseRegex.matches(line)) {
            depth = maxOf(0, depth - 1)
            if (depth < hiddenFrom) hiddenFrom = Int.MAX_VALUE
            i++
            continue
        }
        if (depth >= hiddenFrom) {
            if (FenceRegex.matches(line)) { // skip a whole code block, which may contain anything
                i++
                while (i < lines.size && !closesFence(line, lines[i])) i++
            }
            i++
            continue
        }
        if (FenceRegex.matches(line)) {
            val code = StringBuilder()
            i++
            while (i < lines.size && !closesFence(line, lines[i])) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            blocks += MdBlock.Code(code.toString())
            i++ // closing fence (or end of text)
            continue
        }
        blocks += when {
            line.isBlank() -> MdBlock.Blank
            ImageRegex.matches(line) -> ImageRegex.matchEntire(line)!!.let {
                MdBlock.Image(it.groupValues[2], it.groupValues[1] == "small")
            }
            RuleRegex.matches(line) -> MdBlock.Rule
            else -> TaskRegex.matchEntire(line)?.let {
                MdBlock.Task(it.groupValues[2] != " ", it.groupValues[3], indentLevel(it.groupValues[1]), i)
            } ?: HeadingRegex.matchEntire(line)?.let {
                MdBlock.Heading(it.groupValues[1].length, it.groupValues[2])
            } ?: BulletRegex.matchEntire(line)?.let {
                MdBlock.Bullet(it.groupValues[3], indentLevel(it.groupValues[1]))
            } ?: NumberedRegex.matchEntire(line)?.let {
                MdBlock.Numbered(it.groupValues[2] + it.groupValues[3], it.groupValues[4], indentLevel(it.groupValues[1]))
            } ?: QuoteRegex.matchEntire(line)?.let {
                MdBlock.Quote(it.groupValues[1])
            } ?: MdBlock.Paragraph(line)
        }
        i++
    }
    // Trailing blank lines add nothing when rendering.
    while (blocks.lastOrNull() == MdBlock.Blank) blocks.removeAt(blocks.lastIndex)
    return blocks
}

data class TaskStats(val done: Int, val total: Int)

fun taskStats(source: String): TaskStats {
    var done = 0
    var total = 0
    linesWithCode(source).forEach { (line, code) ->
        if (!code) TaskRegex.matchEntire(line)?.let {
            total++
            if (it.groupValues[2] != " ") done++
        }
    }
    return TaskStats(done, total)
}

/** Plain text for sharing: drops the most noisy markers but keeps checkboxes readable. */
fun markdownToShareText(source: String): String =
    linesWithCode(source)
        .filterNot { (line, code) -> !code && ImageRegex.matches(line) } // images are shared as files, not as text
        .filterNot { (line, code) -> !code && (DetailsOpenRegex.matches(line) || DetailsCloseRegex.matches(line)) } // a collapsible block: just its title
        .joinToString("\n") { (line, code) ->
            if (code) return@joinToString line
            SummaryRegex.matchEntire(line)?.let { return@joinToString "▸ " + it.groupValues[1] }
            TaskRegex.matchEntire(line)?.let {
                it.groupValues[1] + (if (it.groupValues[2] == " ") "☐ " else "☑ ") + it.groupValues[3]
            } ?: line
        }

private val InlineRegex = Regex(
    """(\*\*|__)(.+?)\1""" + // 1,2 bold
        """|~~(.+?)~~""" + // 3 strike
        """|`([^`]+)`""" + // 4 code
        """|\[([^\]]+)]\(([^)\s]+)\)""" + // 5,6 link
        """|(?<![\w*])\*(?![\s*])(.+?)(?<!\*)\*(?![\w*])""" + // 7 italic *
        """|(?<![\w_])_(?![\s_])(.+?)(?<!_)_(?![\w_])""" + // 8 italic _
        """|(https?://[^\s)]+)""", // 9 bare URL
)

data class InlineColors(val link: Color, val codeBackground: Color)

/** Renders inline Markdown to styled text. [links] = false keeps links unclickable (for previews). */
fun inlineMarkdown(text: String, colors: InlineColors, links: Boolean = true): AnnotatedString =
    buildAnnotatedString { appendInline(text, colors, links) }

private fun AnnotatedString.Builder.appendInline(text: String, colors: InlineColors, links: Boolean) {
    var last = 0
    for (m in InlineRegex.findAll(text)) {
        append(text.substring(last, m.range.first))
        val g = m.groups
        when {
            g[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(g[2]!!.value, colors, links) }
            g[3] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInline(g[3]!!.value, colors, links)
            }
            g[4] != null -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBackground),
            ) { append(g[4]!!.value) }
            g[5] != null -> appendLink(g[5]!!.value, g[6]!!.value, colors, links)
            g[7] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[7]!!.value, colors, links) }
            g[8] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[8]!!.value, colors, links) }
            g[9] != null -> appendLink(g[9]!!.value, g[9]!!.value, colors, links)
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

private fun AnnotatedString.Builder.appendLink(label: String, url: String, colors: InlineColors, links: Boolean) {
    val style = SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline)
    if (links) {
        withLink(LinkAnnotation.Url(url, TextLinkStyles(style))) { append(label) }
    } else {
        withStyle(style) { append(label) }
    }
}
