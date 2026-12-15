package pl.msphotodesign.studio.imaging

import pl.msphotodesign.studio.data.LookParams
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Czysta matematyka looków (bez zależności od Androida – testowalna na JVM). */
object LookMath {
    const val LUT_SIZE = 1024
    private val BAND_CENTERS = floatArrayOf(0f, 30f, 60f, 120f, 180f, 240f, 270f, 300f)

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun curveS(v: Float) = v * v * (3f - 2f * v)

    private fun value(v0: Float, l: LookParams, curve: FloatArray?): Float {
        var v = v0
        if (l.exposure != 0f) {
            val lin = v.pow(2.2f) * 2f.pow(l.exposure)
            v = lin.coerceIn(0f, 1f).pow(1f / 2.2f)
        }
        if (l.contrast != 0f) v += l.contrast * (curveS(v) - v)
        v += l.highlights * 0.25f * smooth(0.5f, 1f, v)
        v += l.shadows * 0.25f * (1f - smooth(0f, 0.5f, v))
        v += l.whites * 0.18f * smooth(0.7f, 1f, v)
        v += l.blacks * 0.18f * (1f - smooth(0f, 0.3f, v))
        v = v.coerceIn(0f, 1f)
        if (curve != null) v = curve[(v * (LUT_SIZE - 1)).toInt()]
        return v
    }

    fun buildLut(l: LookParams): FloatArray {
        val curve = l.curve?.let { LightroomPreset.curveLut(it, LUT_SIZE) }
        return FloatArray(LUT_SIZE) { value(it / (LUT_SIZE - 1f), l, curve) }
    }

    /** Przetwarza jeden piksel (0..1) i zapisuje wynik w [o] (r,g,b). Kolejność: LUT, strefy, balans bieli, HSL, nasycenie. */
    fun pixel(l: LookParams, lut: FloatArray, r0: Float, g0: Float, b0: Float, o: FloatArray) {
        var r: Float
        var g: Float
        var b: Float
        if (l.gray) {
            val t = lut[(((0.35f * r0 + 0.55f * g0 + 0.10f * b0)).coerceIn(0f, 1f) * (LUT_SIZE - 1)).toInt()]
            o[0] = t; o[1] = t; o[2] = t
            return
        }
        r = lut[(r0.coerceIn(0f, 1f) * (LUT_SIZE - 1)).toInt()]
        g = lut[(g0.coerceIn(0f, 1f) * (LUT_SIZE - 1)).toInt()]
        b = lut[(b0.coerceIn(0f, 1f) * (LUT_SIZE - 1)).toInt()]
        val gr = l.grade
        if (gr != null) {
            val lum = 0.3f * r + 0.59f * g + 0.11f * b
            val ws = 1f - smooth(0f, 0.5f, lum)
            val wh = smooth(0.5f, 1f, lum)
            val wm = (1f - ws - wh).coerceIn(0f, 1f)
            r += ws * gr[0] + wm * gr[3] + wh * gr[6]
            g += ws * gr[1] + wm * gr[4] + wh * gr[7]
            b += ws * gr[2] + wm * gr[5] + wh * gr[8]
        }
        r *= 1f + 0.15f * l.temperature
        b *= 1f - 0.15f * l.temperature
        g *= 1f - 0.10f * l.tint
        r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
        o[0] = r; o[1] = g; o[2] = b
        l.hsl?.let { hslAdjust(it, o) }
        r = o[0]; g = o[1]; b = o[2]
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val s = (1f + l.saturation) * (1f + l.vibrance * (1f - (mx - mn).coerceIn(0f, 1f)))
        val lum = 0.3f * r + 0.59f * g + 0.11f * b
        o[0] = (lum + (r - lum) * s).coerceIn(0f, 1f)
        o[1] = (lum + (g - lum) * s).coerceIn(0f, 1f)
        o[2] = (lum + (b - lum) * s).coerceIn(0f, 1f)
    }

    /** Korekta HSL w 8 pasmach; szarości pozostają bez zmian (waga rośnie z nasyceniem). */
    fun hslAdjust(hsl: List<Float>, o: FloatArray) {
        val r = o[0]; val g = o[1]; val b = o[2]
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        if (d < 1e-6f) return
        var h = when {
            mx == r -> ((g - b) / d).let { if (it < 0f) it + 6f else it }
            mx == g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        if (h >= 360f) h -= 360f
        val s = d / mx
        var dh = 0f; var ds = 0f; var dl = 0f
        for (i in 0 until 8) {
            val dist = abs(((h - BAND_CENTERS[i] + 540f) % 360f) - 180f)
            val w = max(0f, 1f - dist / 60f)
            if (w > 0f) { dh += w * hsl[i]; ds += w * hsl[8 + i]; dl += w * hsl[16 + i] }
        }
        val wsat = min(1f, s * 2f)
        val h2 = (h + dh * wsat * 30f + 360f) % 360f
        val s2 = (s * (1f + ds * wsat)).coerceIn(0f, 1f)
        val v2 = (mx * (1f + dl * wsat * 0.5f)).coerceIn(0f, 1f)
        val hh = h2 / 60f
        val i = floor(hh).toInt() % 6
        val f = hh - floor(hh)
        val p = v2 * (1f - s2)
        val q = v2 * (1f - s2 * f)
        val t = v2 * (1f - s2 * (1f - f))
        when (i) {
            0 -> { o[0] = v2; o[1] = t; o[2] = p }
            1 -> { o[0] = q; o[1] = v2; o[2] = p }
            2 -> { o[0] = p; o[1] = v2; o[2] = t }
            3 -> { o[0] = p; o[1] = q; o[2] = v2 }
            4 -> { o[0] = t; o[1] = p; o[2] = v2 }
            else -> { o[0] = v2; o[1] = p; o[2] = q }
        }
    }
}
