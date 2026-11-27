package com.voxguardian.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

/** Deferrable local housekeeping only; never scans or opens network connections. */
class RetentionJob : JobService() {
    private var work: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            val repo = guardian()
            var waits = 0
            while (!repo.ready && waits++ < 100) delay(100)
            runCatching { repo.maintainRetention() }
            jobFinished(params, !repo.ready)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    companion object {
        private const val ID = 7701
        fun schedule(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(JobScheduler::class.java)
                if (scheduler.getPendingJob(ID) == null) scheduler.schedule(JobInfo.Builder(ID, ComponentName(context, RetentionJob::class.java))
                    .setPeriodic(TimeUnit.HOURS.toMillis(24), TimeUnit.HOURS.toMillis(6))
                    .setRequiresBatteryNotLow(true).setPersisted(true).build())
            }
        }
    }
}
