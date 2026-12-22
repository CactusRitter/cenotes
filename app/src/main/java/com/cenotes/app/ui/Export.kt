package com.cenotes.app.ui

import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassDialog
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.cenotes.app.R
import com.cenotes.app.data.ImageStore
import com.ce.kit.ui.glass.glass
import com.cenotes.app.ui.markdown.imageNames
import com.cenotes.app.ui.markdown.markdownToShareText
import com.ce.kit.ui.OpenInNewIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The formats a note can be exported to (Phase 3 of the roadmap). */
enum class ExportFormat(@StringRes val label: Int, @StringRes val body: Int) {
    PDF(R.string.export_pdf, R.string.export_pdf_body),
    MARKDOWN(R.string.export_markdown, R.string.export_markdown_body),
    TEXT(R.string.export_text, R.string.export_text_body),
}

/** "Export": the three formats as rows of a glass menu, like the reminder choices. */
@Composable
fun ExportDialog(onPick: (ExportFormat) -> Unit, onDismiss: () -> Unit) {
    GlassDialog(visible = true, title = stringResource(R.string.export), message = "", confirmLabel = null, onConfirm = {}, onDismiss = onDismiss) {
        Column {
            ExportFormat.entries.forEach { format ->
                GlassDialogRow(OpenInNewIcon, stringResource(format.label), { onPick(format) }, summary = stringResource(format.body))
            }
        }
    }
}

/**
 * Writes the note as a file of [format] in the app's cache, only the latest export is kept. Markdown keeps the note's own
 * format and takes its pictures along as files (they follow it in the list); PDF lays the text and pictures out on A4
 * pages; text is plain, with ☐/☑ for the checkboxes.
 */
internal fun writeExport(context: Context, title: String, markdown: String, images: ImageStore, format: ExportFormat): List<File> {
    val dir = File(context.cacheDir, "exports").apply {
        deleteRecursively()
        mkdirs()
    }
    val base = title.trim().ifEmpty { context.getString(R.string.untitled) }
        .replace(Regex("""[\\/:*?"<>|\n\r]"""), " ").trim().take(60).ifEmpty { "Cenotes" }
    return when (format) {
        ExportFormat.TEXT -> {
            val f = File(dir, "$base.txt")
            f.writeText(listOf(title.trim(), markdownToShareText(markdown).trim()).filter { it.isNotEmpty() }.joinToString("\n\n"))
            listOf(f)
        }
        ExportFormat.MARKDOWN -> {
            val f = File(dir, "$base.md")
            f.writeText((if (title.isNotBlank()) "# ${title.trim()}\n\n" else "") + markdown)
            // The pictures go along under their own names, which is how the Markdown refers to them.
            listOf(f) + imageNames(markdown).distinct().map(images::file).filter { it.exists() }
        }
        ExportFormat.PDF -> listOf(File(dir, "$base.pdf").also { writePdf(it, title, markdown, images) })
    }
}

/** Exports the note ([writeExport]) and returns the Android share sheet for it (to save it in Drive or Files, or send it). */
suspend fun exportNote(context: Context, title: String, markdown: String, images: ImageStore, format: ExportFormat): Intent =
    withContext(Dispatchers.IO) {
        val streams = writeExport(context, title, markdown, images, format).map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
        val send = if (streams.size > 1) {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams))
        } else {
            val type = when (format) {
                ExportFormat.TEXT -> "text/plain"
                ExportFormat.MARKDOWN -> "text/markdown"
                ExportFormat.PDF -> "application/pdf"
            }
            Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, streams.single())
        }
        // The files also go as ClipData, so the share sheet itself may read them (for its preview).
        send.clipData = android.content.ClipData.newRawUri(null, streams.first()).apply {
            streams.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
        }
        Intent.createChooser(send.putExtra(Intent.EXTRA_SUBJECT, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
    }
