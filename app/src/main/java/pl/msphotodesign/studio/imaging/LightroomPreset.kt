package pl.msphotodesign.studio.imaging

import pl.msphotodesign.studio.data.LookParams

/**
 * Parser presetów Lightroom / Camera Raw: `.xmp` (atrybuty lub elementy `crs:`) oraz `.lrtemplate` (Lua).
 *
 * Obsługiwane: Ekspozycja, Kontrast, Światła, Cienie, Biele, Czernie, Nasycenie, Vibrance,
 * Temperatura / Odcień (względne), konwersja do czerni i bieli oraz krzywa tonalna (ToneCurvePV2012).
 * Dodatkowo: HSL (8 pasm) oraz Split Toning (cienie / światła).
 * Nieobsługiwane (pomijane): Clarity/Texture/Dehaze, Color Grading 3-way, winieta, ziarno, maski i profile.
 */
object LightroomPreset {

    private val attr = Regex("""crs:(\w+)\s*=\s*"([^"]*)"""")
    private val elem = Regex("""<crs:(\w+)>([^<]*)</crs:\1>""") // bez zagnieżdżonych kwantyfikatorów (liniowy czas)
    private val lua = Regex("""(?m)^\s*(\w+)\s*=\s*(-?[\d.]+|true|false|"[^"]*")\s*,?\s*$""")

    fun parse(text: String, id: String, fallbackName: String): LookParams? {
        val v = HashMap<String, String>()
        attr.findAll(text).forEach { v[it.groupValues[1]] = it.groupValues[2] }
        elem.findAll(text).forEach { m -> m.groupValues[2].trim().takeIf { it.isNotEmpty() }?.let { v.putIfAbsent(m.groupValues[1], it) } }
        lua.findAll(text).forEach { v.putIfAbsent(it.groupValues[1], it.groupValues[2].trim('"')) }

        fun f(vararg keys: String): Float? =
            keys.firstNotNullOfOrNull { k -> v[k]?.trim()?.removePrefix("+")?.toFloatOrNull() }

        val exposure = f("Exposure2012", "Exposure")
        val contrast = f("Contrast2012", "Contrast")
        val highlights = f("Highlights2012")
        val shadows = f("Shadows2012")
        val whites = f("Whites2012")
        val blacks = f("Blacks2012")
        val saturation = f("Saturation")
        val vibrance = f("Vibrance")
        val tint = f("IncrementalTint", "Tint")
        val temp = f("IncrementalTemperature") ?: f("Temperature")?.let { t ->
            if (t in 2000f..50000f) (t - 5500f) / 100f / 30f else t
        }
        val gray = v["ConvertToGrayscale"]?.equals("true", true) == true
        val curve = parseCurve(text)
        val bands = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
        val hslVals = listOf("HueAdjustment", "SaturationAdjustment", "LuminanceAdjustment").flatMap { k ->
            bands.map { b -> ((f(k + b) ?: 0f) / 100f).coerceIn(-1f, 1f) }
        }
        val hsl = if (hslVals.any { it != 0f }) hslVals else null
        fun tintRgb(hue: Float?, sat: Float?): List<Float> {
            if (hue == null || sat == null || sat <= 0f) return listOf(0f, 0f, 0f)
            val c = android_hsv(hue)
            val k = 0.12f * (sat / 100f)
            return c.map { (it - 0.5f) * k }
        }
        val sh = tintRgb(f("SplitToningShadowHue"), f("SplitToningShadowSaturation"))
        val hi = tintRgb(f("SplitToningHighlightHue"), f("SplitToningHighlightSaturation"))
        val grade = if ((sh + hi).any { it != 0f }) sh + listOf(0f, 0f, 0f) + hi else null

        val recognized = listOf(exposure, contrast, highlights, shadows, whites, blacks, saturation, vibrance, tint, temp)
            .count { it != null } + (if (gray) 1 else 0) + (if (curve != null) 1 else 0) +
            (if (hsl != null) 1 else 0) + (if (grade != null) 1 else 0)
        if (recognized == 0) return null

        val name = Regex("""<crs:Name>.*?<rdf:li[^>]*>([^<]+)</rdf:li>""", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
            ?: Regex("""(?:title|internalName)\s*=\s*"([^"]+)"""").find(text)?.groupValues?.get(1)
            ?: fallbackName
        return LookParams(
            id = id, name = name.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&").trim().ifBlank { fallbackName },
            exposure = (exposure ?: 0f).coerceIn(-5f, 5f),
            contrast = ((contrast ?: 0f) / 100f).coerceIn(-1f, 1f),
            highlights = ((highlights ?: 0f) / 100f).coerceIn(-1f, 1f),
            shadows = ((shadows ?: 0f) / 100f).coerceIn(-1f, 1f),
            whites = ((whites ?: 0f) / 100f).coerceIn(-1f, 1f),
            blacks = ((blacks ?: 0f) / 100f).coerceIn(-1f, 1f),
            saturation = ((saturation ?: 0f) / 100f).coerceIn(-1f, 1f),
            vibrance = ((vibrance ?: 0f) / 100f).coerceIn(-1f, 1f),
            temperature = ((temp ?: 0f) / 100f).coerceIn(-1f, 1f),
            tint = ((tint ?: 0f) / 100f).coerceIn(-1f, 1f),
            gray = gray, curve = curve, grade = grade, hsl = hsl
        )
    }

    /** RGB (0..1) dla odcienia 0..360 przy pełnym nasyceniu i jasności. */
    private fun android_hsv(h: Float): List<Float> {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val i = hh.toInt() % 6
        val f = hh - hh.toInt()
        val q = 1f - f
        return when (i) {
            0 -> listOf(1f, f, 0f); 1 -> listOf(q, 1f, 0f); 2 -> listOf(0f, 1f, f)
            3 -> listOf(0f, q, 1f); 4 -> listOf(f, 0f, 1f); else -> listOf(1f, 0f, q)
        }
    }

    private fun parseCurve(text: String): List<Float>? {
        val xmp = Regex("""<crs:ToneCurvePV2012>(.*?)</crs:ToneCurvePV2012>""", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
        val luaBody = Regex("""ToneCurvePV2012\s*=\s*\{([^}]*)\}""").find(text)?.groupValues?.get(1)
        val body = xmp ?: luaBody ?: return null
        val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(body).map { it.value.toFloat() }.toList()
        if (nums.size < 4 || nums.size % 2 != 0) return null
        val isIdentity = nums.chunked(2).all { kotlin.math.abs(it[0] - it[1]) < 0.5f }
        return if (isIdentity) null else nums
    }

    /** Monotoniczna krzywa sześcienna (PCHIP) przez punkty, próbkowana do tablicy [size]. */
    fun curveLut(points: List<Float>, size: Int): FloatArray {
        val pts = points.chunked(2).map { (it[0] / 255f).coerceIn(0f, 1f) to (it[1] / 255f).coerceIn(0f, 1f) }
            .sortedBy { it.first }.fold(ArrayList<Pair<Float, Float>>()) { acc, p ->
                if (acc.isEmpty() || p.first > acc.last().first + 1e-4f) acc.add(p); acc
            }
        val lut = FloatArray(size) { it / (size - 1f) }
        val n = pts.size
        if (n < 2) return lut
        val x = FloatArray(n) { pts[it].first }
        val y = FloatArray(n) { pts[it].second }
        val h = FloatArray(n - 1) { x[it + 1] - x[it] }
        val d = FloatArray(n - 1) { (y[it + 1] - y[it]) / h[it] }
        val m = FloatArray(n)
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (d[i - 1] * d[i] <= 0f) 0f
            else 3f * (h[i - 1] + h[i]) / ((2f * h[i] + h[i - 1]) / d[i - 1] + (h[i] + 2f * h[i - 1]) / d[i])
        }
        var seg = 0
        for (k in 0 until size) {
            val t = k / (size - 1f)
            if (t <= x[0]) { lut[k] = y[0] + (t - x[0]) * m[0]; lut[k] = lut[k].coerceIn(0f, 1f); continue }
            if (t >= x[n - 1]) { lut[k] = (y[n - 1] + (t - x[n - 1]) * m[n - 1]).coerceIn(0f, 1f); continue }
            while (seg < n - 2 && t > x[seg + 1]) seg++
            val u = (t - x[seg]) / h[seg]
            val u2 = u * u; val u3 = u2 * u
            lut[k] = ((2 * u3 - 3 * u2 + 1) * y[seg] + (u3 - 2 * u2 + u) * h[seg] * m[seg] +
                (-2 * u3 + 3 * u2) * y[seg + 1] + (u3 - u2) * h[seg] * m[seg + 1]).coerceIn(0f, 1f)
        }
        return lut
    }
}
