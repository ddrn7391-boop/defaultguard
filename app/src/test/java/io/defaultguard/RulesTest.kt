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
        for (ext in listOf("PDF","*","a/b","")) assertThrows(IllegalArgumentException::class.java) {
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
    @Test fun aliasesForOpaqueUris() {
        for ((alias, ext) in mapOf("VIDEO/MKV; version=1" to "mkv", "video/avi" to "avi",
            "application/x-zip-compressed" to "zip", "text/xml" to "xml")) {
            assertEquals(rule(ext), Routing.choose(rules, "42", alias)?.first)
        }
        assertTrue("video/matroska" in Routing.alternatives("video/x-matroska"))
        assertNull(Routing.choose(rules + rule("*") +
            Rule(Catalog.custom("xyz", "video/mkv"), "x", router = true), null, "video/mkv"))
    }

    @Test fun mostSpecificExtensionWins() {
        val compound = Rule(Catalog.custom(".TAR.GZ", "application/gzip"), "archive", router = true)
        assertEquals(compound, Routing.choose(rules + compound, "a.TAR.Gz", Routing.generic)?.first)
        assertEquals(rule("gz"), Routing.choose(rules, "a.tar.gz", null)?.first)
        assertThrows(IllegalArgumentException::class.java) { Catalog.custom("a..b", "text/plain") }
    }

    @Test fun disabledFormatExcludesWildcard() {
        val all = listOf(rule("*"), rule("mp4").copy(enabled = false))
        assertNull(Routing.choose(all, "movie.mp4", "video/*"))
        assertNull(Routing.choose(all, null, "video/mp4"))
        assertEquals(rule("*"), Routing.choose(all, "movie.mkv", Routing.generic)?.first)
    }
    @Test fun smartScheduleExpires() {
        assertEquals(3600000L, Cadence.SMART.interval(1, 0))
        assertEquals(900000L, Cadence.SMART.interval(1234, 1000))
        assertEquals(3600000L, Cadence.SMART.interval(7201000, 1000))
        assertEquals(3600000L, Cadence.SMART.interval(1, 1000))
        assertEquals(21600000L, Cadence.ECO.interval(1234, 1000))
    }
}
