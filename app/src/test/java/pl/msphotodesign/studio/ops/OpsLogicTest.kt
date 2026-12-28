package pl.msphotodesign.studio.ops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState
import pl.msphotodesign.studio.data.ExifInfo
import pl.msphotodesign.studio.data.SourceType
import java.util.Calendar
import java.util.TimeZone

class OpsLogicTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(h: Int) = Calendar.getInstance(utc).apply { timeInMillis = 0; set(2026, 5, 1, h, 30, 0) }.timeInMillis

    private fun photo(name: String, hour: Int = 12, rating: Int = 0, rejected: Boolean = false, tag: String = "", status: PhotoStatus = PhotoStatus.OCZEKUJE) =
        PhotoItem(name, "/x/$name", name, SourceType.DEMO, status, ExifInfo(), at(hour), rating = rating, rejected = rejected, tag = tag)

    private val photos = listOf(
        photo("a.jpg", 10, rating = 5, tag = "Panna Młoda"),
        photo("b.jpg", 14, rating = 2, status = PhotoStatus.WYDRUKOWANO),
        photo("c.jpg", 23, rejected = true),
        photo("d.jpg", 1, rating = 3, tag = "Goście")
    )

    @Test
    fun filterModes() {
        fun names(f: PhotoFilter) = f.apply(photos, utc).map { it.name }
        assertEquals(4, names(PhotoFilter()).size)
        assertEquals(setOf("a.jpg", "d.jpg"), names(PhotoFilter(FilterMode.STARS3)).toSet())
        assertEquals(listOf("c.jpg"), names(PhotoFilter(FilterMode.REJECTED)))
        assertEquals(listOf("b.jpg"), names(PhotoFilter(FilterMode.PRINTED)))
        assertEquals(setOf("a.jpg", "c.jpg", "d.jpg"), names(PhotoFilter(FilterMode.UNPRINTED)).toSet())
    }

    @Test
    fun sortAndSearch() {
        assertEquals(listOf("c.jpg", "b.jpg", "a.jpg", "d.jpg"), PhotoFilter().apply(photos, utc).map { it.name })
        assertEquals(listOf("d.jpg", "a.jpg", "b.jpg", "c.jpg"), PhotoFilter(newestFirst = false).apply(photos, utc).map { it.name })
        assertEquals(listOf("a.jpg"), PhotoFilter(query = "młoda").apply(photos, utc).map { it.name })
        assertEquals(listOf("b.jpg"), PhotoFilter(query = "B.JP").apply(photos, utc).map { it.name })
    }

    @Test
    fun hourRangeIncludingMidnightWrap() {
        assertEquals(setOf("a.jpg", "b.jpg"), PhotoFilter(fromHour = 10, toHour = 14).apply(photos, utc).map { it.name }.toSet())
        assertEquals(setOf("c.jpg", "d.jpg"), PhotoFilter(fromHour = 22, toHour = 2).apply(photos, utc).map { it.name }.toSet())
        assertFalse(PhotoFilter().active); assertTrue(PhotoFilter(fromHour = 8).active)
    }

    @Test
    fun statsAndHourlyBuckets() {
        val now = 100 * EventStats.HOUR_MS + 5
        val s = EventStats().onImported().onImported().onPrinted(2, now).onPrinted(1, now - EventStats.HOUR_MS).onExport().onFailed()
        assertEquals(2, s.imported); assertEquals(3, s.printed); assertEquals(1, s.exports); assertEquals(1, s.failed)
        val h = s.hourly(now, 3)
        assertEquals(listOf(0, 1, 2), h.map { it.second })
        assertEquals(1.5, s.perHourAverage(now), 1e-9)
    }

    @Test
    fun paperLevelsAndWarnings() {
        var p = PaperState()
        assertEquals(108, p.remaining)
        val before = PaperState(108, 11)
        val after = before.consume(1)
        assertEquals(PaperLevel.LOW, after.level)
        assertTrue(after.warningAfter(before)!!.contains("10"))
        assertNull(after.consume(1).warningAfter(after))
        val empty = PaperState(108, 1).consume(5)
        assertEquals(0, empty.remaining); assertEquals(PaperLevel.EMPTY, empty.level)
        assertTrue(empty.warningAfter(PaperState(108, 1))!!.contains("pusta"))
        p = empty.newCassette(); assertEquals(108, p.remaining)
        assertEquals(PaperState(50, 50), PaperState(108, 108).withCapacity(50))
    }

    @Test
    fun batteryTiersAndNotifications() {
        assertEquals(BatteryTier.OK, BatteryPolicy.tier(50, false))
        assertEquals(BatteryTier.LOW, BatteryPolicy.tier(20, false))
        assertEquals(BatteryTier.CRITICAL, BatteryPolicy.tier(10, false))
        assertEquals(BatteryTier.OK, BatteryPolicy.tier(5, true))
        assertEquals(BatteryTier.OK, BatteryPolicy.tier(null, false))
        assertTrue(BatteryPolicy.shouldNotify(BatteryTier.OK, BatteryTier.LOW))
        assertTrue(BatteryPolicy.shouldNotify(BatteryTier.LOW, BatteryTier.CRITICAL))
        assertFalse(BatteryPolicy.shouldNotify(BatteryTier.LOW, BatteryTier.LOW))
        assertFalse(BatteryPolicy.shouldNotify(BatteryTier.CRITICAL, BatteryTier.LOW))
    }

    @Test
    fun batteryHysteresis() {
        assertEquals(BatteryTier.LOW, BatteryPolicy.settle(BatteryTier.LOW, 22, false))   // 21-24% nadal ostrzeżenie
        assertEquals(BatteryTier.OK, BatteryPolicy.settle(BatteryTier.LOW, 25, false))
        assertEquals(BatteryTier.OK, BatteryPolicy.settle(BatteryTier.CRITICAL, 8, true))  // ładowanie kasuje
        assertEquals(BatteryTier.CRITICAL, BatteryPolicy.settle(BatteryTier.OK, 9, false))
    }

    @Test
    fun alertsList() {
        val a = AlertBuilder.build(BatteryInfo(15, false), 8, PaperState(108, 0))
        assertEquals(listOf("tablet:LOW", "camera:CRITICAL", "paper:EMPTY"), a.map { it.key })
        assertTrue(AlertBuilder.build(BatteryInfo(15, true), null, PaperState()).isEmpty())
    }

    @Test
    fun pinHashing() {
        assertTrue(PinLock.isValid("0123")); assertFalse(PinLock.isValid("12a4")); assertFalse(PinLock.isValid("123"))
        val salt = PinLock.newSalt()
        val h = PinLock.hash("4321", salt)
        assertFalse(h.contains("4321"))
        assertTrue(PinLock.verify("4321", salt, h)); assertFalse(PinLock.verify("1234", salt, h))
        assertFalse(PinLock.verify("4321", null, null))
        assertFalse(PinLock.newSalt() == salt)
    }

    @Test
    fun queueRecovery() {
        fun job(id: String, st: PrintState) = PrintJobItem(id, "p$id", "n", 1, st, 0.6f)
        val r = QueueRecovery.recover(
            listOf(job("1", PrintState.QUEUED), job("2", PrintState.PREPARING), job("3", PrintState.DIALOG), job("4", PrintState.SENDING), job("5", PrintState.DONE), job("6", PrintState.QUEUED)),
            photoExists = { it != "p6" }
        ).associateBy { it.id }
        assertEquals(PrintState.QUEUED, r["1"]!!.state)
        assertEquals(PrintState.QUEUED, r["2"]!!.state); assertEquals(0f, r["2"]!!.progress, 0f)
        assertEquals(PrintState.INTERRUPTED, r["3"]!!.state)
        assertEquals(PrintState.INTERRUPTED, r["4"]!!.state)
        assertEquals("Przerwano – ponów", r["4"]!!.note)
        assertEquals(PrintState.DONE, r["5"]!!.state)
        assertEquals(PrintState.FAILED, r["6"]!!.state)
    }

    @Test
    fun backupDecision() {
        val l = BackupPlan.LocalMeta("a.jpg", 100, 5)
        assertTrue(BackupPlan.shouldCopy(l, null, null))
        assertTrue(BackupPlan.shouldCopy(l, 99, "100:5"))
        assertFalse(BackupPlan.shouldCopy(l, 100, "100:5"))
        assertFalse(BackupPlan.shouldCopy(l, 100, null))
        assertTrue(BackupPlan.shouldCopy(l, 100, "100:4"))
        assertEquals("Wesele Ania_Tomek", BackupPlan.folderName("Wesele Ania/Tomek", "x"))
        assertEquals("Event_1", BackupPlan.folderName("", "Event_1"))
    }

    @Test
    fun backupProgress() {
        assertEquals(0.5f, BackupStatus(total = 4, copied = 1, skipped = 1).progress, 0f)
        assertEquals(0f, BackupStatus().progress, 0f)
    }
}
