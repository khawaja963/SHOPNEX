package com.shopnex.app.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.shopnex.app.data.local.ShopnexDatabase
import java.util.concurrent.TimeUnit

/** Runs only when network is available. Requires the owner to have previously consented to Drive. */
class AutomaticDriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val account = GoogleSignIn.getLastSignedInAccount(applicationContext) ?: return Result.failure()
        return try {
            val token = GoogleAuthUtil.getToken(applicationContext, account.account!!, "oauth2:${GoogleDriveAuth.DRIVE_SCOPE}")
            GoogleDriveBackupManager(applicationContext).createAndUpload(
                ShopnexDatabase.getInstance(applicationContext), token
            )
            applicationContext.getSharedPreferences("shopnex_backup", Context.MODE_PRIVATE)
                .edit().putLong("last_success_epoch", System.currentTimeMillis()).apply()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_NAME = "shopnex_google_drive_periodic_backup"
        private const val IMMEDIATE_NAME = "shopnex_google_drive_backup_when_online"
        private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<AutomaticDriveBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
            enqueueNow(context)
        }

        fun enqueueNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<AutomaticDriveBackupWorker>()
                .setConstraints(constraints()).build()
            WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
