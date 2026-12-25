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
            if (!k.browser) assertTrue("$k", c.packageName in ids)
        }
    }
    @Test fun explicitBypass() {
        val intent = outgoing(Uri.parse("content://io.fixture/test"), "video/mp4",
            ComponentName("io.fixture.first", "io.fixture.Reader"))
        assertEquals("io.fixture.first", intent.resolveActivity(c.packageManager)?.packageName)
    }
}
