package com.cenotes.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.ce.kit.widget.NARROW_WIDGET
import com.ce.kit.widget.WidgetAddButton
import com.ce.kit.widget.WidgetBar
import com.ce.kit.widget.WidgetColors
import com.ce.kit.widget.WidgetHeader
import com.ce.kit.widget.WidgetPage
import com.ce.kit.widget.WidgetTokens
import com.ce.kit.widget.widgetListEnd
import com.ce.kit.widget.widgetRowLimit
import com.cenotes.app.CenotesApp
import com.cenotes.app.LaunchAction
import com.cenotes.app.MainActivity
import com.cenotes.app.R
import com.cenotes.app.data.Note
import com.cenotes.app.ui.markdown.markdownToPlainText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** "Cenotes": notes with a few lines of their text. */
class NotesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadWidgetData(context)
        provideContent { WidgetContent(context, liveWidgetData(context, initial), preview = true) }
    }
}

/** "Cenotes · Títulos": just the titles, compact. */
class TitlesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadWidgetData(context)
        provideContent { WidgetContent(context, liveWidgetData(context, initial), preview = false) }
    }
}

/**
 * Glance keeps a widget's session alive for a while and only recomposes it on update, so the
 * data must be observed (not loaded once) for new notes to show up right away.
 */
@Composable
private fun liveWidgetData(context: Context, initial: WidgetData): WidgetData {
    val app = context.applicationContext as CenotesApp
    val notesFlow = remember {
        app.database.noteDao().observeAll()
            .map(::widgetData)
            .flowOn(Dispatchers.Default)
    }
    val data by notesFlow.collectAsState(initial)
    return data
}

class NotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()
}

class TitlesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TitlesWidget()
}

private data class WidgetNote(val id: Long, val title: String, val body: String, val pinned: Boolean)

/** The first [notes] of the [count] there are to show. */
private data class WidgetData(val notes: List<WidgetNote>, val count: Int)

/** Archived and locked notes stay out of the home screen, like out of the main list. */
private fun widgetData(all: List<Note>): WidgetData {
    val shown = all.filterNot { it.archived || it.locked }
    return WidgetData(shown.take(MAX_NOTES).map(::toWidgetNote), shown.size)
}

private const val MAX_NOTES = 30

private val ActionKey = ActionParameters.Key<String>(LaunchAction.EXTRA_ACTION)
private val NoteIdKey = ActionParameters.Key<Long>(LaunchAction.EXTRA_NOTE_ID)

private suspend fun loadWidgetData(context: Context): WidgetData = withContext(Dispatchers.IO) {
    val app = context.applicationContext as CenotesApp
    widgetData(app.database.noteDao().all())
}

private fun toWidgetNote(n: Note): WidgetNote {
    val body = markdownToPlainText(n.content).trim()
    return if (n.title.isBlank()) {
        // Untitled: the first line works as the title, the rest as the preview.
        val lines = body.lines()
        WidgetNote(n.id, lines.firstOrNull().orEmpty().trim(), lines.drop(1).joinToString("\n").trim().take(400), n.pinned)
    } else {
        WidgetNote(n.id, n.title.trim(), body.take(400), n.pinned)
    }
}

@Composable
private fun WidgetContent(context: Context, data: WidgetData, preview: Boolean) {
    val settings by (context.applicationContext as CenotesApp).settings.state.collectAsState()
    val colors = WidgetColors(settings)
    val narrow = LocalSize.current.width < NARROW_WIDGET
    WidgetPage(colors) {
        WidgetHeader(
            title = context.getString(R.string.app_name),
            subtitle = if (data.count > 0) context.resources.getQuantityString(R.plurals.widget_notes, data.count, data.count) else null,
            colors = colors,
            sideSlots = 1,
            onTitle = actionStartActivity<MainActivity>(),
            leading = if (narrow) null else { {} },
            trailing = {
                WidgetAddButton(context.getString(R.string.new_note), colors, actionStartActivity<MainActivity>(actionParametersOf(ActionKey to LaunchAction.ACTION_NEW_NOTE)))
            },
        )
        if (data.notes.isEmpty()) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    context.getString(R.string.widget_empty),
                    style = TextStyle(color = colors.secondary, fontSize = WidgetTokens.bodySize, textAlign = TextAlign.Center),
                )
            }
        } else {
            val rows = data.notes.take(widgetRowLimit())
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(rows, itemId = { it.id }) { NoteRow(context, it, colors, preview) }
                widgetListEnd()
            }
        }
    }
}

/** A note: the colour bar, its title (a star when pinned) and, in the large widget, a few lines of its text. */
@Composable
private fun NoteRow(context: Context, note: WidgetNote, colors: WidgetColors, preview: Boolean) {
    // Untitled notes show their first line instead, so every row says something.
    val title = note.title.ifBlank { note.body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty() }
    val open = actionStartActivity<MainActivity>(actionParametersOf(ActionKey to LaunchAction.ACTION_OPEN_NOTE, NoteIdKey to note.id))
    Row(GlanceModifier.fillMaxWidth().padding(vertical = if (preview) 7.dp else 6.dp).clickable(open), verticalAlignment = Alignment.Top) {
        WidgetBar(colors.accent)
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (note.pinned) {
                    Text("★", style = TextStyle(color = colors.accent, fontSize = WidgetTokens.smallSize))
                    Spacer(GlanceModifier.width(4.dp))
                }
                Text(
                    title.ifBlank { context.getString(R.string.untitled) },
                    style = TextStyle(
                        fontWeight = if (preview) FontWeight.Bold else FontWeight.Normal,
                        fontSize = WidgetTokens.bodySize,
                        color = if (title.isBlank()) colors.secondary else colors.ink,
                    ),
                    maxLines = 1,
                )
            }
            if (preview && note.body.isNotEmpty() && note.title.isNotBlank()) {
                Text(note.body, style = TextStyle(fontSize = WidgetTokens.smallSize, color = colors.secondary), maxLines = 3)
            }
        }
    }
}
