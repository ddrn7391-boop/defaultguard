package io.defaultguard

import android.app.job.*
import android.content.*
import android.content.pm.*
import android.net.Uri
import android.os.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

fun ResolveInfo.id() = ComponentName(activityInfo.packageName, activityInfo.name)
fun probe(k: Kind) = if (k.browser)
    Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
else Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://io.defaultguard.probe/sample.${k.ext}"), k.mime)

data class Snapshot(val candidates: List<ResolveInfo>, val current: ComponentName?)
fun Context.inspect(i: Intent): Snapshot {
    // Web resolution may narrow results to the current browser. Only expand enumeration.
    val flags = PackageManager.MATCH_DEFAULT_ONLY or
        (if (i.scheme == "https") PackageManager.MATCH_ALL else 0)
    val all = packageManager.queryIntentActivities(i, flags)
        .filter { it.activityInfo.exported && it.activityInfo.enabled }.distinctBy { it.id() }
    val resolved = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.id()
    return Snapshot(all, resolved?.takeIf { id -> all.any { it.id() == id } })
}

object Guard {
    private val busy = AtomicBoolean()
    fun schedule(c: Context) {
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (!Store(c).rules().any { it.enabled }) { jobs.cancel(36); jobs.cancel(37) }
        else if (jobs.getPendingJob(36) == null) {
            check(jobs.schedule(JobInfo.Builder(36, ComponentName(c, CheckJob::class.java))
                .setPeriodic(6 * 3600000L).setPersisted(true).build()) == JobScheduler.RESULT_SUCCESS)
        }
    }
    suspend fun checkAll(c: Context, connection: ShellConnection = Access) {
        if (!busy.compareAndSet(false, true)) return
        val db = Store(c)
        try {
            val rules = db.rules().filter { it.enabled }
            val online = connection.online()
            val granted = connection.granted()
            val pending = mutableListOf<Rule>()
            for (r in rules) {
                currentCoroutineContext().ensureActive()
                val k = r.kind
                val s = c.inspect(probe(k))
                val now = s.current?.flattenToString() ?: "无确定解析"
                val retry = db.retry(k)
                val state = when {
                    s.candidates.none { it.id().flattenToString() == r.target } -> "暂停 · 目标不可用或不匹配"
                    r.router && s.current == ComponentName(c, Router::class.java) -> {
                        db.retry(k, Retry())
                        "分发器接管 · 探针命中"
                    }
                    r.router && !r.repairRouter -> "分发器未命中 · 需手动选择"
                    k.wildcard || k.mime == Routing.generic -> "不支持通用类型系统写入"
                    rules.any { it.kind != k && it.kind.mime == k.mime && (!it.router || !r.router) } -> "同 MIME 冲突 · 请改分发"
                    !online -> "服务离线或权限已失效"
                    !granted -> "等待授权或非 Shell 模式"
                    !k.browser && now == r.target -> {
                        db.retry(k, Retry())
                        "后台自动恢复 · 当前解析一致，等待真机验证"
                    }
                    !retry.allowed(System.currentTimeMillis()) -> if (retry.failures >= 4)
                        "失败四次已暂停 · 重新开启可重试" else "失败退避中"
                    else -> { pending.add(r); "后台自动恢复 · 检测到偏差" }
                }
                db.record(k, state, now)
            }
            if (pending.isEmpty()) return
            val job = currentCoroutineContext()
            try {
                connection.connect(c) { service ->
                    for (r in pending.toList()) {
                        job.ensureActive()
                        if (r !in db.rules() || !connection.granted()) continue
                        val k = r.kind
                        val s = c.inspect(probe(k))
                        val target = if (r.router) ComponentName(c, Router::class.java)
                            else ComponentName.unflattenFromString(r.target)!!
                        val set = s.candidates.map { it.id() }.toTypedArray()
                        if (target !in set || (!k.browser && s.current == target) || set.none { it.flattenToString() == r.target }) continue
                        if (r !in db.rules()) continue
                        val result = service.applyChoice(k.mime, target, set, s.candidates.maxOf { it.match },
                            android.os.Process.myUserHandle().hashCode())
                        val after = c.inspect(probe(k)).current
                        val ok = if (k.browser) after?.packageName == target.packageName else after == target
                        val unchanged = result == "UNCHANGED"
                        val message = when {
                            unchanged && ok -> "浏览器角色与解析一致 · 待真机验证"
                            unchanged -> "浏览器角色一致但网页解析不同 · 未重写"
                            ok && result.isEmpty() -> "后台恢复后探针一致 · 待真机验证"
                            else -> "恢复失败 · ${result.ifEmpty { "回读不一致" }}"
                        }
                        val success = unchanged || (ok && result.isEmpty())
                        db.retry(k, if (success) Retry() else db.retry(k).failed(System.currentTimeMillis()))
                        db.record(k, message, after?.flattenToString() ?: "无确定解析", !unchanged)
                        pending.remove(r)
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                pending.filter { it in db.rules() }.forEach {
                    db.retry(it.kind, db.retry(it.kind).failed(System.currentTimeMillis()))
                    db.record(it.kind, "Shell 失败 · $e", "未知", true)
                }
            }
        } finally { busy.set(false) }
    }
}

class CheckJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            try { Guard.checkAll(applicationContext) }
            finally { if (isActive) jobFinished(params, false) }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}
