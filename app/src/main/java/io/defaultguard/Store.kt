package io.defaultguard

import android.content.*
import org.json.*
import java.text.DateFormat
import java.util.Date

class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("guard", Context.MODE_PRIVATE)
    var paused: Boolean
        get() = prefs.getBoolean("paused", false)
        set(value) { prefs.edit().putBoolean("paused", value).apply() }
    var offline: Boolean
        get() = prefs.getBoolean("offline", false)
        set(value) { prefs.edit().putBoolean("offline", value).apply() }
    var cadence: Cadence
        get() = Cadence.entries.find { it.name == prefs.getString("cadence", null) } ?: Cadence.SMART
        set(value) { prefs.edit().putString("cadence", value.name).apply() }
    fun period() = cadence.interval(System.currentTimeMillis(), prefs.getLong("repair", 0L))
    fun repaired() = prefs.edit().putLong("repair", System.currentTimeMillis()).apply()
    fun export() = prefs.getString("rules", "[]")!!
    fun rules() = decode(export())

    fun decode(text: String): List<Rule> {
        require(text.length <= 128000)
        val data = JSONArray(text)
        require(data.length() <= 150)
        return List(data.length()) {
            val o = data.getJSONObject(it)
            val ext = o.getString("ext")
            val k = Catalog.types.find { it.ext == ext } ?: Catalog.custom(ext, o.getString("mime"))
            val target = o.getString("target")
            val component = requireNotNull(ComponentName.unflattenFromString(target))
            require(component.packageName != "io.defaultguard" && target.length <= 500)
            Rule(k, component.flattenToString(), o.getBoolean("enabled"), o.getBoolean("router"), o.optBoolean("repairRouter"))
                .also { r -> require(!k.browser || !r.router)
                    require(!r.repairRouter || (r.router && !k.wildcard && k.mime != Routing.generic)) }
        }.also { list -> require(list.distinctBy { it.kind.ext }.size == list.size) }
    }

    @Synchronized fun save(list: List<Rule>) {
        val text = JSONArray(list.map { r -> JSONObject().put("ext", r.kind.ext)
            .put("mime", r.kind.mime).put("target", r.target)
            .put("enabled", r.enabled).put("router", r.router).put("repairRouter", r.repairRouter) }).toString()
        decode(text)
        val edit = prefs.edit()
        val old = rules()
        (list - old.toSet()).forEach { edit.remove("retry${it.kind.ext}").remove("status${it.kind.ext}") }
        if (list != old) edit.putString("previous", export())
        check(edit.putString("rules", text).commit())
        syncRouter(list)
    }

    fun syncRouter(list: List<Rule> = rules()) {
        val name = ComponentName(context, Router::class.java)
        val pm = context.packageManager
        val mode = if (list.any { it.enabled && it.router })
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        if (pm.getComponentEnabledSetting(name) != mode)
            pm.setComponentEnabledSetting(name, mode, android.content.pm.PackageManager.DONT_KILL_APP)
    }
    fun retry(k: Kind): Retry {
        val parts = prefs.getString("retry${k.ext}", "0,0")!!.split(',')
        return Retry(parts.first().toInt(), parts.last().toLong())
    }
    fun retry(k: Kind, r: Retry) {
        prefs.edit().putString("retry${k.ext}", "${r.failures},${r.after}").apply()
    }
    fun previous() = prefs.getString("previous", null)?.let { decode(it) }
    fun status(k: Kind) = prefs.getString("status${k.ext}", "等待真机验证")!!
    fun logs() = prefs.getString("log", "")!!
    fun last() = prefs.getString("last", "暂无恢复记录")!!
    fun record(k: Kind, message: String, current: String? = null, attempted: Boolean = false) {
        synchronized(Store::class.java) {
            val old = prefs.getString("seen${k.ext}", "未知")
            if (!attempted && old == current && status(k) == message) return
            val time = DateFormat.getDateTimeInstance().format(Date())
            val line = "$time · ${k.ext} · $old → ${current ?: "未知"} · 来源未知 · $message · Shell=${Access.granted()}"
            val edit = prefs.edit().putString("log", ("$line\n" + logs()).take(16000))
            if (current != null) edit.putString("seen${k.ext}", current).putString("status${k.ext}", message)
            if (attempted) edit.putString("last", "$time ${k.ext} $message")
            edit.apply()
        }
    }
}
