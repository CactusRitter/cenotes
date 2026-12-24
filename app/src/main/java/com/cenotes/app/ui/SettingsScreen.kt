package com.cenotes.app.ui

import com.ce.kit.ui.settings.orderedSettingsRows
import com.ce.kit.ui.settings.BackupController
import com.ce.kit.ui.settings.BackupDialogs
import com.ce.kit.ui.settings.BackupOps
import com.ce.kit.ui.settings.BackupPage
import com.ce.kit.ui.settings.BackupSection
import com.ce.kit.ui.settings.BackupTexts
import com.ce.kit.ui.settings.rememberBackupController
import com.ce.kit.ui.settings.AppearancePage as KitAppearancePage
import com.ce.kit.ui.settings.CeAppearanceActions
import com.ce.kit.ui.settings.ChoiceChip
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.settings.SwitchRow
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.BigRow
import com.ce.kit.ui.NotesIcon
import com.cenotes.app.data.NoteSort
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cenotes.app.BuildConfig
import com.cenotes.app.R
import com.cenotes.app.data.AppSettings
import com.cenotes.app.data.Backup
import com.cenotes.app.data.MaxCustomColors
import com.cenotes.app.data.SettingsRepository
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.theme.Accent
import com.ce.kit.ui.BackupIcon
import com.ce.kit.ui.DevicesIcon
import com.ce.kit.ui.DownloadIcon
import com.ce.kit.ui.LabelIcon
import com.ce.kit.ui.PaletteIcon
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.theme.ThemeMode
import com.ce.kit.ui.theme.ThemeStyle
import kotlinx.coroutines.launch

/**
 * The screens of Settings: a short tree (main → section) walked with the Back button. A route is a plain string so it
 * survives a rotation.
 */
private object SettingsRoute {
    const val MAIN = "main"
    const val APPEARANCE = "appearance"
    const val NOTES = "notes"
    const val LABEL_COLORS = "label_colors"
    const val SHARE = "share"
    const val BACKUP = "backup"
    const val UPDATES = "updates"
    const val DIAGNOSTICS = "diagnostics"

    fun parent(route: String): String? = if (route == MAIN) null else MAIN
    fun depth(route: String): Int = if (route == MAIN) 0 else 1
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    repo: SettingsRepository,
    backup: Backup,
    onAccentChanged: () -> Unit,
    onAddColor: (Int) -> Unit,
    onEditColor: (Int, Int) -> Unit,
    onDeleteColor: (Int) -> Unit,
    onNotesImported: () -> Unit,
    onBack: () -> Unit,
) {
    var route by rememberSaveable { mutableStateOf(SettingsRoute.MAIN) }
    val goBack = { SettingsRoute.parent(route)?.let { route = it } ?: onBack() }
    // The dialogs of the pages live here, not in the scrolling page: a GlassDialog fills the box it is drawn in.
    val colorEditor = rememberColorEditorState()
    val backupUi = rememberBackupUi(backup, onNotesImported, onAccentChanged)
    var leaving by remember { mutableStateOf(false) }

    val title = when (route) {
        SettingsRoute.APPEARANCE -> stringResource(R.string.appearance)
        SettingsRoute.NOTES -> stringResource(R.string.section_notes)
        SettingsRoute.LABEL_COLORS -> stringResource(R.string.label_colors)
        SettingsRoute.SHARE -> stringResource(R.string.share_title)
        SettingsRoute.BACKUP -> stringResource(R.string.backup)
        SettingsRoute.UPDATES -> stringResource(R.string.settings_section_updates)
        SettingsRoute.DIAGNOSTICS -> stringResource(R.string.settings_section_diagnostics)
        else -> stringResource(R.string.settings)
    }

    // The frame (pill, page transition, scroll, dock on wide screens) is the kit's, the same in every Ce app.
    com.ce.kit.ui.settings.SettingsShell(
        route = route, title = title, depth = SettingsRoute::depth, onBack = goBack,
        dock = settings.settingsDock, onDock = repo::setSettingsDock,
        background = false, // the one glass background is drawn behind every screen (LocalSharedBackdrop)
        overlay = {
            ColorEditorDialogs(colorEditor, onAdd = onAddColor, onEdit = onEditColor, onDelete = onDeleteColor)
            BackupDialogs(backupUi)
            LeaveSharingDialog(leaving) { leaving = false }
        },
    ) { target ->
        when (target) {
            SettingsRoute.MAIN -> MainPage(settings) { route = it }
            SettingsRoute.APPEARANCE -> AppearancePage(settings, repo, onAccentChanged)
            SettingsRoute.NOTES -> NotesPage(settings, repo)
            SettingsRoute.LABEL_COLORS -> LabelColorsPage(settings, colorEditor)
            SettingsRoute.SHARE -> SharePage { leaving = true }
            SettingsRoute.BACKUP -> {
                AutoBackup(backup)
                BackupPage(backupUi)
            }
            SettingsRoute.UPDATES -> com.ce.kit.ui.update.UpdatesPage(settings.checkUpdates, repo::setCheckUpdates, com.ce.kit.ui.settings.rememberRawText(R.raw.changelog))
            SettingsRoute.DIAGNOSTICS -> com.ce.kit.ui.update.DiagnosticsPage()
        }
    }
}

// --- The main screen: one big row per section ---

@Composable
private fun MainPage(settings: AppSettings, onRoute: (String) -> Unit) {
    val share = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.cenotes.app.CenotesApp).share
    val rows: List<Triple<String, String, Pair<String, ImageVector>>> = orderedSettingsRows(
        appearance = Triple(stringResource(R.string.appearance), stringResource(R.string.settings_row_appearance_body), SettingsRoute.APPEARANCE to PaletteIcon),
        backup = Triple(stringResource(R.string.backup), stringResource(R.string.backup_summary), SettingsRoute.BACKUP to BackupIcon),
        own = listOfNotNull(
            Triple(stringResource(R.string.section_notes), stringResource(R.string.settings_row_notes_body), SettingsRoute.NOTES to NotesIcon),
            Triple(stringResource(R.string.label_colors), stringResource(R.string.label_colors_summary, settings.customColors.size, MaxCustomColors), SettingsRoute.LABEL_COLORS to LabelIcon),
            if (!share.possible) null else Triple(stringResource(R.string.share_title), stringResource(R.string.share_row), SettingsRoute.SHARE to DevicesIcon),
        ),
        updates = Triple(stringResource(R.string.settings_section_updates), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), SettingsRoute.UPDATES to DownloadIcon),
        diagnostics = Triple(stringResource(R.string.settings_section_diagnostics), stringResource(R.string.settings_row_diagnostics_body), SettingsRoute.DIAGNOSTICS to Icons.Filled.Info),
    )
    rows.forEachIndexed { index, (title, body, target) ->
        BigRow(title, body, index, onClick = { onRoute(target.first) }) {
            IconBubble { Icon(target.second, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
    }
}

// --- Appearance (the page itself is the kit's; here only the app's own card and what each choice stores) ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage(settings: AppSettings, repo: SettingsRepository, onAccentChanged: () -> Unit) {
    val actions = remember(repo) {
        object : CeAppearanceActions {
            override fun setSkin(skin: Skin) = repo.setSkin(skin)
            override fun setThemeMode(mode: ThemeMode) { repo.setThemeMode(mode); onAccentChanged() }
            override fun setDepth3d(on: Boolean) = repo.setDepth3d(on)
            override fun setThemeStyle(style: ThemeStyle) = repo.setThemeStyle(style)
            override fun setAccent(accent: Accent) { repo.setAccent(accent); onAccentChanged() } // the widgets wear the same theme and colour
            override fun setCustomHue(hue: Float) { repo.setCustomHue(hue); onAccentChanged() }
            override fun setTransparency(percent: Int) = repo.setTransparency(percent)
        }
    }
    KitAppearancePage(settings, actions, extra = {
        // Which side the note list goes on: the kit shows it only where there are two panes (tablets), not on phones.
        com.ce.kit.ui.settings.SideChoiceCard(
            stringResource(R.string.list_side_title), stringResource(R.string.list_side_body), settings.listOnRight, repo::setListOnRight,
        )
    })
}

// --- Label colours ---

@Composable
private fun LabelColorsPage(settings: AppSettings, editor: ColorEditorState) {
    SettingsCard {
        CustomColorsRow(
            colors = settings.customColors,
            selected = 0,
            onPick = null,
            editor = editor,
        )
        Text(
            stringResource(R.string.label_colors_help),
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// --- Backup ---

// The page, the dialogs and the controller are common (CeKit ui/settings/BackupUi.kt); here only what is Cenotes'.

private const val NOTES = "notes"
private const val IMAGES = "images"
private const val SETTINGS = "settings"

private val backupSections = listOf(
    BackupSection(NOTES, R.string.backup_restore_notes),
    BackupSection(IMAGES, R.string.backup_with_images, parent = NOTES),
    // Restoring: settings start off when the file carries notes too.
    BackupSection(SETTINGS, R.string.backup_restore_settings, restoreDefault = { NOTES !in it }),
)

private val backupTexts = BackupTexts(
    title = R.string.backup,
    summary = R.string.backup_summary,
    working = R.string.backup_working,
    createTitle = R.string.backup_create_title,
    createConfirm = R.string.backup_create_confirm,
    restoreTitle = R.string.backup_restore_title,
    restoreConfirm = R.string.backup_restore_confirm,
    notThisApp = R.string.backup_not_cenotes,
    tooNew = R.string.backup_too_new,
    failed = R.string.backup_failed,
)

private class CenotesBackupOps(
    private val backup: Backup,
    private val resources: android.content.res.Resources,
    private val onNotesImported: () -> Unit,
    private val onSettingsRestored: () -> Unit,
) : BackupOps {
    override suspend fun inspect(uri: android.net.Uri): Set<String> {
        val c = backup.inspect(uri)
        return setOfNotNull(NOTES.takeIf { c.notes }, SETTINGS.takeIf { c.settings })
    }

    override suspend fun export(uri: android.net.Uri, chosen: Set<String>): String {
        val notes = NOTES in chosen
        val settings = SETTINGS in chosen
        val r = backup.export(uri, notes, IMAGES in chosen, settings)
        return listOfNotNull(
            if (notes) resources.getString(R.string.backup_exported, r.notes, r.images) else null,
            if (settings) resources.getString(R.string.backup_exported_settings) else null,
        ).joinToString(" ")
    }

    override suspend fun import(uri: android.net.Uri, chosen: Set<String>): String {
        val r = backup.import(uri, NOTES in chosen, SETTINGS in chosen)
        if (r.notesRestored) onNotesImported()
        if (r.settingsRestored) onSettingsRestored()
        return listOfNotNull(
            if (r.notesRestored) resources.getString(R.string.backup_imported, r.added, r.skipped, r.images) else null,
            if (r.updated > 0) resources.getString(R.string.backup_imported_updated, r.updated) else null,
            if (r.kept > 0) resources.getString(R.string.backup_imported_kept, r.kept) else null,
            if (r.settingsRestored) resources.getString(R.string.backup_imported_settings) else null,
            if (r.damaged) resources.getString(R.string.backup_damaged) else null,
        ).joinToString(" ")
    }

    override fun fileName(chosen: Set<String>, date: String): String {
        val name = when {
            NOTES in chosen && SETTINGS in chosen -> R.string.backup_file_all
            NOTES in chosen -> R.string.backup_file_notes
            else -> R.string.backup_file_settings
        }
        return resources.getString(name, date)
    }
}

@Composable
private fun rememberBackupUi(backup: Backup, onNotesImported: () -> Unit, onSettingsRestored: () -> Unit): BackupController {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val notes = androidx.compose.runtime.rememberUpdatedState(onNotesImported)
    val settings = androidx.compose.runtime.rememberUpdatedState(onSettingsRestored)
    val ops = remember(backup) { CenotesBackupOps(backup, resources, { notes.value() }, { settings.value() }) }
    val controller = rememberBackupController(ops, backupSections, backupTexts)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.fragment.app.FragmentActivity
    // The protected notes go into the file as they are written: the same lock as to read them, and a word about it.
    controller.beforeCreate = { chosen, goOn ->
        scope.launch {
            if (NOTES in chosen && activity != null && backup.hasProtected() && Unlock.available(activity)) {
                Unlock.ask(activity, resources.getString(R.string.unlock_title), resources.getString(R.string.backup_protected_body), goOn)
            } else {
                goOn()
            }
        }
    }
    return controller
}

/** The copy that makes itself (the kit's card). It carries the protected notes too, so it asks for the same lock as a copy by hand. */
@Composable
private fun AutoBackup(backup: Backup) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.cenotes.app.CenotesApp
    val resources = androidx.compose.ui.platform.LocalResources.current
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.fragment.app.FragmentActivity
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val hasProtected by androidx.compose.runtime.produceState(false) { value = backup.hasProtected() }
    com.ce.kit.ui.settings.AutoBackupCard(
        app.appScope,
        note = if (hasProtected) stringResource(R.string.backup_protected_body) else null,
        beforeOn = { goOn ->
            scope.launch {
                if (activity != null && backup.hasProtected() && Unlock.available(activity)) {
                    Unlock.ask(activity, resources.getString(R.string.unlock_title), resources.getString(R.string.backup_protected_body), goOn)
                } else {
                    goOn()
                }
            }
        },
    )
}

// --- Updates ---


// --- Notes ---

/** Settings → Notes: the order of the list and how checklists behave. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesPage(settings: AppSettings, repo: SettingsRepository) {
    SettingsCard {
        Text(stringResource(R.string.sort_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.sort_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                NoteSort.EDITED to R.string.sort_edited,
                NoteSort.CREATED to R.string.sort_created,
                NoteSort.TITLE to R.string.sort_title_az,
                NoteSort.MANUAL to R.string.sort_manual,
            ).forEach { (sort, label) ->
                ChoiceChip(stringResource(label), settings.sort == sort) { repo.setSort(sort) }
            }
        }
        if (settings.sort == NoteSort.MANUAL) {
            Text(stringResource(R.string.sort_manual_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    SwitchRow(R.string.checked_bottom_title, R.string.checked_bottom_body, settings.checkedToBottom, repo::setCheckedToBottom)
}
