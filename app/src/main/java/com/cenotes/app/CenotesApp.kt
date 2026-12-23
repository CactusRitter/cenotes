package com.cenotes.app

import android.app.Application
import androidx.room.Room
import com.cenotes.app.data.Backup
import com.cenotes.app.data.ImageStore
import com.cenotes.app.data.NotesDatabase
import com.cenotes.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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
    }

    val database: NotesDatabase by lazy {
        Room.databaseBuilder(this, NotesDatabase::class.java, "notes.db")
            .addMigrations(*NotesDatabase.AllMigrations)
            .build()
    }

    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    val images: ImageStore by lazy { ImageStore(this) }

    val backup: Backup by lazy { Backup(this, database.noteDao(), images, settings) }

    /** New versions published on GitHub (Settings → Updates and the notice at the top of the notes). */
    val updates: com.ce.kit.update.Updates get() = com.ce.kit.CeKit.updates

    /** Lives as long as the process: saves started while leaving a screen always finish. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> com.ce.kit.log.CrashLog.write(this, error) })
}
