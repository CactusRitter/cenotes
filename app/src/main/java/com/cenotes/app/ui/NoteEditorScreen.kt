package com.cenotes.app.ui

import com.ce.kit.places.PlaceChip
import com.ce.kit.ui.CopyIcon
import com.ce.kit.ui.CeLeaving
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.fadingSides
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.theme.LocalSkin
import com.ce.kit.ui.MicIcon
import com.ce.kit.ui.LockOpenIcon
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import com.cenotes.app.data.Repeat
import com.cenotes.app.data.Draft
import com.cenotes.app.data.EditSession
import com.cenotes.app.data.Reminder
import com.ce.kit.ui.DragHandleIcon
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.MoreVert
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.ui.ArchiveIcon
import com.ce.kit.ui.LabelIcon
import com.ce.kit.ui.LabelOutlineIcon
import com.ce.kit.ui.UnarchiveIcon
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import com.ce.kit.ui.GlassMenu
import com.ce.kit.ui.GlassMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cenotes.app.R
import com.cenotes.app.data.Note
import com.ce.kit.ui.glass.ActionPill
import com.ce.kit.ui.glass.PillAction
import com.ce.kit.ui.glass.PageEnd
import com.ce.kit.ui.glass.PillCardOverlap
import com.ce.kit.ui.glass.PillFadeBottom
import com.ce.kit.ui.glass.PillHiddenBottom
import com.ce.kit.ui.glass.endingAbovePill
import com.ce.kit.ui.glass.pageEnd
import com.ce.kit.ui.glass.trimBottom
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.PillIcon
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.cenotes.app.ui.markdown.BlockEditorState
import com.cenotes.app.ui.markdown.BlockType
import com.cenotes.app.ui.markdown.EditorBlock
import com.cenotes.app.ui.markdown.LiveInlineMarkdown
import com.cenotes.app.ui.markdown.NestableTypes
import com.cenotes.app.ui.markdown.MaxToggleDepth
import com.ce.kit.ui.ChevronRightIcon
import com.ce.kit.ui.CodeBlockIcon
import com.ce.kit.ui.DividerIcon
import com.ce.kit.ui.ToggleBlockIcon
import com.ce.kit.ui.HistoryIcon
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import com.cenotes.app.ui.markdown.linkAt
import com.cenotes.app.ui.markdown.markdownToReadingText
import com.cenotes.app.ui.markdown.markdownToShareText
import com.cenotes.app.ui.markdown.toggleEmphasis
import com.cenotes.app.ui.markdown.toggleWrap
import com.ce.kit.ui.BulletListIcon
import com.ce.kit.ui.CameraIcon
import com.ce.kit.ui.CheckBoxIcon
import com.ce.kit.ui.ImageIcon
import com.ce.kit.ui.IndentIcon
import com.ce.kit.ui.LinkIcon
import com.ce.kit.ui.theme.LocalGlass
import com.ce.kit.ui.PaletteIcon
import com.ce.kit.ui.NumberedListIcon
import com.ce.kit.ui.OpenInNewIcon
import com.ce.kit.ui.OutdentIcon
import com.ce.kit.ui.QuoteIcon
import com.ce.kit.ui.StarBorderIcon
import kotlinx.coroutines.launch
import java.io.File

/**
 * Edits one note in a visual editor: checkboxes (with sub-tasks) are real checkboxes, bold is
 * bold, links open from a chip, and images sit between the text. Markdown typed by hand still
 * works as a shortcut, and the note is stored as Markdown. [noteId] 0 means a new note.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditorScreen(
    /** This opening of the editor; the note's session is kept under it while the device turns or the window changes. */
    key: String,
    noteId: Long,
    /** Who a new note is (its [Note.uuid]), so it is stored only once whatever happens to the app meanwhile. */
    newUuid: String,
    viewModel: NotesViewModel,
    onClose: () -> Unit,
    /** Initial Markdown for a new note (e.g. an empty checkbox for "Nueva lista"). */
    template: String = "",
    /** Title of a new note (e.g. the subject of something shared with Cenotes). */
    initialTitle: String = "",
) {
    // All state is keyed by the opening so nothing can leak from one note into another. What is on screen also goes to the
    // session at every change (see below), which saves it and gives it back if this screen has to start again.
    var session by remember(key) { mutableStateOf<EditSession?>(null) }
    val loaded = session != null
    var title by remember(key) { mutableStateOf(if (noteId == 0L) initialTitle else "") }
    var pinned by remember(key) { mutableStateOf(false) }
    var archived by remember(key) { mutableStateOf(false) }
    var color by remember(key) { mutableStateOf(0) }
    var pickingColor by remember { mutableStateOf(false) }
    var reminderAt by remember(key) { mutableStateOf<Long?>(null) }
    var reminderRepeat by remember(key) { mutableStateOf(0) }
    var placeId by remember(key) { mutableStateOf<Long?>(null) }
    var placeLeave by remember(key) { mutableStateOf(false) }
    val places by viewModel.places.collectAsStateWithLifecycle()
    var locked by remember(key) { mutableStateOf(false) }
    val unlocked by viewModel.unlocked.collectAsStateWithLifecycle()
    var pickingReminder by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<List<com.cenotes.app.data.NoteVersion>?>(null) }
    val noLockText = stringResource(R.string.locked_no_lock)
    val exportFailedText = stringResource(R.string.export_failed)
    // A new note created while looking at a label starts with that label.
    var labelIds by remember(key) {
        mutableStateOf(if (noteId == 0L) listOfNotNull(viewModel.labelForNewNote()) else emptyList())
    }
    var closed by remember(key) { mutableStateOf(false) }
    var imageMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var pickingLabels by remember { mutableStateOf(false) }
    // The note in one piece, to copy from it: null, closed; true, with everything selected.
    var selecting by remember { mutableStateOf<Boolean?>(null) }
    val allLabels by viewModel.labels.collectAsStateWithLifecycle()
    var viewing by remember { mutableStateOf<File?>(null) }
    var linkTarget by remember { mutableStateOf<Pair<Long, TextRange>?>(null) }
    val editor = remember(key) { BlockEditorState(if (noteId == 0L) template else "") }
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    SideEffect { editor.checkedToBottom = appSettings.checkedToBottom }
    val context = LocalContext.current
    val snack = com.ce.kit.ui.LocalSnack.current
    val scope = rememberCoroutineScope()
    val images = viewModel.images

    fun draft() = Draft(
        title, editor.toMarkdown(), pinned, labelIds, archived, color,
        Reminder(reminderAt, Repeat.of(reminderRepeat), placeId, placeLeave),
    )

    LaunchedEffect(key) {
        val opened = viewModel.openSession(key, noteId, newUuid)
        val note = opened.base
        val kept = opened.draft
        val from = kept ?: note?.let { Draft(it.title, it.content, it.pinned, opened.baseLabels, it.archived, it.color, Reminder.of(it)) }
        if (from != null) {
            title = from.title
            editor.load(from.content)
            pinned = from.pinned
            archived = from.archived
            color = from.color
            reminderAt = from.reminder.at
            reminderRepeat = from.reminder.repeat.ordinal
            placeId = from.reminder.placeId
            placeLeave = from.reminder.placeLeave
            labelIds = from.labelIds
        }
        locked = note?.locked == true || opened.lockNew
        if (kept == null && note != null) opened.shown = editor.toMarkdown()
        session = opened
        if (from == null) editor.focusFirst()
    }

    // Every change goes to the session: saved when the typing stops, when Cenotes leaves the screen and on closing.
    LaunchedEffect(session) {
        val current = session ?: return@LaunchedEffect
        snapshotFlow { draft() }.collect { viewModel.edited(current, it) }
    }

    // ---- Images: gallery (several at once) and camera ----
    val imageError = stringResource(R.string.image_error)
    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val current = session ?: return
        viewModel.importImages(current, uris) { names ->
            if (names.size < uris.size) snack.show(imageError)
            editor.insertImages(names)
        }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
        addImages(it)
    }
    // Kept even if Android closes Cenotes while the camera is open: the photo comes back to its note.
    var cameraTarget by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var photoTaken by remember(key) { mutableStateOf<Uri?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) photoTaken = cameraTarget?.let(Uri::parse)
    }
    LaunchedEffect(photoTaken, loaded) {
        val photo = photoTaken
        if (photo != null && loaded) {
            photoTaken = null
            addImages(listOf(photo))
        }
    }
    // ---- Dictation: Android's speech recognition (on the phone where it can), into the line being edited ----
    var dictateTarget by remember { mutableStateOf<Long?>(null) }
    val dictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (text != null) editor.insertText(dictateTarget, text)
    }
    val dictatePrompt = stringResource(R.string.dictate_prompt)
    val dictateMissing = stringResource(R.string.dictate_unavailable)
    fun dictate() {
        dictateTarget = editor.focusedId ?: editor.lastFocusedId
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, dictatePrompt)
        try {
            viewModel.goingAway()
            dictation.launch(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            snack.show(dictateMissing)
        }
    }

    fun openGallery() {
        viewModel.goingAway()
        pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    fun openCamera() {
        val target = images.newCameraTarget()
        cameraTarget = target.second.toString()
        viewModel.goingAway()
        runCatching { takePicture.launch(target.second) }
    }

    // Guarded so a double back press (or a tap during the exit animation) can't save twice.
    fun leave(save: (Draft) -> Unit) {
        if (closed) return
        closed = true
        if (loaded) save(draft())
        onClose()
    }

    fun close() = leave { viewModel.closeSession(key, it) }

    /** Archiving (or un-archiving) leaves the note; the list then offers "Deshacer". */
    fun toggleArchived() {
        archived = !archived
        leave { viewModel.closeArchived(key, it) }
    }

    fun share() {
        val text = listOf(title.trim(), markdownToShareText(editor.toMarkdown()).trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        val uris = ArrayList(images.shareUris(editor.imageNames()))
        val send = if (uris.isEmpty()) {
            Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.apply {
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        viewModel.goingAway()
        context.startActivity(Intent.createChooser(send, null))
    }

    BackHandler { close() }

    // Cenotes left the screen with a protected note open: it closes (already saved), and opens again with the phone's lock.
    LaunchedEffect(loaded, locked, unlocked) { if (loaded && locked && !unlocked) close() }

    val noNotifications = stringResource(R.string.reminder_not_allowed)
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!com.cenotes.app.notify.Reminders.allowed(context)) snack.show(noNotifications)
    }

    // Two bars share the bottom of the note and are never there together: writing in the text shows the formatting bar
    // above the keyboard; otherwise the pill with the note's actions. The title has no formatting: with the keyboard up
    // on it there is no bar at all.
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    var titleFocused by remember { mutableStateOf(false) }
    var imeSeen by remember { mutableStateOf(false) }
    // Hiding the keyboard (back, or its own button) ends the writing: the cursor goes and the actions come back. After a
    // moment, because the keyboard may blink while the cursor moves from one line to another.
    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            imeSeen = true
        } else if (imeSeen) {
            delay(250)
            imeSeen = false
            // Not from the note to copy from: without the focus it would lose what is selected.
            if (selecting == null) focusManager.clearFocus()
        }
    }
    val writing = editor.focused != null || (titleFocused && imeVisible)

    // Leaving the editor any other way (a widget or shortcut opens another note, the app is
    // closed) still saves. Not on rotation: the editor comes straight back and takes its session up again.
    val activity = LocalActivity.current
    DisposableEffect(key) {
        onDispose {
            if (!closed && activity?.isChangingConfigurations != true) {
                closed = true
                if (loaded) viewModel.closeSession(key, draft())
            }
        }
    }

    ScreenBackground(Modifier.noteSharedBounds(noteId, zIndex = 1f)) {
        Column(
            Modifier
                // Not drawn while it closes for being protected: not even for an instant.
                .drawWithContent { if (!locked || unlocked) drawContent() }
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp), // the button where every screen of every app has it
        ) {
            Row(
                Modifier.fillMaxWidth().height(com.ce.kit.ui.CeHeaderHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), ::close)
                Spacer(Modifier.weight(1f))
                Box {
                    GlassIconButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), { moreMenuOpen = true })
                    GlassMenu(expanded = moreMenuOpen, onDismiss = { moreMenuOpen = false }) {
                        GlassMenuItem(
                            text = stringResource(R.string.reminder_title),
                            icon = Icons.Filled.Notifications,
                            onClick = { moreMenuOpen = false; pickingReminder = true },
                        )
                        // Protect: the note leaves the list for "Protected" (it opens with the phone's lock), with undo.
                        GlassMenuItem(
                            text = stringResource(if (locked) R.string.unlock_note else R.string.lock_note),
                            icon = if (locked) LockOpenIcon else Icons.Filled.Lock,
                            onClick = {
                                moreMenuOpen = false
                                if (!locked && !Unlock.available(context)) {
                                    snack.show(noLockText)
                                } else {
                                    leave { viewModel.closeAndLock(key, it, !locked) }
                                }
                            },
                        )
                        GlassMenuItem(
                            text = stringResource(R.string.note_color),
                            icon = PaletteIcon,
                            onClick = { moreMenuOpen = false; pickingColor = true },
                        )
                        // Earlier versions of the note, to get back something deleted by mistake.
                        val storedId = session?.base?.id
                        if (storedId != null) {
                            GlassMenuItem(
                                text = stringResource(R.string.history),
                                icon = HistoryIcon,
                                onClick = {
                                    moreMenuOpen = false
                                    history = null
                                    showHistory = true
                                    scope.launch { history = viewModel.versionsOf(storedId) }
                                },
                            )
                        }
                        GlassMenuItem(
                            text = stringResource(R.string.select_text),
                            icon = CopyIcon,
                            onClick = { moreMenuOpen = false; selecting = false },
                        )
                        GlassMenuItem(
                            text = stringResource(R.string.export),
                            icon = OpenInNewIcon,
                            onClick = { moreMenuOpen = false; exporting = true },
                        )
                        // Goes to the Trash (with undo), so no question first, as in Google Keep.
                        GlassMenuItem(
                            text = stringResource(R.string.delete),
                            icon = Icons.Filled.Delete,
                            destructive = true,
                            onClick = {
                                moreMenuOpen = false
                                leave { viewModel.closeAndTrash(key, it) }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                val scroll = rememberScrollState()
                val cardShape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.card))
                // 1 with the pill over the card, 0 while writing (the card then has all its room).
                val pillShare by animateFloatAsState(if (writing) 0f else 1f, glassSpring(), label = "pill")
                val share = { pillShare.coerceIn(0f, 1f) }
                val end: Density.() -> PageEnd = {
                    val at = pageEnd(scroll.value.toFloat(), scroll.maxValue.toFloat(), PillHiddenBottom.toPx(), PillFadeBottom.toPx(), least = PillCardOverlap.toPx())
                    PageEnd(at.trim * share(), at.fade * share(), 0f)
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .trimBottom { end().trim }
                        .glass(cardShape, if (pinned) GlassKind.Pinned else GlassKind.Card)
                        .noteTint(color),
                )
                Column(
                    Modifier
                        .fillMaxSize()
                        .endingAbovePill(cardShape, end, hidden = { PillHiddenBottom * share() })
                        .verticalScroll(scroll)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                ) {
                    TitleField(title, { title = it }, onNext = editor::focusFirst, onFocused = { titleFocused = it })
                    reminderAt?.let { at ->
                        Spacer(Modifier.height(10.dp))
                        ReminderChip(
                            at, Repeat.of(reminderRepeat),
                            Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { pickingReminder = true },
                            iconSize = 16.dp,
                        )
                    }
                    places.firstOrNull { it.id == placeId }?.let { place ->
                        Spacer(Modifier.height(10.dp))
                        PlaceChip(
                            place.name, placeLeave,
                            Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { pickingReminder = true },
                            iconSize = 16.dp,
                        )
                    }
                    val noteLabels = allLabels.filter { it.id in labelIds }
                    if (noteLabels.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { pickingLabels = true },
                        ) {
                            noteLabels.forEach { LabelChip(it) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    BlockList(editor, images::file, onOpenImage = { viewing = it }, onSelectNote = { focusManager.clearFocus(); selecting = true })
                    // Tapping the empty space under the text continues writing at the end.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = editor::focusEnd,
                            ),
                    )
                }

                // The main actions, over the end of the card like the ones of a message in Cemail.
                androidx.compose.animation.AnimatedVisibility(
                    visible = !writing,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(glassSpring()) + slideInVertically(glassSpring()) { it / 2 },
                    exit = fadeOut(glassSpring()) + slideOutVertically(glassSpring()) { it / 2 },
                ) {
                    ActionPill {
                        PillAction(ImageIcon, stringResource(R.string.pill_image), { imageMenuOpen = true }) {
                            ImageSourceMenu(
                                expanded = imageMenuOpen,
                                onDismiss = { imageMenuOpen = false },
                                onGallery = { imageMenuOpen = false; openGallery() },
                                onCamera = { imageMenuOpen = false; openCamera() },
                            )
                        }
                        PillAction(
                            if (pinned) Icons.Filled.Star else StarBorderIcon,
                            stringResource(if (pinned) R.string.pinned else R.string.pin),
                            { pinned = !pinned },
                            selected = pinned,
                        )
                        // Without labels the icon is hollow and plain, like the star; with labels it is filled in the first
                        // label's colour. The shape alone tells them apart, even if a label's colour matched the plain one.
                        val firstLabel = allLabels.firstOrNull { it.id in labelIds }
                        PillAction(
                            if (firstLabel == null) LabelOutlineIcon else LabelIcon,
                            stringResource(R.string.labels),
                            { pickingLabels = true },
                            iconTint = firstLabel?.let { labelColor(it) },
                        )
                        PillAction(
                            if (archived) UnarchiveIcon else ArchiveIcon,
                            stringResource(if (archived) R.string.pill_unarchive else R.string.archive),
                            { toggleArchived() },
                        )
                        PillAction(Icons.Filled.Share, stringResource(R.string.share), { share() })
                    }
                }
            }

            // Cursor on a link → a chip to open it (tapping the text itself keeps editing it).
            val focusedBlock = editor.focused
            val link = focusedBlock?.value?.let { v -> if (v.selection.collapsed) linkAt(v.text, v.selection.start) else null }
            AnimatedVisibility(
                visible = link != null,
                enter = fadeIn(glassSpring()) + expandVertically(glassSpring()),
                exit = fadeOut(glassSpring()) + shrinkVertically(glassSpring()),
            ) {
                var lastLink by remember { mutableStateOf("") }
                if (link != null) lastLink = link
                LinkChip(lastLink)
            }

            AnimatedVisibility(
                visible = focusedBlock != null,
                enter = fadeIn(glassSpring()) + slideInVertically(glassSpring()) { it / 2 },
                exit = fadeOut(glassSpring()) + slideOutVertically(glassSpring()) { it / 2 },
            ) {
                FormatToolbar(
                    editor,
                    onLink = {
                        editor.focused?.let { linkTarget = it.id to it.value.selection }
                    },
                    onImage = ::openGallery,
                    onDictate = ::dictate,
                    onDone = { focusManager.clearFocus() },
                )
            }
        }
    }

    viewing?.let { ImageViewer(it) { viewing = null } }

    selecting?.let { all ->
        SelectTextSheet(remember { markdownToReadingText(editor.toMarkdown()) }, everything = all, secret = locked) { selecting = null }
    }

    CeLeaving(Unit.takeIf { pickingLabels }) {
        LabelPickerDialog(
            labels = allLabels,
            selected = labelIds.toSet(),
            onToggle = { id -> labelIds = if (id in labelIds) labelIds - id else labelIds + id },
            onCreate = { name -> viewModel.createLabel(name)?.let { id -> if (id !in labelIds) labelIds = labelIds + id } },
            onDismiss = { pickingLabels = false },
        )
    }

    CeLeaving(linkTarget) { (id, selection) ->
        val block = editor.blocks.firstOrNull { it.id == id }
        val selected = block?.value?.text?.let {
            val s = minOf(selection.start, selection.end).coerceIn(0, it.length)
            val e = maxOf(selection.start, selection.end).coerceIn(0, it.length)
            it.substring(s, e)
        } ?: ""
        LinkDialog(
            initialLabel = selected,
            onDismiss = { linkTarget = null },
            onConfirm = { label, url ->
                editor.insertLink(id, selection, label, url)
                linkTarget = null
            },
        )
    }

    CeLeaving(Unit.takeIf { pickingColor }) {
        NoteColorDialog(color, onPick = { color = it }, onDismiss = { pickingColor = false })
    }
    CeLeaving(Unit.takeIf { showHistory }) {
        HistoryDialog(
            versions = history,
            onRestore = { v ->
                showHistory = false
                // What is on screen is saved and goes to the history first, so it can come back too.
                session?.let { viewModel.beforeRestoring(it, draft()) }
                title = v.title
                editor.load(v.content)
            },
            onDismiss = { showHistory = false },
        )
    }

    CeLeaving(Unit.takeIf { exporting }) {
        ExportDialog(
            onPick = { format ->
                exporting = false
                scope.launch {
                    viewModel.goingAway()
                    runCatching { context.startActivity(exportNote(context, title, editor.toMarkdown(), images, format)) }
                        .onFailure { snack.show(exportFailedText) }
                }
            },
            onDismiss = { exporting = false },
        )
    }
    CeLeaving(Unit.takeIf { pickingReminder }) {
        ReminderDialog(
            Reminder(reminderAt, Repeat.of(reminderRepeat), placeId, placeLeave),
            places = places,
            onSavePlace = viewModel::savePlace,
            onDeletePlace = viewModel::deletePlace,
            onSet = { r ->
                reminderAt = r.at
                reminderRepeat = r.repeat.ordinal
                placeId = r.placeId
                placeLeave = r.placeLeave
                pickingReminder = false
                // From Android 13 notifications need the user's yes: asked the first time a reminder is set.
                if ((r.at != null || r.placeId != null) && !com.cenotes.app.notify.Reminders.allowed(context)) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        snack.show(noNotifications)
                    }
                }
            },
            onDismiss = { pickingReminder = false },
        )
    }
}

@Composable
private fun ImageSourceMenu(expanded: Boolean, onDismiss: () -> Unit, onGallery: () -> Unit, onCamera: () -> Unit) {
    GlassMenu(expanded = expanded, onDismiss = onDismiss) {
        GlassMenuItem(
            text = stringResource(R.string.from_gallery),
            icon = ImageIcon,
            onClick = onGallery,
        )
        GlassMenuItem(
            text = stringResource(R.string.from_camera),
            icon = CameraIcon,
            onClick = onCamera,
        )
    }
}

@Composable
private fun LinkChip(url: String) {
    val uriHandler = LocalUriHandler.current
    Row(
        Modifier
            .padding(end = LocalSkin.current.hardShadow * 1.25f) // room for the hard shadow inside what the fade clips
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .height(48.dp)
            .glass(CircleShape, GlassKind.Chrome, elevation = 8.dp)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LinkIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            displayHost(url),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SoftButton(stringResource(R.string.link_open), { runCatching { uriHandler.openUri(normalizeUrl(url)) } }, icon = OpenInNewIcon)
    }
}

@Composable
private fun TitleField(value: String, onChange: (String) -> Unit, onNext: () -> Unit, onFocused: (Boolean) -> Unit) {
    val style = MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    BasicTextField(
        value = value,
        onValueChange = { onChange(it.replace("\n", "")) },
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        modifier = Modifier.fillMaxWidth().onFocusChanged { onFocused(it.isFocused) },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(stringResource(R.string.title_hint), style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                }
                inner()
            }
        },
    )
}

@Composable
private fun BlockList(editor: BlockEditorState, fileFor: (String) -> File, onOpenImage: (File) -> Unit, onSelectNote: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val transformation = remember(colors) {
        LiveInlineMarkdown(linkColor = colors.primary, codeBackground = colors.onSurface.copy(alpha = 0.08f))
    }
    val requesters = remember { mutableMapOf<Long, FocusRequester>() }

    LaunchedEffect(editor.pendingFocus) {
        val id = editor.pendingFocus ?: return@LaunchedEffect
        runCatching { requesters[id]?.requestFocus() }
        editor.pendingFocus = null
    }

    val numbers = editor.numberLabels()
    val moveUpText = stringResource(R.string.move_earlier)
    val moveDownText = stringResource(R.string.move_later)
    val blocks = editor.blocks.toList()

    // Dragging a checklist item by its handle: the row follows the finger and, when let go, the item (with its
    // sub-items) goes before or after the item it was dropped on.
    val rows = remember { mutableMapOf<Long, Pair<Float, Int>>() } // block id → top and height in the list
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    fun drop() {
        val id = dragId ?: return
        dragId = null
        val offset = dragOffset
        dragOffset = 0f
        val (top, height) = rows[id] ?: return
        val center = top + height / 2f + offset
        val dragged = editor.blocks.firstOrNull { it.id == id } ?: return
        val shown = editor.hiddenIds()
        val target = editor.blocks
            .filter { it.type == BlockType.TASK && it.id != id && it.id !in shown && rows[it.id] != null }
            .minByOrNull { b -> rows.getValue(b.id).let { (t, h) -> kotlin.math.abs(t + h / 2f - center) } } ?: return
        val (tTop, tHeight) = rows.getValue(target.id)
        // Dropped on the middle of a folded item: it goes inside, at the end of its sub-items.
        if (target.collapsed && editor.hasSubtasks(target) && center in tTop + tHeight * 0.25f..tTop + tHeight * 0.75f) {
            editor.moveInto(dragged, target)
        } else {
            editor.moveItem(dragged, target, after = center > tTop + tHeight / 2f)
        }
    }

    // Lines inside a closed collapsible block are not shown; the others are indented by how deep they sit.
    val hidden = editor.hiddenIds()
    Column(Modifier.animateContentSize(glassSpring())) {
        var i = 0
        while (i < blocks.size) {
            val block = blocks[i]
            if (block.id in hidden) {
                i++
                continue
            }
            val inset = Modifier.padding(start = (block.depth * 32).dp)
            when {
                block.type == BlockType.IMAGE && block.small -> {
                    // Consecutive small images form a gallery, three per row.
                    var end = i
                    while (end + 1 < blocks.size && blocks[end + 1].type == BlockType.IMAGE && blocks[end + 1].small &&
                        blocks[end + 1].depth == block.depth
                    ) end++
                    val run = blocks.subList(i, end + 1)
                    key(block.id) {
                        Column(inset.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            run.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { img -> ImageBlock(img, editor, fileFor, onOpenImage, Modifier.weight(1f)) }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    i = end + 1
                    continue
                }
                block.type == BlockType.IMAGE -> key(block.id) {
                    ImageBlock(block, editor, fileFor, onOpenImage, inset.fillMaxWidth().padding(vertical = 6.dp))
                }
                block.type == BlockType.DIVIDER -> key(block.id) {
                    HorizontalDivider(inset.padding(vertical = 14.dp))
                }
                // key(): each block keeps its own text field (and keyboard focus) when blocks are
                // inserted or removed around it.
                else -> key(block.id) {
                    // The same requester the editor keeps for this block (it moves the focus between blocks).
                    val requester = remember(block.id) { requesters.getOrPut(block.id) { FocusRequester() } }
                    val dragging = dragId == block.id
                    BlockRow(
                        block, numbers[block.id] ?: 0, editor, requester, transformation, onSelectNote,
                        modifier = inset
                            .onGloballyPositioned { rows[block.id] = it.positionInParent().y to it.size.height }
                            // TalkBack cannot drag the handle: "Move up" / "Move down" move the item one place.
                            .then(
                                if (block.type == BlockType.TASK) Modifier.semantics {
                                    customActions = listOfNotNull(
                                        editor.siblingTask(block, up = true)?.let { prev ->
                                            CustomAccessibilityAction(moveUpText) { editor.moveItem(block, prev, after = false); true }
                                        },
                                        editor.siblingTask(block, up = false)?.let { next ->
                                            CustomAccessibilityAction(moveDownText) { editor.moveItem(block, next, after = true); true }
                                        },
                                    )
                                } else Modifier,
                            )
                            .then(
                                if (dragging) {
                                    Modifier.zIndex(1f).graphicsLayer {
                                        translationY = dragOffset
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                        alpha = 0.9f
                                    }
                                } else Modifier,
                            ),
                        dragHandle = if (block.type == BlockType.TASK) {
                            Modifier.pointerInput(block.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        dragId = block.id
                                        dragOffset = 0f
                                    },
                                    onDragEnd = { drop() },
                                    onDragCancel = {
                                        dragId = null
                                        dragOffset = 0f
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                }
                            }
                        } else null,
                    )
                }
            }
            i++
        }
    }
}

@Composable
private fun ImageBlock(
    block: EditorBlock,
    editor: BlockEditorState,
    fileFor: (String) -> File,
    onOpenImage: (File) -> Unit,
    modifier: Modifier,
) {
    val file = fileFor(block.imageName)
    val context = LocalContext.current
    val snack = com.ce.kit.ui.LocalSnack.current
    val scope = rememberCoroutineScope()
    val noText = stringResource(R.string.image_text_none)
    val failed = stringResource(R.string.image_text_failed)
    val preparing = stringResource(R.string.image_text_preparing)
    NoteImage(
        file = file,
        small = block.small,
        onOpen = { onOpenImage(file) },
        onToggleSize = { block.small = !block.small },
        onDelete = { editor.removeImage(block) },
        modifier = modifier,
        // The text in the picture, read on the phone, goes under it (under the whole row of a gallery of small ones).
        onExtractText = {
            scope.launch {
                val text = runCatching { textFromImage(context, file) }.getOrElse { e ->
                    snack.show(if (e is TextReaderNotReady) preparing else failed)
                    return@launch
                }
                if (text.isEmpty()) {
                    snack.show(noText)
                    return@launch
                }
                var after = editor.blocks.indexOf(block)
                while (after + 1 < editor.blocks.size && editor.blocks[after + 1].type == BlockType.IMAGE) after++
                editor.blocks.getOrNull(after)?.let { editor.insertTextAfter(it, text) }
            }
        },
    )
}

/**
 * One text block. The layout is the same for every type (leading marker + text field) so that
 * turning a line into a checkbox or a heading keeps the very same text field and the keyboard.
 */
@Composable
private fun BlockRow(
    block: EditorBlock,
    number: Int,
    editor: BlockEditorState,
    requester: FocusRequester,
    transformation: LiveInlineMarkdown,
    onSelectNote: () -> Unit,
    modifier: Modifier = Modifier,
    /** For checklist items: the gesture of the handle at the start of the row (null = no handle). */
    dragHandle: Modifier? = null,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val body = typography.bodyLarge.copy(color = colors.onSurface)
    val type = block.type

    val style = when (type) {
        BlockType.H1 -> typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = colors.onSurface)
        BlockType.H2 -> typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = colors.onSurface)
        BlockType.H3 -> typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = colors.onSurface)
        BlockType.TASK -> if (block.checked) {
            body.copy(color = colors.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
        } else body
        BlockType.QUOTE -> body.copy(fontStyle = FontStyle.Italic, color = colors.onSurfaceVariant)
        BlockType.CODE -> body.copy(fontFamily = FontFamily.Monospace, fontSize = 15.sp)
        BlockType.TOGGLE -> body.copy(fontWeight = FontWeight.SemiBold)
        else -> body
    }
    val rowModifier = when (type) {
        BlockType.H1, BlockType.H2, BlockType.H3 -> Modifier.padding(top = 10.dp, bottom = 4.dp)
        BlockType.CODE -> Modifier
            .padding(vertical = 4.dp)
            .clip(LocalSkin.current.shape(RoundedCornerShape(CeRadius.field)))
            .background(colors.onSurface.copy(alpha = 0.07f))
            .padding(12.dp)
        BlockType.TASK -> Modifier
        else -> Modifier.padding(vertical = 3.dp)
    }

    Row(
        modifier.then(rowModifier).fillMaxWidth().height(IntrinsicSize.Min),
        verticalAlignment = if (type == BlockType.TASK) Alignment.CenterVertically else Alignment.Top,
    ) {
        if (dragHandle != null) {
            Icon(
                DragHandleIcon,
                stringResource(R.string.drag_item),
                Modifier.then(dragHandle).padding(end = 4.dp).size(20.dp),
                tint = colors.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
        if (type in NestableTypes) Spacer(Modifier.width((block.indent * 28).dp))
        when (type) {
            BlockType.TASK -> com.ce.kit.ui.glass.TaskCheckbox(
                checked = block.checked,
                onCheckedChange = { editor.toggleChecked(block) },
                // Same footprint as Material's box (20 dp + padding), so text lines up in every design.
                modifier = Modifier.padding(start = 2.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                size = 18.dp,
            ) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    Checkbox(
                        checked = block.checked,
                        onCheckedChange = { editor.toggleChecked(block) },
                        colors = CheckboxDefaults.colors(checkedColor = colors.primary),
                        modifier = Modifier.padding(end = 12.dp, top = 6.dp, bottom = 6.dp),
                    )
                }
            }
            BlockType.BULLET, BlockType.NUMBERED -> Text(
                if (type == BlockType.BULLET) listOf("•", "◦", "▪")[block.indent % 3] else "$number.",
                style = body.copy(color = colors.primary, fontWeight = FontWeight.Bold),
                modifier = Modifier.width(28.dp),
            )
            BlockType.QUOTE -> {
                Box(
                    Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.primary.copy(alpha = 0.6f)),
                )
                Spacer(Modifier.width(12.dp))
            }
            // The arrow opens and closes the block; it points down while open.
            BlockType.TOGGLE -> {
                val turn by animateFloatAsState(if (block.collapsed) 0f else 90f, glassSpring(), label = "toggle")
                Icon(
                    ChevronRightIcon,
                    stringResource(if (block.collapsed) R.string.toggle_open else R.string.toggle_close),
                    Modifier
                        .padding(end = 4.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { editor.toggleCollapsed(block) }
                        .padding(2.dp)
                        .graphicsLayer { rotationZ = turn },
                    tint = colors.primary,
                )
            }
            else -> Unit
        }
        BlockField(
            block, editor, requester, transformation, style, onSelectNote, Modifier.weight(1f),
            placeholder = when {
                editor.blocks.size == 1 && type == BlockType.PARAGRAPH -> stringResource(R.string.content_hint)
                type == BlockType.TOGGLE -> stringResource(R.string.toggle_hint)
                else -> null
            },
        )
        // An item with sub-items is a dropdown: the count of done ones (when folded) and the arrow that folds it.
        if (type == BlockType.TASK && editor.hasSubtasks(block)) {
            val (done, total) = editor.subtaskProgress(block)
            val turn by animateFloatAsState(if (block.collapsed) 0f else 90f, glassSpring(), label = "fold")
            if (block.collapsed) {
                Text(
                    "$done/$total",
                    style = typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).align(Alignment.CenterVertically),
                )
            }
            Icon(
                ChevronRightIcon,
                stringResource(if (block.collapsed) R.string.toggle_open else R.string.toggle_close),
                Modifier
                    .align(Alignment.CenterVertically)
                    .padding(start = 2.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { editor.toggleFold(block) }
                    .padding(2.dp)
                    .graphicsLayer { rotationZ = turn },
                tint = colors.primary,
            )
        }
    }
}

@Composable
private fun BlockField(
    block: EditorBlock,
    editor: BlockEditorState,
    requester: FocusRequester,
    transformation: LiveInlineMarkdown,
    style: TextStyle,
    onSelectNote: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
) {
    BasicTextField(
        value = block.value,
        onValueChange = { editor.onValueChange(block, it) },
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = modifier
            .selectAllIsTheNote({ editor.blocks.count { it.value.text.isNotEmpty() } > 1 }, { block.value }, onSelectNote)
            .focusRequester(requester)
            .onFocusChanged { editor.onFocus(block, it.isFocused) }
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && event.key == Key.Backspace && editor.onBackspaceAtStart(block)
            },
        decorationBox = { inner ->
            Box {
                if (placeholder != null && block.value.text.isEmpty()) {
                    Text(placeholder, style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                }
                inner()
            }
        },
    )
}

/**
 * Glass formatting bar that sits above the keyboard while a line is being edited. The tools scroll; at the end, always in
 * sight, [onDone] stops writing and brings back the note's actions.
 */
@Composable
private fun FormatToolbar(editor: BlockEditorState, onLink: () -> Unit, onImage: () -> Unit, onDictate: () -> Unit, onDone: () -> Unit) {
    val focused = editor.focused
    val type = focused?.type
    val tools = rememberScrollState()
    Row(
        Modifier
            .padding(end = LocalSkin.current.hardShadow * 1.25f) // room for the hard shadow inside what the fade clips
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .height(56.dp)
            .glass(CircleShape, GlassKind.Chrome, elevation = 10.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fadingSides(tools).horizontalScroll(tools),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Speak instead of typing: Android's own speech recognition writes it where the cursor is.
            ToolIcon(MicIcon, stringResource(R.string.dictate), false, onClick = onDictate)
            ToolIcon(CheckBoxIcon, stringResource(R.string.fmt_checklist), type == BlockType.TASK) {
                editor.toggleType(BlockType.TASK)
            }
            // Sub-tasks: only offered on list lines.
            if (type in NestableTypes) {
                ToolIcon(IndentIcon, stringResource(R.string.fmt_indent), false, enabled = editor.canIndent(focused)) {
                    editor.indentFocused()
                }
                ToolIcon(OutdentIcon, stringResource(R.string.fmt_outdent), false, enabled = (focused?.indent ?: 0) > 0) {
                    editor.outdentFocused()
                }
            }
            ToolIcon(BulletListIcon, stringResource(R.string.fmt_bullets), type == BlockType.BULLET) {
                editor.toggleType(BlockType.BULLET)
            }
            ToolIcon(NumberedListIcon, stringResource(R.string.fmt_numbered), type == BlockType.NUMBERED) {
                editor.toggleType(BlockType.NUMBERED)
            }
            ToolText(
                when (type) { BlockType.H1 -> "H1"; BlockType.H2 -> "H2"; BlockType.H3 -> "H3"; else -> "H" },
                stringResource(R.string.fmt_heading),
                selected = type == BlockType.H1 || type == BlockType.H2 || type == BlockType.H3,
                fontWeight = FontWeight.Black,
            ) { editor.cycleHeading() }
            ToolText("B", stringResource(R.string.fmt_bold), fontWeight = FontWeight.Black) {
                editor.editFocused { toggleEmphasis(it, bold = true) }
            }
            ToolText("I", stringResource(R.string.fmt_italic), fontStyle = FontStyle.Italic) {
                editor.editFocused { toggleEmphasis(it, bold = false) }
            }
            ToolText("S", stringResource(R.string.fmt_strike), decoration = TextDecoration.LineThrough) {
                editor.editFocused { toggleWrap(it, "~~") }
            }
            ToolIcon(LinkIcon, stringResource(R.string.fmt_link), false, onClick = onLink)
            ToolIcon(ImageIcon, stringResource(R.string.add_image), false, onClick = onImage)
            ToolText("</>", stringResource(R.string.fmt_code), monospace = true) {
                editor.editFocused { toggleWrap(it, "`") }
            }
            ToolIcon(QuoteIcon, stringResource(R.string.fmt_quote), type == BlockType.QUOTE) {
                editor.toggleType(BlockType.QUOTE)
            }
            // Collapsible block: the line becomes a title with an arrow; Enter writes inside it.
            ToolIcon(
                ToggleBlockIcon, stringResource(R.string.fmt_toggle), type == BlockType.TOGGLE,
                enabled = type == BlockType.TOGGLE || (focused?.depth ?: 0) < MaxToggleDepth,
            ) {
                editor.toggleType(BlockType.TOGGLE)
            }
            ToolIcon(CodeBlockIcon, stringResource(R.string.fmt_code_block), type == BlockType.CODE) {
                editor.toggleType(BlockType.CODE)
            }
            ToolIcon(DividerIcon, stringResource(R.string.fmt_divider), false) {
                editor.insertDivider()
            }
        }
        PillIcon(Icons.Filled.Check, stringResource(R.string.done_writing), onDone, width = 48.dp, tintOverride = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ToolIcon(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(Modifier.then(if (enabled) Modifier else Modifier.semantics { }), contentAlignment = Alignment.Center) {
        PillIcon(icon, label, { if (enabled) onClick() }, selected = selected, width = 48.dp)
        if (!enabled) {
            // Dim disabled tools without changing the bar's layout.
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(LocalGlass.current.chrome.copy(alpha = 0.6f)),
            )
        }
    }
}

@Composable
private fun ToolText(
    text: String,
    label: String,
    selected: Boolean = false,
    fontWeight: FontWeight = FontWeight.Medium,
    fontStyle: FontStyle = FontStyle.Normal,
    decoration: TextDecoration = TextDecoration.None,
    monospace: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(width = 48.dp, height = 48.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = decoration,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontSize = if (monospace) 15.sp else 19.sp,
            color = if (selected) colors.primary else colors.onSurface,
        )
    }
}
