package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.imaging.LightroomPreset

class LightroomPresetTest {

    private val xmp = """
        <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
        <rdf:Description xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
           crs:Exposure2012="+0.50" crs:Contrast2012="+25" crs:Highlights2012="-40" crs:Shadows2012="+30"
           crs:Whites2012="+10" crs:Blacks2012="-15" crs:Saturation="-10" crs:Vibrance="+20"
           crs:IncrementalTemperature="+20" crs:IncrementalTint="-10" crs:ConvertToGrayscale="False">
          <crs:Name><rdf:Alt><rdf:li xml:lang="x-default">Wedding Airy</rdf:li></rdf:Alt></crs:Name>
          <crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 0</rdf:li><rdf:li>64, 80</rdf:li><rdf:li>192, 200</rdf:li><rdf:li>255, 255</rdf:li></rdf:Seq></crs:ToneCurvePV2012>
        </rdf:Description></rdf:RDF></x:xmpmeta>
    """.trimIndent()

    private val lrtemplate = """
        s = {
            id = "ABC",
            internalName = "Moody BW",
            title = "Moody BW",
            value = {
                settings = {
                    ConvertToGrayscale = true,
                    Contrast2012 = 40,
                    Exposure2012 = -0.25,
                    ToneCurvePV2012 = {
                        0, 10,
                        128, 120,
                        255, 250,
                    },
                },
            },
        }
    """.trimIndent()

    @Test fun parsesXmp() {
        val l = LightroomPreset.parse(xmp, "id", "fallback")!!
        assertEquals("Wedding Airy", l.name)
        assertEquals(0.5f, l.exposure, 1e-4f)
        assertEquals(0.25f, l.contrast, 1e-4f)
        assertEquals(-0.4f, l.highlights, 1e-4f)
        assertEquals(0.3f, l.shadows, 1e-4f)
        assertEquals(-0.15f, l.blacks, 1e-4f)
        assertEquals(0.2f, l.temperature, 1e-4f)
        assertEquals(-0.1f, l.tint, 1e-4f)
        assertEquals(false, l.gray)
        assertEquals(8, l.curve!!.size)
    }

    @Test fun parsesLrtemplate() {
        val l = LightroomPreset.parse(lrtemplate, "id", "fallback")!!
        assertEquals("Moody BW", l.name)
        assertTrue(l.gray)
        assertEquals(0.4f, l.contrast, 1e-4f)
        assertEquals(-0.25f, l.exposure, 1e-4f)
        assertEquals(listOf(0f, 10f, 128f, 120f, 255f, 250f), l.curve)
    }

    @Test fun rejectsUnrelatedText() {
        assertNull(LightroomPreset.parse("hello world", "id", "x"))
    }

    @Test fun curveIsMonotoneAndHitsPoints() {
        val lut = LightroomPreset.curveLut(listOf(0f, 0f, 64f, 80f, 192f, 200f, 255f, 255f), 1024)
        assertEquals(0f, lut[0], 1e-3f)
        assertEquals(1f, lut[1023], 1e-3f)
        assertEquals(80f / 255f, lut[(64f / 255f * 1023).toInt()], 0.01f)
        for (i in 1 until lut.size) assertTrue("monotonic at $i", lut[i] >= lut[i - 1] - 1e-5f)
        assertNotNull(lut)
    }

    @Test(timeout = 5000) fun parsesElementsAndSurvivesHugeWhitespaceRun() {
        val ok = LightroomPreset.parse("<crs:Contrast2012>  +25 </crs:Contrast2012>", "id", "x")
        assertEquals(0.25f, ok!!.contrast, 1e-4f)
        // dawniej zagnieżdżone kwantyfikatory dawały czas kwadratowy dla długiego ciągu białych znaków bez znacznika zamykającego
        val evil = "<crs:A>x" + " ".repeat(300_000)
        assertNull(LightroomPreset.parse(evil, "id", "x"))
    }
}
