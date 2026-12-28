package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.data.BuiltInLooks
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.LookParams
import pl.msphotodesign.studio.imaging.LightroomPreset
import pl.msphotodesign.studio.imaging.XmpExport

class XmpExportTest {

    private fun assertLookEquals(a: LookParams, b: LookParams, tol: Float = 0.006f) {
        assertEquals(a.exposure, b.exposure, 0.006f)
        assertEquals(a.contrast, b.contrast, tol)
        assertEquals(a.highlights, b.highlights, tol)
        assertEquals(a.shadows, b.shadows, tol)
        assertEquals(a.whites, b.whites, tol)
        assertEquals(a.blacks, b.blacks, tol)
        assertEquals(a.saturation, b.saturation, tol)
        assertEquals(a.vibrance, b.vibrance, tol)
        assertEquals(a.temperature, b.temperature, tol)
        assertEquals(a.tint, b.tint, tol)
        assertEquals(a.gray, b.gray)
        assertEquals(a.curve == null, b.curve == null)
        a.curve?.zip(b.curve!!)?.forEach { (x, y) -> assertEquals(x, y, 0.6f) }
        assertEquals(a.hsl == null, b.hsl == null)
        a.hsl?.zip(b.hsl!!)?.forEach { (x, y) -> assertEquals(x, y, tol) }
        assertEquals(a.grade == null, b.grade == null)
        a.grade?.zip(b.grade!!)?.forEach { (x, y) -> assertEquals(x, y, 0.004f) }
    }

    private val source = """
        <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
        <rdf:Description xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
           crs:Exposure2012="+0.35" crs:Contrast2012="+25" crs:Highlights2012="-40" crs:Shadows2012="+30"
           crs:Whites2012="+10" crs:Blacks2012="-15" crs:Saturation="-10" crs:Vibrance="+20"
           crs:IncrementalTemperature="+20" crs:IncrementalTint="-10" crs:ConvertToGrayscale="False"
           crs:HueAdjustmentRed="+10" crs:SaturationAdjustmentGreen="-30" crs:LuminanceAdjustmentOrange="+15"
           crs:SplitToningShadowHue="220" crs:SplitToningShadowSaturation="30"
           crs:SplitToningHighlightHue="40" crs:SplitToningHighlightSaturation="20">
          <crs:Name><rdf:Alt><rdf:li xml:lang="x-default">Test &amp; Look</rdf:li></rdf:Alt></crs:Name>
          <crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 0</rdf:li><rdf:li>64, 80</rdf:li><rdf:li>192, 200</rdf:li><rdf:li>255, 255</rdf:li></rdf:Seq></crs:ToneCurvePV2012>
        </rdf:Description></rdf:RDF></x:xmpmeta>
    """.trimIndent()

    @Test fun lookRoundTripThroughXmp() {
        val original = LightroomPreset.parse(source, "a", "x")!!
        assertNotNull(original.grade); assertNotNull(original.hsl)
        val xmp = XmpExport.toXmp(original)
        val back = LightroomPreset.parse(xmp, "b", "x")!!
        assertLookEquals(original, back)
        assertEquals("Test & Look", back.name)
    }

    @Test fun grayLookRoundTrip() {
        val l = LookParams("g", "Mono", contrast = 0.4f, gray = true, whites = 0.1f)
        val back = LightroomPreset.parse(XmpExport.toXmp(l), "b", "x")!!
        assertLookEquals(l, back)
    }

    @Test fun builtInLookRoundTripKeepsToneAndTint() {
        val l = BuiltInLooks.TRZCIONKA
        val back = LightroomPreset.parse(XmpExport.export(l.name, EditStyle.of(l)), "b", "x")!!
        assertEquals(l.contrast, back.contrast, 0.006f)
        assertEquals(l.temperature, back.temperature, 0.006f)
        assertEquals(l.curve!!.size, back.curve!!.size)
        assertEquals(l.hsl!!.size, back.hsl!!.size)
        assertNotNull(back.grade) // półtony nie mają odpowiednika w Split Toning – cienie i światła tak
    }

    @Test fun strengthScalesLookValues() {
        val l = LookParams("s", "S", contrast = 0.5f, saturation = 0.4f)
        val half = XmpExport.lookOf("S", EditStyle.of(l).copy(strength = 0.5f))
        assertEquals(0.25f, half.contrast, 1e-6f)
        assertEquals(0.2f, half.saturation, 1e-6f)
    }

    @Test fun sliderStyleIsApproximatedAndParsable() {
        val mono = LightroomPreset.parse(XmpExport.export("White", EditStyle.of(BwPreset.WHITE_STUDIO)), "a", "x")!!
        assertTrue(mono.gray)
        assertEquals(0.45f * 1.3f, mono.contrast, 0.006f)
        assertEquals(-0.15f, mono.shadows, 0.006f)
        val color = LightroomPreset.parse(XmpExport.export("Kolor", EditStyle.of(BwPreset.COLOR_CONTRAST)), "a", "x")!!
        assertEquals(false, color.gray)
        assertEquals(0.2f, color.saturation, 0.006f)
        assertTrue(XmpExport.export("Kolor", EditStyle.of(BwPreset.SOFT_GLOW)).contains("crs:Clarity2012=\"-40\""))
    }

    @Test fun fileNameIsSafe() {
        assertEquals("Mój preset_ 1.xmp", XmpExport.fileName("Mój preset/ 1"))
        assertEquals("preset.xmp", XmpExport.fileName("  "))
    }
}
