package io.defaultguard

import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.*
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

enum class Cadence(val label: String, val minutes: Long) {
    ECO("省电", 360), BALANCED("均衡", 60), FAST("积极", 15), SMART("智能", 60);

    fun interval(now: Long, recentRepair: Long): Long {
        val boost = this == SMART && recentRepair > 0 && now - recentRepair in 0 until 2 * 3600000L
        return (if (boost) 15L else minutes) * 60000L
    }
}

object Schedule {
    const val PERIODIC = 36
    const val EVENT = 37
    fun active(db: Store) = !db.paused && db.rules().any { it.enabled }

    @Synchronized fun sync(c: Context) {
        val db = Store(c)
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (!active(db)) {
            jobs.cancel(PERIODIC)
            jobs.cancel(EVENT)
            return
        }
        val period = db.period()
        if (jobs.getPendingJob(PERIODIC)?.intervalMillis == period) return
        val task = JobInfo.Builder(PERIODIC, ComponentName(c, CheckJob::class.java))
            .setPeriodic(period).setPersisted(true).build()
        if (jobs.schedule(task) != JobScheduler.RESULT_SUCCESS)
            db.record(Kind("后台", ""), "系统未接受周期任务，请检查后台限制")
    }

    @Synchronized fun event(c: Context) {
        if (!active(Store(c))) return
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(EVENT) == null) {
            jobs.schedule(JobInfo.Builder(EVENT, ComponentName(c, CheckJob::class.java))
                .setMinimumLatency(30_000L).build())
        }
    }
}

/** Package and preferred-activity broadcasts are best effort while the process lives. */
class GuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, Changes(), packages, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, Changes(),
            IntentFilter("android.intent.action.ACTION_PREFERRED_ACTIVITY_CHANGED"),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        Shizuku.addBinderDeadListener { Store(this).offline = true }
        Shizuku.addBinderReceivedListenerSticky {
            val db = Store(this)
            if (db.offline && Access.granted()) {
                db.offline = false
                Schedule.event(this)
            }
        }
    }
}

class Changes : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.data?.schemeSpecificPart == context.packageName) return
        if (intent.action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED)
            Schedule.sync(context)
        Schedule.event(context)
    }
}
