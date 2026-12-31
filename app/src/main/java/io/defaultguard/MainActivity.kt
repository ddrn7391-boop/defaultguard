package io.defaultguard

import android.content.*
import android.os.*
import android.provider.Settings
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private val vm by viewModels<Dashboard>()
    private val permission = Shizuku.OnRequestPermissionResultListener { _, result -> vm.refresh(result == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Shizuku.addRequestPermissionResultListener(permission)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Home(vm) }
            }
        }
    }
    override fun onResume() { super.onResume(); vm.refresh(false) }
    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permission)
        super.onDestroy()
    }

    @Composable
    private fun Home(v: Dashboard) {
        val scope = rememberCoroutineScope()
        var page by remember { mutableStateOf("首页") }
        var search by remember { mutableStateOf("") }
        var group by remember { mutableStateOf("全部") }
        var picker by remember { mutableStateOf<List<Kind>>(emptyList()) }
        var confirm by remember { mutableStateOf<List<Rule>?>(null) }
        var importing by remember { mutableStateOf(false) }
        var ext by remember { mutableStateOf("") }
        var mime by remember { mutableStateOf("") }
        val enabled = v.rules.count { it.enabled }
        val kinds = (Catalog.types + v.rules.map { it.kind }).distinct()
        val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
            if (uri != null) scope.launch {
                v.message = runCatching {
                    withContext(Dispatchers.IO) {
                        checkNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(v.db.export()) }
                    }
                    "已导出"
                }.getOrDefault("导出失败")
            }
        }
        val load = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                runCatching {
                    val parsed = withContext(Dispatchers.IO) {
                        val data = checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(4096)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                require(output.size() + size <= 128000)
                                output.write(buffer, 0, size)
                            }
                            output.toByteArray()
                        }
                        v.db.decode(data.decodeToString())
                    }
                    importing = true
                    confirm = parsed
                }.onFailure { v.message = "导入失败，请检查格式和大小" }
            }
        }
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Text("默认应用守护", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("首页","文件","视频","浏览器","权限","诊断","日志","设置","关于").forEach {
                    FilterChip(page == it, { page = it; search = ""; group = "全部" }, { Text(it) })
                }
            }
            if (v.running) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (v.message.isNotEmpty()) Text(v.message, color = MaterialTheme.colorScheme.primary)
            key(page, v.revision) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Spacer(Modifier.height(2.dp)) }
                    when (page) {
                        "首页" -> item {
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("$enabled 条已启用", style = MaterialTheme.typography.headlineMedium)
                                    Text(when {
                                        enabled == 0 -> "已解除锁定"
                                        v.paused -> "自动写入已暂停 · 手动分发仍可用"
                                        else -> "${v.cadence.label} · 计划每 ${v.db.period() / 60000} 分钟检查"
                                    })
                                    Text(v.auth)
                                    Text("最近恢复  ${v.db.last()}")
                                }
                            }
                            Text("${Build.BRAND} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n${device().version()}",
                                Modifier.padding(vertical = 14.dp))
                            Text("系统写入为实验功能。先暂停，再去系统修改，返回后保存新目标再继续。分发器只接管交给它的请求。")
                            if (enabled > 0 || v.paused) {
                                OutlinedButton({ v.pause(!v.paused) }) {
                                    Text(if (v.paused) "继续守护并按当前规则检查" else "暂停自动写入")
                                }
                            }
                            Button({ v.refresh() }, enabled = !v.paused && !v.running) { Text("立即检查并尝试恢复") }
                            OutlinedButton({
                                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                                    .onFailure { v.message = "请手动打开系统默认应用设置" }
                            }) { Text("打开系统设置") }
                            OutlinedButton({
                                val list = v.snapshots.mapNotNull { (k, s) ->
                                    s.current?.takeUnless { k.wildcard || it.packageName == packageName }
                                        ?.let { Rule(k, it.flattenToString()) }
                                }
                                if (list.isEmpty()) v.message = "没有确定的外部处理器" else confirm = list
                            }) { Text("保存并启用全部确定的解析结果") }
                            TextButton({ v.save(v.rules.map { it.copy(enabled = false) }) }) { Text("全部解除 · 保留系统现状") }
                        }
                        "权限" -> item {
                            Text(v.auth)
                            Text("普通模式可手选守护分发器为始终打开。系统首选写入需要运行中的 Shizuku（ADB 模式），授权可让本应用以 Shell 身份修改首选项和浏览器。重启可能需要重新启动服务。未启用设备管理策略。")
                            Button({
                                runCatching { check(Access.online()); Shizuku.requestPermission(36) }
                                    .onFailure { v.message = "请先启动 Shizuku" }
                            }, enabled = !Access.granted()) { Text("请求 Shizuku 授权") }
                            OutlinedButton({ v.refresh(false) }) { Text("刷新权限") }
                        }
                        "诊断" -> {
                            item {
                                Text("检查当前系统解析", style = MaterialTheme.typography.titleLarge)
                                Text("只检查模拟请求。实际打开不同，可能是来源指定了其他应用、使用不同 MIME 或内置播放。")
                                OutlinedButton({ v.refresh(false) }) { Text("重新读取，不写入") }
                                if (enabled == 0) Text("还没有启用的规则")
                            }
                            items(v.rules.filter { it.enabled }, key = { it.kind.ext }) { rule ->
                                val snap = v.snapshots[rule.kind]
                                val desired = if (rule.router) ComponentName(this@MainActivity, Router::class.java)
                                    else ComponentName.unflattenFromString(rule.target)
                                val observed = snap?.current
                                val summary = when {
                                    snap == null -> "等待读取"
                                    snap.candidates.none { it.id().flattenToString() == rule.target } -> "目标不可见或不支持，请检查安装和启用状态"
                                    observed == null -> "无确定处理器，请检查系统选择器"
                                    observed == desired || rule.kind.browser && observed.packageName == desired?.packageName ->
                                        "模拟解析与目标一致"
                                    rule.router -> "请求没有交给守护分发器"
                                    else -> "当前解析与锁定目标不同"
                                }
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text("${rule.kind.ext} · $summary", style = MaterialTheme.typography.titleMedium)
                                        Text("${rule.kind.mime} · ${snap?.candidates?.size ?: 0} 个候选")
                                        Text("当前  ${observed?.flattenToShortString() ?: "未确定"}")
                                        Text("目标  ${rule.target}")
                                        if (rule.router) Text("经守护分发器转交")
                                    }
                                }
                            }
                        }
                        "日志" -> item { Text(v.db.logs().ifEmpty { "暂无记录" }) }
                        "设置" -> item {
                            Text("后台检查频率", style = MaterialTheme.typography.titleLarge)
                            Cadence.entries.forEach { mode ->
                                Row(Modifier.fillMaxWidth().clickable { v.setMode(mode) }.padding(vertical = 6.dp)) {
                                    RadioButton(selected = v.cadence == mode, onClick = null)
                                    Text("  ${mode.label} · ${mode.minutes} 分钟")
                                }
                            }
                            Text("智能模式在成功恢复后两小时内缩短至 15 分钟。系统可能因待机或省电延后执行。")
                            HorizontalDivider(Modifier.padding(vertical = 16.dp))
                            Text("规则备份", style = MaterialTheme.typography.titleLarge)
                            Text("规则仅保存在本机。导出文件包含应用组件名，请选择安全的本地位置。")
                            v.db.previous()?.let { previous ->
                                OutlinedButton({ importing = true; confirm = previous }) { Text("预览上一次配置并还原") }
                            }
                            Button({ export.launch("guard.json") }) { Text("导出规则") }
                            OutlinedButton({ load.launch(arrayOf("application/json","text/*")) }) { Text("导入并预览") }
                        }
                        "关于" -> item {
                            Text("DefaultGuard 0.2 · Apache 2.0\n适配自 Defaulty 的权限检查和角色命令。使用 AndroidX、Kotlin、Shizuku API。")
                            Text(remember { assets.open("NOTICE").bufferedReader().use { it.readText() } })
                            Text(remember { assets.open("LICENSE").bufferedReader().use { it.readText() } })
                        }
                        else -> {
                            val base = kinds.filter { when (page) {
                                "视频" -> it.group == "视频"
                                "浏览器" -> it.browser
                                else -> !it.browser && it.group != "视频"
                            } }
                            val shown = base.filter { (group == "全部" || it.group == group) &&
                                "${it.ext} ${it.mime}".contains(search, true) }
                            if (page != "浏览器") item {
                                OutlinedTextField(search, { search = it }, label = { Text("搜索扩展名或 MIME") })
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    (listOf("全部") + base.map { it.group }.distinct()).forEach {
                                        TextButton({ group = it }) { Text(if (group == it) "✓ $it" else it) }
                                    }
                                }
                                TextButton({ picker = shown.filterNot { it.wildcard } }, enabled = shown.any { !it.wildcard }) {
                                    Text("批量指定筛选内格式 · 仅显示共同候选")
                                }
                                if (page == "视频") Text("全部视频 * 为分发兜底。系统统一写入请使用批量指定。")
                            }
                            items(shown, key = { it.ext }) { k ->
                                val r = v.rules.find { it.kind == k }
                                val current = v.snapshots[k]?.current
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Row {
                                            Text("${k.group}   ${k.ext}\n${k.mime}", Modifier.weight(1f))
                                            Switch(r?.enabled == true, { on ->
                                                if (r == null) picker = listOf(k) else v.save(listOf(r.copy(enabled = on)))
                                            })
                                        }
                                        val pkg = r?.target?.substringBefore('/')
                                        Text("当前探针  ${current?.packageName?.let { v.appNames[it] ?: it } ?: "未确定"}")
                                        Text("目标  ${pkg?.let { v.appNames[it] ?: it } ?: "未指定"}")
                                        Text(if (r?.enabled != true) "已解除锁定" else if (v.paused && !r.router) "自动写入已暂停"
                                            else if (r.router && !r.repairRouter) v.db.status(k)
                                            else if (!Access.granted()) v.auth else v.db.status(k),
                                            color = MaterialTheme.colorScheme.primary)
                                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                                            TextButton({ picker = listOf(k) }) { Text("指定应用") }
                                            if (current != null && current.packageName != packageName && !k.wildcard)
                                                TextButton({ confirm = listOf(Rule(k, current.flattenToString())) }) { Text("保存当前") }
                                            TextButton({
                                                val s = inspect(probe(k))
                                                v.message = "${k.ext} · ${s.candidates.size} 个候选 · ${s.current?.flattenToShortString() ?: "未确定"}"
                                            }) { Text("测试解析") }
                                        }
                                    }
                                }
                            }
                            if (page == "文件") item {
                                OutlinedTextField(ext, { ext = it }, label = { Text("新扩展名") })
                                OutlinedTextField(mime, { mime = it }, label = { Text("MIME") })
                                Button({
                                    runCatching { picker = listOf(Catalog.custom(ext, mime)) }
                                        .onFailure { v.message = "格式无效或与内置规则重复" }
                                }) { Text("添加自定义规则") }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
        if (picker.isNotEmpty()) {
            val options = remember(picker) {
                picker.map { k -> inspect(probe(k)).candidates.map { it.id() }.toSet() }
                    .reduce { a,b -> a.intersect(b) }.filter { it.packageName != packageName }
            }
            var route by remember { mutableStateOf(picker.any { it.wildcard || it.mime == Routing.generic }) }
            var repair by remember { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { picker = emptyList() }, title = { Text("选择目标组件") },
                text = {
                    Column {
                        if (!picker.first().browser) Row {
                            Checkbox(route, { route = it }, enabled = picker.none { it.wildcard || it.mime == Routing.generic })
                            Text("文件分发接管\n需手动设分发器为默认")
                        }
                        if (route && picker.none { it.wildcard || it.mime == Routing.generic }) Row {
                            Checkbox(repair, { repair = it })
                            Text("授权 Shell 定期恢复分发器为该 MIME 的系统首选")
                        }
                        if (options.isEmpty()) Text("无共同候选，请缩小范围")
                        LazyColumn { items(options) { id ->
                            TextButton({
                                confirm = picker.map { Rule(it, id.flattenToString(), router = route, repairRouter = route && repair) }
                                picker = emptyList()
                            }) { Text("${v.appNames[id.packageName] ?: id.packageName}\n${id.flattenToShortString()}") }
                        } }
                    }
                }, confirmButton = { TextButton({ picker = emptyList() }) { Text("取消") } })
        }
        confirm?.let { list ->
            fun dismiss() { confirm = null; importing = false }
            AlertDialog(onDismissRequest = { dismiss() }, title = { Text(if (importing) "替换全部本地规则？" else "确认更新目标？") },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("启用的系统规则将定期尝试写入。解除后不会撤销已有系统选择。")
                    list.forEach { Text("${it.kind.ext} · ${if (!it.enabled) "关闭" else if (it.repairRouter) "分发并重设系统首选" else if (it.router) "分发" else "系统"} → ${it.target}") }
                } }, confirmButton = { Button({ v.save(list, importing); dismiss() }) { Text("确认") } },
                dismissButton = { TextButton({ dismiss() }) { Text("取消") } })
        }
    }
}
