package io.defaultguard

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.widget.Toast
import java.util.concurrent.Executors

fun outgoing(uri: Uri, mime: String, target: ComponentName): Intent {
    require(uri.scheme == "content" && target.packageName != "io.defaultguard")
    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).setComponent(target)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
            clipData = ClipData.newRawUri("file", uri)
        }
}

class Router : Activity() {
    companion object {
        private val worker = Executors.newSingleThreadExecutor()
        private var lastUri = 0
        private var lastTime = -5000L
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val uri = intent.data
        if (state != null || intent.action != Intent.ACTION_VIEW || uri?.scheme != "content") {
            finish()
            return
        }
        val db = Store(this)
        val fail = { reason: String ->
            db.record(Kind("VIEW", ""), "分发失败 · $reason")
            Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
            finish()
        }
        if (lastUri == uri.hashCode() && SystemClock.elapsedRealtime() - lastTime < 3000)
            return fail("短时间重复请求，已停止分发")
        if (checkUriPermission(uri, Process.myPid(), Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED)
            return fail("未获得临时读取权限，请从原应用重新打开")
        worker.execute {
            val name = runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: uri.lastPathSegment
            val supplied = intent.type?.substringBefore(';')?.trim()?.lowercase()
            val type = if (supplied == null || supplied == Routing.generic || supplied == "*/*")
                runCatching { contentResolver.getType(uri) }.getOrNull() ?: supplied else supplied
            val choice = Routing.choose(db.rules(), name, type)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val (rule, mime) = choice ?: return@runOnUiThread fail("没有匹配的分发规则，请在原应用另选打开方式")
                runCatching {
                    require(rule in db.rules())
                    val target = ComponentName.unflattenFromString(rule.target)!!
                    val compatible = Routing.alternatives(mime).firstOrNull { candidate ->
                        inspect(Intent(Intent.ACTION_VIEW).setDataAndType(uri, candidate))
                            .candidates.any { it.id() == target }
                    } ?: error("目标不可用或不支持该类型")
                    val out = outgoing(uri, compatible, target)
                    lastUri = uri.hashCode()
                    lastTime = SystemClock.elapsedRealtime()
                    startActivity(out)
                    db.record(rule.kind, "已请求分发到 ${rule.target}，未验证读取")
                    finish()
                }.onFailure { fail("无法分发 · ${it.javaClass.simpleName}") }
            }
        }
    }
}
