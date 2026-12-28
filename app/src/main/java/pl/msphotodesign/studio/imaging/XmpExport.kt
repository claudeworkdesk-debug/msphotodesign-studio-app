package pl.msphotodesign.studio.imaging

import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.LookParams
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Eksport stylu do presetu Camera Raw / Lightroom (`.xmp`, atrybuty `crs:`).
 *
 * Looki ([LookParams]) są mapowane 1:1 (odwrotność [LightroomPreset.parse]); "Siła presetu" < 100%
 * skaluje wartości liniowo ku neutralnym (Lightroom nie ma takiego suwaka).
 * Style suwakowe B&W / kolor to tylko PRZYBLIŻENIE: kontrast, biele, cienie, nasycenie, temperatura,
 * konwersja do czerni i bieli, a Glow -> ujemna Clarity. Lightroom nie odtworzy dokładnie
 * silnika Glow/Halation ani wygładzania skóry i prostowania (to ustawienia zdjęcia, nie stylu).
 */
object XmpExport {

    const val LIMITS = "Look z Lightroom jest eksportowany 1:1 (bez Clarity/Dehaze/winiety). " +
        "Style B&W i kolor to przybliżenie: kontrast, biele, cienie, nasycenie, temperatura, " +
        "czerń i biel; Glow -> ujemna Clarity. Retusz skóry i prostowanie nie wchodzą do presetu."

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun List<Float>.scaled(k: Float) = map { it * k }

    /** Look do zapisu: dla stylu z lookiem – look przeskalowany siłą; dla suwaków – przybliżenie. */
    fun lookOf(name: String, style: EditStyle): LookParams {
        val l = style.look
        if (l != null) {
            val k = style.strength.coerceIn(0f, 1f)
            if (k >= 0.999f) return l.copy(name = name)
            return l.copy(
                name = name, exposure = l.exposure * k, contrast = l.contrast * k, highlights = l.highlights * k,
                shadows = l.shadows * k, whites = l.whites * k, blacks = l.blacks * k,
                saturation = l.saturation * k, vibrance = l.vibrance * k, temperature = l.temperature * k,
                tint = l.tint * k,
                curve = l.curve?.chunked(2)?.flatMap { listOf(it[0], lerp(it[0], it[1], k)) },
                grade = l.grade?.scaled(k), hsl = l.hsl?.scaled(k)
            )
        }
        val p = style.preset
        val contrast = if (style.contrast >= 0f) style.contrast * 1.3f else style.contrast
        return LookParams(
            id = "export", name = name,
            contrast = contrast.coerceIn(-1f, 1f), whites = style.whites.coerceIn(-1f, 1f),
            shadows = style.shadows.coerceIn(-1f, 1f), blacks = (p.blackLift / 0.18f).coerceIn(0f, 1f),
            saturation = style.saturation.coerceIn(-1f, 1f),
            temperature = (style.temperature * 0.8f).coerceIn(-1f, 1f), // silnik: 12% vs look: 15%
            gray = p.mono
        )
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun signed(v: Float, scale: Float = 100f) = "%+d".format(Locale.US, (v * scale).roundToInt())

    /** Odcień (0..360) i nasycenie (0..100) strefy z przesunięć RGB (odwrotność tintRgb z parsera). */
    private fun hueSat(o: List<Float>): Pair<Int, Int>? {
        val k = o.max() - o.min()
        if (k < 1e-4f) return null
        val sat = (k / 0.12f * 100f).roundToInt().coerceIn(1, 100)
        val c = o.map { (it / k + 0.5f).coerceIn(0f, 1f) }
        val mx = c.max()
        val d = mx - c.min()
        var h = when {
            d < 1e-6f -> 0f
            mx == c[0] -> ((c[1] - c[2]) / d).let { if (it < 0f) it + 6f else it }
            mx == c[1] -> (c[2] - c[0]) / d + 2f
            else -> (c[0] - c[1]) / d + 4f
        } * 60f
        if (h >= 360f) h -= 360f
        return h.roundToInt() % 360 to sat
    }

    /**
     * Składa plik XMP. [extras] to dodatkowe atrybuty `crs:` (nazwa -> wartość), np. Clarity i Split Toning
     * dla przybliżenia stylów suwakowych.
     */
    fun toXmp(look: LookParams, extras: Map<String, String> = emptyMap()): String {
        val a = LinkedHashMap<String, String>()
        a["Exposure2012"] = "%+.2f".format(Locale.US, look.exposure)
        a["Contrast2012"] = signed(look.contrast)
        a["Highlights2012"] = signed(look.highlights)
        a["Shadows2012"] = signed(look.shadows)
        a["Whites2012"] = signed(look.whites)
        a["Blacks2012"] = signed(look.blacks)
        a["Saturation"] = signed(look.saturation)
        a["Vibrance"] = signed(look.vibrance)
        a["IncrementalTemperature"] = signed(look.temperature)
        a["IncrementalTint"] = signed(look.tint)
        a["ConvertToGrayscale"] = if (look.gray) "True" else "False"
        look.hsl?.let { h ->
            val bands = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
            listOf("HueAdjustment", "SaturationAdjustment", "LuminanceAdjustment").forEachIndexed { g, key ->
                bands.forEachIndexed { i, b -> a[key + b] = signed(h[g * 8 + i]) }
            }
        }
        look.grade?.let { g ->
            hueSat(g.subList(0, 3))?.let { (h, s) -> a["SplitToningShadowHue"] = "$h"; a["SplitToningShadowSaturation"] = "$s" }
            hueSat(g.subList(6, 9))?.let { (h, s) -> a["SplitToningHighlightHue"] = "$h"; a["SplitToningHighlightSaturation"] = "$s" }
        }
        a.putAll(extras)

        val sb = StringBuilder()
        sb.append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        sb.append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"msphotodesign Studio\">\n")
        sb.append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        sb.append("  <rdf:Description rdf:about=\"\"\n")
        sb.append("    xmlns:crs=\"http://ns.adobe.com/camera-raw-settings/1.0/\"\n")
        sb.append("    crs:PresetType=\"Normal\" crs:SupportsAmount=\"False\" crs:SupportsColor=\"True\"\n")
        sb.append("    crs:SupportsMonochrome=\"True\" crs:Version=\"15.0\" crs:ProcessVersion=\"11.0\" crs:HasSettings=\"True\"")
        a.forEach { (k, v) -> sb.append("\n    crs:").append(k).append("=\"").append(esc(v)).append('"') }
        sb.append(">\n")
        sb.append("   <crs:Name><rdf:Alt><rdf:li xml:lang=\"x-default\">").append(esc(look.name)).append("</rdf:li></rdf:Alt></crs:Name>\n")
        look.curve?.let { c ->
            sb.append("   <crs:ToneCurvePV2012>\n    <rdf:Seq>\n")
            c.chunked(2).forEach { sb.append("     <rdf:li>${it[0].roundToInt()}, ${it[1].roundToInt()}</rdf:li>\n") }
            sb.append("    </rdf:Seq>\n   </crs:ToneCurvePV2012>\n")
        }
        sb.append("  </rdf:Description>\n </rdf:RDF>\n</x:xmpmeta>\n<?xpacket end=\"w\"?>\n")
        return sb.toString()
    }

    /** Pełny eksport stylu (look 1:1 albo przybliżenie stylu suwakowego). */
    fun export(name: String, style: EditStyle): String {
        val look = lookOf(name, style)
        if (style.look != null) return toXmp(look)
        val extras = LinkedHashMap<String, String>()
        if (style.glow > 0.01f) extras["Clarity2012"] = signed(-min(style.glow, 1f), 40f)
        if (style.preset.warmTint) {
            extras["SplitToningShadowHue"] = "40"; extras["SplitToningShadowSaturation"] = "15"
            extras["SplitToningHighlightHue"] = "45"; extras["SplitToningHighlightSaturation"] = "20"
        }
        return toXmp(look, extras)
    }

    /** Bezpieczna nazwa pliku z nazwy presetu. */
    fun fileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9ĄąĆćĘęŁłŃńÓóŚśŹźŻż _.-]"), "_").trim().ifBlank { "preset" }.take(60) + ".xmp"
}
