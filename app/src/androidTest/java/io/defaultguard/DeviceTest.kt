package io.defaultguard

import android.content.*
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun competingHandlers() {
        for (k in Catalog.types) {
            val snap = c.inspect(probe(k))
            val ids = snap.candidates.map { it.id().packageName }
            assertTrue("$k $ids", "io.fixture.first" in ids && "io.fixture.second" in ids)
        }
    }
    @Test fun explicitBypass() {
        val intent = outgoing(Uri.parse("content://io.fixture/test"), "video/mp4",
            ComponentName("io.fixture.first", "io.fixture.Reader"))
        assertEquals("io.fixture.first", intent.resolveActivity(c.packageManager)?.packageName)
    }
    @Test fun readGrantAcrossTwoHops() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun command(line: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(line)).bufferedReader().use { it.readText() }
        val db = Store(c)
        val old = db.rules()
        try {
            val kind = Catalog.types.single { it.ext == "txt" }
            db.save(listOf(Rule(kind, "io.fixture.second/io.fixture.Reader", router = true)))
            val start = System.currentTimeMillis() / 1000
            command("am start -W -n io.fixture.first/io.fixture.Sender")
            repeat(20) {
                Thread.sleep(500)
                val log = command("logcat -d -v epoch -s GuardFixture:I")
                if (log.lineSequence().any {
                    (it.substringBefore('.').trim().toLongOrNull() ?: 0) >= start &&
                        it.contains("io.fixture.second received text/plain")
                }) return
            }
            fail("No grant observed. " + db.logs().take(300))
        } finally { db.save(old) }
    }
}
