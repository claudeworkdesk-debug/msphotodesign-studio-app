package pl.msphotodesign.studio.print.ipp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IppPrinterStatusTest {
    private fun info(state: Int? = 3, reasons: List<String> = listOf("none"), markers: List<Int> = emptyList(), accepting: Boolean? = true) =
        IppPrinterInfo(state, reasons, markers, emptyList(), emptyList(), "Canon SELPHY CP1500", accepting, emptyList())

    @Test fun ready() = assertEquals(PrinterHealth.READY, IppPrinterStatus.classify(info()))
    @Test fun printing() = assertEquals(PrinterHealth.PRINTING, IppPrinterStatus.classify(info(state = 4)))
    @Test fun noPaper() = assertEquals(PrinterHealth.NO_PAPER, IppPrinterStatus.classify(info(state = 5, reasons = listOf("media-empty-error"))))
    @Test fun noCassette() = assertEquals(PrinterHealth.NO_INK, IppPrinterStatus.classify(info(reasons = listOf("marker-supply-empty-error"))))
    @Test fun emptyMarkerLevel() = assertEquals(PrinterHealth.NO_INK, IppPrinterStatus.classify(info(markers = listOf(0))))
    @Test fun jam() = assertEquals(PrinterHealth.JAM, IppPrinterStatus.classify(info(reasons = listOf("media-jam-error", "media-empty"))))
    @Test fun offline() = assertEquals(PrinterHealth.OFFLINE, IppPrinterStatus.classify(info(accepting = false)))
    @Test fun stoppedWithoutReason() = assertEquals(PrinterHealth.ERROR, IppPrinterStatus.classify(info(state = 5)))
    @Test fun lowWarningIsStillReady() = assertEquals(PrinterHealth.READY, IppPrinterStatus.classify(info(reasons = listOf("marker-supply-low-warning"))))

    @Test
    fun snapshotIgnoresUnknownLevels() {
        assertEquals(35, IppPrinterStatus.snapshot(info(markers = listOf(-3, 35, 80))).supplyPercent)
        assertNull(IppPrinterStatus.snapshot(info(markers = listOf(-2))).supplyPercent)
    }

    @Test
    fun jobProgress() {
        assertEquals(IppJobPhase.WAITING, IppJobProgress.of(3, null, 2).phase)
        val mid = IppJobProgress.of(5, 1, 2)
        assertEquals(IppJobPhase.PROCESSING, mid.phase)
        assertTrue(mid.progress > 0.5f && mid.progress < 0.95f)
        assertTrue(IppJobProgress.of(9, 2, 2).terminal)
        assertEquals(1f, IppJobProgress.of(9, 2, 2).progress, 0f)
        assertEquals(IppJobPhase.ABORTED, IppJobProgress.of(8, null, 1, listOf("media-jam")).phase)
        assertTrue(IppJobProgress.of(8, null, 1, listOf("media-jam")).note.contains("media-jam"))
        assertEquals(IppJobPhase.CANCELED, IppJobProgress.of(7, null, 1).phase)
    }

    @Test
    fun mediaChoice() {
        assertEquals("na_index-4x6_4x6in", IppMedia.choose(listOf("iso_a4_210x297mm"), listOf("na_index-4x6_4x6in", "na_letter_8.5x11in")))
        assertEquals("custom_4x6_foo", IppMedia.choose(emptyList(), listOf("custom_4x6_foo")))
        assertNull(IppMedia.choose(listOf("iso_a4_210x297mm"), emptyList()))
    }
}
