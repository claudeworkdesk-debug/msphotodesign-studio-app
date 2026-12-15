package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.data.BuiltInLooks
import pl.msphotodesign.studio.imaging.LightroomPreset
import pl.msphotodesign.studio.imaging.LookMath

class LookMathTest {
    private val look = BuiltInLooks.TRZCIONKA
    private val lut = LookMath.buildLut(look)

    private fun run(r: Float, g: Float, b: Float): FloatArray {
        val o = FloatArray(3); LookMath.pixel(look, lut, r, g, b, o); return o
    }

    /** Wartości referencyjne z kalibracji (port algorytmu w Pythonie); tolerancja na PCHIP vs interpolacja liniowa. */
    @Test fun matchesCalibrationReference() {
        val cases = listOf(
            floatArrayOf(0f, 0f, 0f) to floatArrayOf(0.011f, 0.002f, 0f),
            floatArrayOf(1f, 1f, 1f) to floatArrayOf(0.998f, 0.957f, 0.907f),
            floatArrayOf(.5f, .5f, .5f) to floatArrayOf(0.459f, 0.419f, 0.354f),
            floatArrayOf(.25f, .55f, .2f) to floatArrayOf(0.114f, 0.340f, 0.012f),
            floatArrayOf(.9f, .7f, .6f) to floatArrayOf(0.941f, 0.618f, 0.446f),
            floatArrayOf(.2f, .3f, .7f) to floatArrayOf(0.119f, 0.209f, 0.645f),
            floatArrayOf(.8f, .2f, .15f) to floatArrayOf(0.869f, 0.053f, 0f)
        )
        for ((inp, exp) in cases) {
            val o = run(inp[0], inp[1], inp[2])
            for (k in 0..2) assertEquals("in=${inp.toList()} ch=$k", exp[k], o[k], 0.03f)
        }
    }

    @Test fun warmMidtonesAndOliveGreens() {
        val grey = run(.5f, .5f, .5f)
        assertTrue("półtony ciepłe", grey[0] - grey[2] > 0.08f)
        // zieleń 120° ma być przyciemniona względem wejścia
        val green = run(.2f, .6f, .2f)
        assertTrue("zieleń ciemniejsza", green[1] < 0.5f)
    }

    @Test fun neutralityAndRangeInvariants() {
        val white = run(1f, 1f, 1f)
        assertTrue("brak czystej bieli w B", white[2] < 0.95f)
        for (v in listOf(0f, .1f, .3f, .6f, .9f, 1f)) run(v, v, v).forEach { assertTrue(it in 0f..1f) }
        // monotoniczność jasności dla szarości
        var prev = -1f
        for (i in 0..20) { val o = run(i / 20f, i / 20f, i / 20f); val l = .3f * o[0] + .59f * o[1] + .11f * o[2]; assertTrue(l >= prev - 1e-3f); prev = l }
    }

    @Test fun parsesHslAndSplitToning() {
        val xmp = """crs:HueAdjustmentGreen="-50" crs:SaturationAdjustmentGreen="-20" crs:LuminanceAdjustmentGreen="-30"
            crs:SplitToningShadowHue="220" crs:SplitToningShadowSaturation="30" crs:SplitToningHighlightHue="40" crs:SplitToningHighlightSaturation="20" """
        val l = LightroomPreset.parse(xmp, "id", "x")!!
        assertEquals(-0.5f, l.hsl!![3], 1e-4f)
        assertEquals(-0.2f, l.hsl!![8 + 3], 1e-4f)
        assertEquals(-0.3f, l.hsl!![16 + 3], 1e-4f)
        assertEquals(9, l.grade!!.size)
        assertTrue("cienie chłodne (B > R)", l.grade!![2] > l.grade!![0])
        assertTrue("światła ciepłe (R > B)", l.grade!![6] > l.grade!![8])
    }
}
