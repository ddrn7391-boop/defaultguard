package io.defaultguard

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private fun rule(ext: String) = Rule(Catalog.types.single { it.ext == ext }, "reader/$ext", router = true)
    private val formats = "pdf doc docx xls xlsx ppt pptx txt md csv json xml html zip rar 7z tar gz epub mobi mp4 mkv avi mov flv webm wmv m4v 3gp ts mpeg rmvb".split(" ")
    private val rules = formats.map(::rule)
    @Test fun catalog() {
        assertEquals(32, rules.size)
        assertEquals(Catalog.types.size, Catalog.types.distinctBy { it.ext }.size)
    }
    @Test fun missingAndGeneric() {
        for (r in rules) for (mime in listOf(null, Routing.generic, "*/*"))
            assertEquals(r to r.kind.mime, Routing.choose(rules, "X.${r.kind.ext.uppercase()}", mime))
    }
    @Test fun mismatchUsesKnownExtension() {
        assertEquals(rule("mp4"), Routing.choose(rules, "film.mp4", "application/pdf")?.first)
    }
    @Test fun opaqueUriWithType() {
        assertEquals(rule("mkv"), Routing.choose(rules, "835", "Video/X-Matroska; foo")?.first)
        assertNull(Routing.choose(rules, null, Routing.generic))
    }
    @Test fun videoFallback() {
        val all = rule("*")
        for (r in rules.filter { it.kind.group == "视频" })
            assertEquals(all to r.kind.mime, Routing.choose(listOf(all), "f.${r.kind.ext}", null))
        assertEquals(rule("avi"), Routing.choose(rules + all, "f.avi", "video/*")?.first)
        assertNull(Routing.choose(listOf(all), "f.pdf", "video/mp4"))
    }
    @Test fun unlockAndReplace() {
        val r = rule("pdf")
        assertNull(Routing.choose(listOf(r.copy(enabled = false)), "x.pdf", null))
        assertNull(Routing.choose(listOf(r.copy(router = false)), "x.pdf", null))
        assertEquals("new", Routing.choose(listOf(r.copy(target = "new")), "x.pdf", null)?.first?.target)
    }
    @Test fun ambiguous() {
        val list = rules + Rule(Catalog.custom(".log", "text/plain"), "log", router = true)
        assertNull(Routing.choose(list, null, "text/plain"))
        assertEquals("log", Routing.choose(list, "x.log", "text/plain")?.first?.target)
    }
    @Test fun invalidTypes() {
        for (ext in listOf("PDF","*","a.b","")) assertThrows(IllegalArgumentException::class.java) {
            Catalog.custom(ext, "video/mp4")
        }
        assertThrows(IllegalArgumentException::class.java) { Catalog.custom("abc", "video/*") }
    }
    @Test fun backoff() {
        var retry = Retry()
        repeat(4) {
            val now = retry.after
            assertTrue(retry.allowed(now))
            retry = retry.failed(now)
            assertFalse(retry.allowed(retry.after - 1))
        }
        assertFalse(retry.allowed(Long.MAX_VALUE))
    }
}
