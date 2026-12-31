package io.defaultguard

data class Kind(val ext: String, val mime: String, val group: String = "自定义") {
    val browser get() = ext == "@web"
    val wildcard get() = mime.endsWith("/*")
}

object Catalog {
    val web = Kind("@web", "https", "浏览器")
    val video = Kind("*", "video/*", "视频")
    val types = buildList {
        fun group(label: String, vararg items: String) = items.forEach {
            add(Kind(it.substringBefore(' '), it.substringAfter(' '), label))
        }
        val office = "application/vnd.openxmlformats-officedocument"
        group("文档", "pdf application/pdf", "doc application/msword", "docx $office.wordprocessingml.document",
            "xls application/vnd.ms-excel", "xlsx $office.spreadsheetml.sheet",
            "ppt application/vnd.ms-powerpoint", "pptx $office.presentationml.presentation")
        group("文本", "txt text/plain", "md text/markdown", "csv text/csv", "json application/json",
            "xml application/xml", "html text/html")
        group("压缩包", "zip application/zip", "rar application/vnd.rar", "7z application/x-7z-compressed",
            "tar application/x-tar", "gz application/gzip")
        group("电子书", "epub application/epub+zip", "mobi application/x-mobipocket-ebook")
        add(video)
        group("视频", "mp4 video/mp4", "mkv video/x-matroska", "avi video/x-msvideo",
            "mov video/quicktime", "flv video/x-flv", "webm video/webm", "wmv video/x-ms-wmv",
            "m4v video/x-m4v", "3gp video/3gpp", "ts video/mp2t", "mpeg video/mpeg",
            "rmvb application/vnd.rn-realmedia-vbr")
        group("其他", "jpg image/jpeg", "png image/png", "mp3 audio/mpeg")
        add(web)
    }
    fun custom(ext: String, mime: String): Kind {
        val k = Kind(ext.trim().removePrefix(".").lowercase(), mime.trim().lowercase())
        require(k.ext.matches(Regex("[a-z0-9_-]{1,24}([.][a-z0-9_-]{1,24}){0,2}")) && types.none { it.ext == k.ext })
        require(k.mime.matches(Regex("[a-z0-9.+_-]{1,60}/[a-z0-9.+_-]{1,100}")))
        return k
    }
}

data class Rule(val kind: Kind, val target: String, val enabled: Boolean = true, val router: Boolean = false, val repairRouter: Boolean = false)

object Routing {
    const val generic = "application/octet-stream"
    // These equivalences apply only after the router receives a URI. Never widen system writes.
    private val aliases = mapOf(
        "video/mkv" to "video/x-matroska", "video/matroska" to "video/x-matroska",
        "video/avi" to "video/x-msvideo", "video/msvideo" to "video/x-msvideo",
        "video/x-mp4" to "video/mp4", "video/mov" to "video/quicktime",
        "video/3gp" to "video/3gpp", "video/flv" to "video/x-flv",
        "application/x-zip-compressed" to "application/zip",
        "application/x-rar-compressed" to "application/vnd.rar",
        "application/x-gzip" to "application/gzip", "application/x-pdf" to "application/pdf",
        "text/x-markdown" to "text/markdown", "text/xml" to "application/xml"
    )
    private fun canonical(type: String) = aliases[type] ?: type
    fun alternatives(type: String) = listOf(type, canonical(type)).plus(
        aliases.filterValues { it == canonical(type) }.keys
    ).distinct()

    fun choose(rules: List<Rule>, filename: String?, raw: String?): Pair<Rule, String>? {
        val name = filename?.lowercase().orEmpty()
        val active = rules.filter { it.enabled && it.router && !it.kind.browser }
        val known = (Catalog.types + rules.map { it.kind })
            .filterNot { it.browser || it.wildcard }
            .filter { name.endsWith(".${it.ext}") }.maxByOrNull { it.ext.length }
        if (known != null) {
            val explicit = rules.firstOrNull { it.kind == known }
            // A disabled format or a direct system rule excludes that format from wildcard routing.
            if (explicit != null) return if (explicit in active) explicit to known.mime else null
        }
        val type = known?.mime ?: raw?.substringBefore(';')?.trim()?.lowercase() ?: return null
        if (known == null) {
            if (type == generic || type == "*/*") return null
            val matches = rules.filter { !it.kind.browser && !it.kind.wildcard &&
                canonical(it.kind.mime) == canonical(type) }
            if (matches.isNotEmpty()) {
                val only = matches.singleOrNull()?.takeIf { it in active } ?: return null
                return only to only.kind.mime
            }
        }
        if (!type.startsWith("video/") && known?.group != "视频") return null
        return (active.find { it.kind == Catalog.video } ?: return null) to canonical(type)
    }
}

data class Retry(val failures: Int = 0, val after: Long = 0) {
    fun allowed(now: Long) = failures < 4 && now >= after
    fun failed(now: Long) = Retry(failures + 1, now + (1L shl failures) * 3_600_000)
}
