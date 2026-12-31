package io.defaultguard

import android.content.ComponentName
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Replaces only Shizuku transport. Both PackageManager and the Shell writer are real. */
@RunWith(AndroidJUnit4::class)
class RecoveryTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val c = inst.targetContext
    private fun shell(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(
        inst.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText().trim() }

    @Test fun clearDetectRestoreAndUnlock() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposable") == "true")
        assumeTrue(shell("getprop ro.kernel.qemu") == "1")
        val db = Store(c)
        val old = db.rules()
        val first = ComponentName("io.fixture.first", "io.fixture.Reader")
        val cp = c.applicationInfo.sourceDir + ":" + inst.context.applicationInfo.sourceDir
        var calls = 0
        var allowed = true
        val service = object : IGuard.Stub() {
            override fun destroy() = Unit
            override fun applyChoice(mime: String, target: ComponentName, candidates: Array<ComponentName>,
                                     match: Int, user: Int): String {
                check(target == first && user == 0)
                calls++
                val args = candidates.joinToString(" ") { it.flattenToString() }
                val output = shell("/system/bin/env CLASSPATH=$cp /system/bin/app_process /system/bin " +
                    "io.defaultguard.ShellProbe $mime $args")
                return if (output.contains("SHELL_RESULT=request accepted")) "" else output.ifBlank { "No Shell response" }
            }
        }
        val bridge = object : ShellConnection {
            override fun online() = true
            override fun granted() = allowed
            override fun connect(context: Context, block: (IGuard) -> Unit) = block(service)
        }
        val list = Catalog.types.filter { it.ext in setOf("pdf","mp4","mkv","avi","zip","docx","txt") }
            .map { Rule(it, first.flattenToString()) }
        fun clear() { shell("cmd package clear-package-preferred-activities io.fixture.first") }
        try {
            db.save(list)
            repeat(2) {
                clear()
                assertTrue(list.none { c.inspect(probe(it.kind)).current == first })
                Guard.checkAll(c, bridge)
                for (r in list) {
                    assertEquals(db.logs().take(1500), first, c.inspect(probe(r.kind)).current)
                    assertTrue(db.status(r.kind), db.status(r.kind).contains("探针一致"))
                }
                Guard.checkAll(c, bridge)
                assertEquals(list.size * (it + 1), calls)
            }
            clear()
            allowed = false
            Guard.checkAll(c, bridge)
            assertTrue(list.none { c.inspect(probe(it.kind)).current == first })
            allowed = true
            db.save(list.map { it.copy(enabled = false) })
            Guard.checkAll(c, bridge)
            assertEquals(2 * list.size, calls)
        } finally {
            clear()
            db.save(old)
        }
    }

    @Test fun realShizuku() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("shizuku") == "true")
        check(shell("getprop ro.kernel.qemu") == "1")
        val db = Store(c)
        val old = db.rules()
        val first = ComponentName("io.fixture.first", "io.fixture.Reader")
        val rules = Catalog.types.filter { it.ext in setOf("pdf", "mp4", "mkv", "zip", "txt", "avi", "docx") }
            .map { Rule(it, first.flattenToString()) }
        try {
            for (attempt in 1..50) {
                if (Access.granted()) break
                Thread.sleep(200)
            }
            assertTrue("Shizuku online=${Access.online()}", Access.granted())
            db.save(rules)
            repeat(2) {
                shell("cmd package clear-package-preferred-activities io.fixture.first")
                assertTrue(rules.none { c.inspect(probe(it.kind)).current == first })
                Guard.checkAll(c)
                rules.forEach { r ->
                    assertEquals(db.logs().take(1800), first, c.inspect(probe(r.kind)).current)
                }
                Thread.sleep(1000)
            }
            // Exercise the real JobService without waiting for an entire periodic window.
            Schedule.sync(c)
            shell("cmd package clear-package-preferred-activities io.fixture.first")
            assertTrue(rules.none { c.inspect(probe(it.kind)).current == first })
            val response = shell("cmd jobscheduler run -f io.defaultguard 36")
            for (attempt in 1..60) {
                if (rules.all { c.inspect(probe(it.kind)).current == first }) break
                Thread.sleep(500)
            }
            for (r in rules) assertEquals("$response ${db.logs().take(1000)}", first, c.inspect(probe(r.kind)).current)
            db.paused = true
            Schedule.sync(c)
            shell("cmd package clear-package-preferred-activities io.fixture.first")
            Guard.checkAll(c)
            assertTrue(rules.none { c.inspect(probe(it.kind)).current == first })
        } finally {
            db.paused = false
            db.save(old)
            Schedule.sync(c)
            shell("cmd package clear-package-preferred-activities io.fixture.first")
        }
    }
}
