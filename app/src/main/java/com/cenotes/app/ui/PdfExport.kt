package com.cenotes.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.cenotes.app.data.ImageStore
import com.cenotes.app.ui.markdown.DetailsOpenRegex
import com.cenotes.app.ui.markdown.InlineColors
import com.cenotes.app.ui.markdown.MdBlock
import com.cenotes.app.ui.markdown.inlineMarkdown
import com.cenotes.app.ui.markdown.parseMarkdown
import java.io.File

// The PDF of a note: it looks like the note itself (headings, bold, checkboxes, quotes, pictures), on A4 pages, black on white.

/** A4 at 72 dpi, with 48 pt margins. */
private const val PAGE_W = 595
private const val PAGE_H = 842
private const val MARGIN = 48
private const val WIDTH = PAGE_W - 2 * MARGIN

private const val BODY = 12f
private const val INDENT = 18f
private const val INK = 0xFF16161C.toInt()
private const val SOFT = 0xFF5C5D6B.toInt()
private const val LINE = 0xFFC9CAD6.toInt()
private const val CODE = 0xFFF0F1F6.toInt()

/** A picture shown wide in the note takes the width of the page, but never most of its height; the small ones go in a row. */
private const val WIDE_MAX = 380f
private const val SMALL_MAX = 165f
private const val GAP = 10f

internal fun writePdf(file: File, title: String, markdown: String, images: ImageStore) {
    val pdf = PdfPages()
    if (title.isNotBlank()) {
        pdf.text(title.trim(), 20f, bold = true)
        pdf.space(8f)
    }
    val blocks = pdfBlocks(markdown)
    var i = 0
    while (i < blocks.size) {
        val block = blocks[i]
        if (block is MdBlock.Image && block.small) {
            val row = blocks.drop(i).takeWhile { it is MdBlock.Image && it.small }.map { images.file((it as MdBlock.Image).name) }
            row.chunked(3).forEach { pdf.pictures(it, SMALL_MAX) }
            i += row.size
            continue
        }
        pdf.block(block, images)
        i++
    }
    pdf.write(file)
}

/** The note's blocks as they are printed: a closed collapsible block is open on paper, where nobody can tap it. */
internal fun pdfBlocks(markdown: String): List<MdBlock> =
    parseMarkdown(markdown.lines().joinToString("\n") { if (DetailsOpenRegex.matches(it)) "<details open>" else it })

/** The bold, italic, links… of a line as Android's own text styles. */
internal fun printed(text: String): Spanned {
    val styled = inlineMarkdown(text, InlineColors(link = Color(0xFF3C49C8), codeBackground = Color(CODE)), links = false)
    val out = SpannableString(styled.text)
    styled.spanStyles.forEach { (style, start, end) ->
        fun add(span: Any) = out.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (style.fontWeight == FontWeight.Bold) add(StyleSpan(Typeface.BOLD))
        if (style.fontStyle == FontStyle.Italic) add(StyleSpan(Typeface.ITALIC))
        if (style.textDecoration == TextDecoration.LineThrough) add(StrikethroughSpan())
        if (style.textDecoration == TextDecoration.Underline) add(UnderlineSpan())
        if (style.fontFamily == FontFamily.Monospace) add(TypefaceSpan("monospace"))
        if (style.color.isSpecified) add(ForegroundColorSpan(style.color.toArgb()))
        if (style.background.isSpecified) add(BackgroundColorSpan(style.background.toArgb()))
    }
    return out
}

/** Fills pages from top to bottom; whatever does not fit goes on to the next one. */
private class PdfPages {
    private val doc = PdfDocument()
    private var number = 0
    private var page = start()
    private var y = MARGIN.toFloat()

    private fun start() = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, ++number).create())
    private fun room() = PAGE_H - MARGIN - y

    private fun newPage() {
        doc.finishPage(page)
        page = start()
        y = MARGIN.toFloat()
    }

    /** Space between two blocks; none at the top of a page. */
    fun space(height: Float) {
        if (y > MARGIN) y += height
    }

    fun write(file: File) {
        doc.finishPage(page)
        file.outputStream().use(doc::writeTo)
        doc.close()
    }

    fun block(block: MdBlock, images: ImageStore) {
        when (block) {
            is MdBlock.Heading -> {
                val size = when (block.level) { 1 -> 17f; 2 -> 15f; else -> 13f }
                space(6f)
                // A heading does not stay alone at the foot of a page.
                if (room() < size * 4) newPage()
                text(printed(block.text), size, bold = true)
                space(3f)
            }
            is MdBlock.Paragraph -> text(printed(block.text), BODY)
            is MdBlock.Task -> item(if (block.checked) "☑" else "☐", block.text, block.indent, done = block.checked)
            is MdBlock.Bullet -> item("•", block.text, block.indent)
            is MdBlock.Numbered -> item(block.number, block.text, block.indent)
            is MdBlock.Quote -> text(printed(block.text), BODY, left = 14f, color = SOFT, italic = true) { canvas, top, bottom, _ ->
                canvas.drawRect(MARGIN.toFloat(), top, MARGIN + 2.5f, bottom, fill(0xFF9AA0DD.toInt()))
            }
            is MdBlock.Code -> {
                space(3f)
                text(block.text, 10.5f, left = 8f, right = 8f, mono = true) { canvas, top, bottom, _ ->
                    canvas.drawRect(MARGIN.toFloat(), top, (PAGE_W - MARGIN).toFloat(), bottom, fill(CODE))
                }
                space(5f)
            }
            is MdBlock.Toggle -> {
                space(4f)
                text(printed(block.text), BODY, bold = true)
            }
            MdBlock.Rule -> {
                if (room() < 14f) newPage()
                page.canvas.drawRect(MARGIN.toFloat(), y + 6f, (PAGE_W - MARGIN).toFloat(), y + 6.8f, fill(LINE))
                y += 14f
            }
            is MdBlock.Image -> pictures(listOf(images.file(block.name)), WIDE_MAX)
            MdBlock.Blank -> space(8f)
        }
    }

    /** A line of a list: its mark hangs to the left of the text, however many lines that takes. */
    private fun item(mark: String, text: String, indent: Int, done: Boolean = false) {
        val left = INDENT * indent
        val body = printed(text)
        if (done) (body as SpannableString).setSpan(StrikethroughSpan(), 0, body.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        var first = true
        text(body.ifEmpty { " " }, BODY, left = left + INDENT, color = if (done) SOFT else INK) { canvas, _, _, baseline ->
            if (first) canvas.drawText(mark, MARGIN + left, baseline, paint(BODY).apply { color = if (done) SOFT else INK })
            first = false
        }
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun paint(size: Float, bold: Boolean = false, italic: Boolean = false, mono: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = INK
        typeface = Typeface.create(
            if (mono) Typeface.MONOSPACE else Typeface.DEFAULT,
            (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0),
        )
    }

    /** Text from [left] to [right] of the margins. [behind] draws what goes with each of its lines (a bar, a ground, a mark). */
    fun text(
        content: CharSequence, size: Float, bold: Boolean = false, italic: Boolean = false, mono: Boolean = false,
        left: Float = 0f, right: Float = 0f, color: Int = INK, behind: ((Canvas, top: Float, bottom: Float, baseline: Float) -> Unit)? = null,
    ) {
        if (content.isEmpty()) return
        val width = (WIDTH - left - right).toInt()
        val layout = StaticLayout.Builder.obtain(content, 0, content.length, paint(size, bold, italic, mono).apply { this.color = color }, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.25f).setIncludePad(false).build()
        // Line by line, so a long text goes on to the next page instead of being cut.
        for (i in 0 until layout.lineCount) {
            val top = layout.getLineTop(i)
            val h = (layout.getLineBottom(i) - top).toFloat()
            if (h > room()) newPage()
            val c = page.canvas
            behind?.invoke(c, y, y + h, y + layout.getLineBaseline(i) - top)
            c.save()
            c.translate(MARGIN + left, y - top)
            c.clipRect(0, top, width, layout.getLineBottom(i))
            layout.draw(c)
            c.restore()
            y += h
        }
        y += size * 0.25f
    }

    /** Up to three pictures beside one another, whole and with their own proportions, none higher than [maxHeight]. */
    fun pictures(files: List<File>, maxHeight: Float) {
        val shown = files.filter { it.exists() }.mapNotNull { f -> decode(f) }
        if (shown.isEmpty()) return
        val each = if (shown.size == 1 && maxHeight > SMALL_MAX) WIDTH.toFloat() else (WIDTH - 2 * GAP) / 3
        val sizes = shown.map { b -> minOf(each / b.width, maxHeight / b.height, 1.5f).let { b.width * it to b.height * it } }
        val height = sizes.maxOf { it.second }
        space(4f)
        if (height > room()) newPage()
        var x = MARGIN.toFloat()
        shown.forEachIndexed { i, bitmap ->
            val (w, h) = sizes[i]
            page.canvas.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
            bitmap.recycle()
            x += w + GAP
        }
        y += height + GAP
    }

    /** No larger than paper can show, so a note with many photos neither fills the memory nor makes a huge file. */
    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1400) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
