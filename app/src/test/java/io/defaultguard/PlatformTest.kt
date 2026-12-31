package io.defaultguard

import android.content.*
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformTest {
    @Test fun storeRoundTripAndDisable() {
        val c = RuntimeEnvironment.getApplication()
        val r = Rule(Catalog.custom("note", "text/plain"), "reader/reader.View", router = true)
        Store(c).save(listOf(r))
        val db = Store(c)
        assertEquals(listOf(r), db.decode(db.export()))
        db.save(listOf(r.copy(enabled = false)))
        assertFalse(Store(c).rules().single().enabled)
        assertThrows(IllegalArgumentException::class.java) { db.save(listOf(r, r)) }
        assertFalse(Store(c).rules().single().enabled)
    }
    @Test fun grantAndIsolation() {
        val uri = Uri.parse("content://test/1")
        val target = ComponentName("reader", "reader.View")
        val out = outgoing(uri, "application/pdf", target)
        assertEquals(uri, out.clipData!!.getItemAt(0).uri)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, out.flags)
        assertEquals(target, out.component)
        assertEquals(Intent.ACTION_VIEW, out.action)
        assertThrows(IllegalArgumentException::class.java) { outgoing(uri, "text/plain", ComponentName("io.defaultguard", "Router")) }
        assertThrows(IllegalArgumentException::class.java) { outgoing(Uri.parse("file:///tmp/x"), "text/plain", target) }
    }
    @Test fun frameworkMatch() {
        val f = IntentFilter(Intent.ACTION_VIEW).apply { addDataType("video/*"); addDataScheme("content") }
        assertTrue(f.matchData("video/mp4","content",null) >= 0)
        assertTrue(f.matchData("application/octet-stream","content",null) < 0)
        assertTrue(f.matchData(null,"content",null) < 0)
    }

    @Test fun schedulePauseResumeAndRollback() {
        val c = RuntimeEnvironment.getApplication()
        val db = Store(c)
        val initial = listOf(Rule(Catalog.types.first(), "reader/reader.View"))
        db.save(initial)
        db.save(listOf(initial.single().copy(target = "other/other.View")))
        assertEquals(initial, Store(c).previous())
        db.save(db.previous()!!)
        assertEquals(initial, db.rules())
        val jobs = c.getSystemService(android.app.job.JobScheduler::class.java)
        db.cadence = Cadence.FAST
        Schedule.sync(c)
        assertEquals(900000L, jobs.getPendingJob(Schedule.PERIODIC)!!.intervalMillis)
        Schedule.event(c)
        Schedule.event(c)
        assertNotNull(jobs.getPendingJob(Schedule.EVENT))
        db.paused = true
        Schedule.sync(c)
        Schedule.event(c)
        assertNull(jobs.getPendingJob(Schedule.EVENT))
        assertNull(jobs.getPendingJob(Schedule.PERIODIC))
        assertTrue(Store(c).paused)
        db.paused = false
        db.cadence = Cadence.ECO
        Schedule.sync(c)
        assertEquals(21600000L, jobs.getPendingJob(Schedule.PERIODIC)!!.intervalMillis)
    }
}
