package sk.tiktoklive.reader2026.stability

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Strážca: každých 15 minút skontroluje, či má čítanie bežať. */
class WatchdogWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("watchdog", Context.MODE_PRIVATE)
        val shouldRun = prefs.getBoolean("shouldRun", false)
        if (shouldRun) {
            prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
            // Pokús sa službu znova zdvihnúť (systém to môže z pozadia odmietnuť,
            // vtedy zostáva START_STICKY reštart + obnovenie po otvorení appky).
            try {
                sk.tiktoklive.reader2026.LiveService.start(
                    applicationContext, prefs.getString("liveUser", "") ?: "")
            } catch (_: Throwable) {}
        }
        return Result.success()
    }
}

object Watchdog {
    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "citacka-watchdog", ExistingPeriodicWorkPolicy.KEEP, req)
    }
    fun setShouldRun(context: Context, run: Boolean) {
        context.getSharedPreferences("watchdog", Context.MODE_PRIVATE)
            .edit().putBoolean("shouldRun", run).apply()
    }
}
