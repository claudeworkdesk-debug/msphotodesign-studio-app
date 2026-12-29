package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.msphotodesign.studio.data.ExifInfo
import pl.msphotodesign.studio.data.PersistedState
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoMeta
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.SourceType
import pl.msphotodesign.studio.data.StateJson
import pl.msphotodesign.studio.ops.WorkList

class WorkListTest {
    private fun p(id: String, marked: Boolean = false, status: PhotoStatus = PhotoStatus.OCZEKUJE, t: Long = 0) =
        PhotoItem(id, "/x/$id", id, SourceType.DEMO, status, ExifInfo(), t, marked = marked)

    private val all = listOf(p("A"), p("B", true), p("C"), p("D", true), p("E"))

    @Test fun withoutMarksWorksOnAllShown() {
        val l = WorkList.of(listOf(p("A"), p("B")))
        assertEquals(listOf("A", "B"), l.map { it.id })
    }

    @Test fun withMarksOnlyMarkedInDisplayOrder() {
        assertEquals(listOf("B", "D"), WorkList.of(all).map { it.id })
    }

    @Test fun stepsForwardAndBackAndStopsAtEnds() {
        val l = WorkList.of(all)
        assertEquals("D", WorkList.step(l, "B", 1))
        assertEquals("B", WorkList.step(l, "D", -1))
        assertNull(WorkList.step(l, "D", 1))
        assertNull(WorkList.step(l, "B", -1))
    }

    @Test fun currentOutsideListJumpsToFirstOrLast() {
        val l = WorkList.of(all)
        assertEquals("B", WorkList.step(l, "C", 1))
        assertEquals("D", WorkList.step(l, "C", -1))
        assertNull(WorkList.step(emptyList(), "C", 1))
    }

    @Test fun positionIsOneBased() {
        val l = WorkList.of(all)
        assertEquals(2 to 2, WorkList.position(l, "D"))
        assertNull(WorkList.position(l, "A"))
    }

    @Test fun printMarkedSkipsAlreadyPrintedAndIsChronological() {
        val ph = listOf(
            p("A", true, t = 30), p("B", true, PhotoStatus.WYDRUKOWANO, t = 10), p("C", true, t = 20), p("D", false, t = 5)
        )
        val (todo, skipped) = WorkList.toPrint(ph)
        assertEquals(listOf("C", "A"), todo.map { it.id })
        assertEquals(1, skipped)
    }

    @Test fun markPersistsAcrossRestart() {
        val st = PersistedState(photoMeta = mapOf("A" to PhotoMeta(marked = true), "B" to PhotoMeta()))
        val back = StateJson.decode(StateJson.encode(st))!!
        assertEquals(true, back.photoMeta["A"]!!.marked)
        assertEquals(false, back.photoMeta["B"]!!.marked)
    }
}
