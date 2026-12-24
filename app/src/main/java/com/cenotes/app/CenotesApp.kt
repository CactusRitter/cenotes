package com.cenotes.app

import android.app.Application
import androidx.room.Room
import com.cenotes.app.data.Backup
import com.cenotes.app.data.ImageStore
import com.cenotes.app.data.NotesDatabase
import com.cenotes.app.data.SettingsRepository
import com.cenotes.app.share.Share
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@OptIn(FlowPreview::class)
class CenotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.ce.kit.CeKit.init(this, com.ce.kit.CeAppConfig("Cenotes", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, "CactusRitter/cenotes"))
        com.ce.kit.log.Health.counts = {
            val dao = database.noteDao()
            linkedMapOf("notes" to dao.all().size, "trash" to dao.trashIds().size, "versions" to dao.versionCount(), "images" to images.dir.list().orEmpty().size)
        }
        com.cenotes.app.notify.Reminders.createChannel(this)
        com.ce.kit.backup.AutoBackup.init(
            this,
            com.ce.kit.backup.AutoBackupSource(
                icon = R.drawable.ic_notification,
                write = { file ->
                    val made = backup.export(android.net.Uri.fromFile(file), includeNotes = true, includeImages = true, includeSettings = true)
                    resources.getQuantityString(R.plurals.widget_notes, made.notes, made.notes)
                },
                check = { file -> check(backup.inspect(android.net.Uri.fromFile(file)).notes) { "the copy has no notes" } },
                signature = backup::signature,
                isEmpty = backup::isEmpty,
            ),
        )
        // What is written here goes to the other devices a moment after it stops changing.
        appScope.launch {
            share.state.map { it.on }.distinctUntilChanged().collectLatest { on ->
                if (!on) return@collectLatest
                val dao = database.noteDao()
                combine(dao.observeAll(), dao.observeTrash(), dao.observeLabels(), dao.observeLinks()) { _, _, _, _ -> }.drop(1).debounce(4_000).collect { share.sync() }
            }
        }
    }

    val database: NotesDatabase by lazy {
        Room.databaseBuilder(this, NotesDatabase::class.java, "notes.db")
            .addMigrations(*NotesDatabase.AllMigrations)
            .build()
    }

    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    val images: ImageStore by lazy { ImageStore(this) }

    val backup: Backup by lazy { Backup(this, database.noteDao(), images, settings) }

    /** The same notes on the person's other devices (Settings → Other devices). */
    val share: Share by lazy {
        Share(this, database.noteDao(), images, OkHttpClient(), BuildConfig.SYNC_URL, BuildConfig.SYNC_APP_KEY, arrived = {
            ExternalViews.refresh(this)
            com.cenotes.app.notify.Reminders.schedule(this)
            com.cenotes.app.notify.Places.sync(this)
        })
    }

    /** New versions published on GitHub (Settings → Updates and the notice at the top of the notes). */
    val updates: com.ce.kit.update.Updates get() = com.ce.kit.CeKit.updates

    /** Lives as long as the process: saves started while leaving a screen always finish. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> com.ce.kit.log.CrashLog.write(this, error) })
}
