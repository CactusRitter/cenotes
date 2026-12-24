package com.cenotes.app.share

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cenotes.app.CenotesApp
import java.util.concurrent.TimeUnit

/** Keeps the notes up to date with the other devices while Cenotes is closed (its widgets and reminders too). */
class ShareWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if ((applicationContext as CenotesApp).share.sync()) Result.success() else Result.retry()

    companion object {
        private const val EVERY = "share_every"
        private const val SOON = "share_soon"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun plan(context: Context, on: Boolean) {
            val work = WorkManager.getInstance(context)
            if (on) work.enqueueUniquePeriodicWork(EVERY, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ShareWorker>(30, TimeUnit.MINUTES).setConstraints(online).build())
            else { work.cancelUniqueWork(EVERY); work.cancelUniqueWork(SOON) }
        }

        /** When Cenotes is left: what was just written goes even if Android closes it at once. */
        fun soon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ShareWorker>().setConstraints(online).build())
        }
    }
}
