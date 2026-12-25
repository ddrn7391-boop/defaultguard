package io.defaultguard

import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.*
import androidx.core.content.ContextCompat

/** Package broadcasts are best effort while the process lives. Periodic jobs cover gaps. */
class GuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, Changes(), filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}

class Changes : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.data?.schemeSpecificPart == context.packageName || intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            && intent.action == Intent.ACTION_PACKAGE_REMOVED) return
        if (Store(context).rules().none { it.enabled }) return
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(37) == null) {
            jobs.schedule(JobInfo.Builder(37, ComponentName(context, CheckJob::class.java))
                .setMinimumLatency(60_000L).build())
        }
    }
}
