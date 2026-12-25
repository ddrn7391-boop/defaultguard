package io.defaultguard

import android.app.Application
import android.os.Build
import androidx.compose.runtime.*
import androidx.lifecycle.*
import kotlinx.coroutines.*

interface Rom {
    val name: String
    fun version() = "$name · ${Build.DISPLAY}"
}
object Xiaomi : Rom { override val name = "小米 / HyperOS 待验证" }
object Oppo : Rom { override val name = "OPPO / ColorOS 待验证" }
object Standard : Rom { override val name = "Android" }
fun device() = when (Build.MANUFACTURER.lowercase()) {
    "xiaomi" -> Xiaomi
    "oppo" -> Oppo
    else -> Standard
}

class Dashboard(private val app: Application) : AndroidViewModel(app) {
    val db = Store(app)
    var rules by mutableStateOf(db.rules())
    var snapshots by mutableStateOf(emptyMap<Kind, Snapshot>())
    var auth by mutableStateOf("")
    var message by mutableStateOf("")
    var revision by mutableIntStateOf(0)
    var running by mutableStateOf(false)
    private var again = false
    private var needsCheck = false

    fun refresh(reconcile: Boolean = true) {
        if (running) { again = true; needsCheck = needsCheck || reconcile; return }
        running = true
        viewModelScope.launch {
            try {
                val kinds = (Catalog.types + rules.map { it.kind }).distinct()
                snapshots = withContext(Dispatchers.IO) {
                    db.syncRouter()
                    Guard.schedule(app)
                    if (reconcile) Guard.checkAll(app)
                    kinds.associateWith { app.inspect(probe(it)) }
                }
                auth = when {
                    Access.granted() -> "Shizuku Shell 已授权"
                    !Access.online() -> "普通应用 · Shizuku 离线"
                    else -> "等待授权或不支持当前身份"
                }
                revision++
            } catch (e: Exception) {
                message = "检查失败 · ${e.message}"
            } finally {
                running = false
                if (again) { again = false; val check = needsCheck; needsCheck = false; refresh(check) }
            }
        }
    }

    fun save(changes: List<Rule>, replace: Boolean = false) {
        runCatching {
            val merged = if (replace) changes else rules.filter { old ->
                changes.none { it.kind.ext == old.kind.ext }
            } + changes
            db.save(merged)
            rules = db.rules()
            message = "已保存本地规则 · 以实际解析为准"
            refresh()
        }.onFailure { message = "规则无效或数量超限" }
    }
}
