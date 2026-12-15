package pl.msphotodesign.studio.imaging

import android.graphics.Bitmap
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.LookParams
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Silnik obróbki: "WHITE STUDIO B&W GLOW", presety kolorowe oraz looki zaimportowane z Lightroom.
 *
 * B&W / kolor: Biele (high-key) -> Kontrast (krzywa S) -> Cienie -> Glow / Halation
 * (highlights -> rozmycie -> Screen, liczone na zmniejszonej mapie).
 * Look Lightroom: Ekspozycja -> Kontrast -> Światła/Cienie/Biele/Czernie -> krzywa tonalna (PCHIP)
 * -> balans bieli / odcień -> Nasycenie + Vibrance -> mieszanie wg "Siły presetu".
 *
 * Obróbka działa w miejscu na mutowalnym ARGB_8888, pasami po 128 wierszy
 * (mały narzut pamięci – także dla zdjęć 30+ Mpx).
 */
object BwGlowEngine {

    private const val MAP_LONG_EDGE = 640
    private const val LUT_SIZE = 1024
    private const val BAND = 128

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun curveS(v: Float) = v * v * (3f - 2f * v)

    private fun tone(g: Float, st: EditStyle, lift: Float): Float {
        // Biele: lekkie wzmocnienie + dociśnięcie TYLKO najjaśniejszego tła do czystej bieli (skóra zachowuje detal).
        val w = st.whites
        var v = (g * (1f + 0.25f * w) + w * 0.35f * smooth(0.78f, 0.96f, g)).coerceIn(0f, 1f)
        // Kontrast: miękka krzywa S (dla wartości > 1 podwójna), dla ujemnych – spłaszczenie
        val a = st.contrast
        if (a >= 0f) {
            val m = a * 1.3f
            v += min(m, 1f) * (curveS(v) - v)
            if (m > 1f) v += (m - 1f) * (curveS(v) - v)
        } else {
            v += a * (curveS(v) - v)
        }
        v = v.coerceIn(0f, 1f)
        // Cienie (czerń): ujemne pogłębiają, dodatnie rozjaśniają
        v += st.shadows * 0.45f * (1f - smooth(0f, 0.55f, v))
        v = v.coerceIn(0f, 1f)
        if (lift > 0f) v = v * (1f - lift) + lift
        return v
    }

    private fun gray(r: Int, g: Int, b: Int): Float = (0.35f * r + 0.55f * g + 0.10f * b) / 255f

    fun apply(bmp: Bitmap, st: EditStyle) {
        val look = st.look
        if (look != null) { applyLook(bmp, look, st.strength.coerceIn(0f, 1f)); return }
        val preset = st.preset
        if (!preset.mono && !preset.color) return
        val w = bmp.width
        val h = bmp.height
        if (w < 4 || h < 4) return
        val color = preset.color

        val lut = FloatArray(LUT_SIZE) { tone(it / (LUT_SIZE - 1f), st, preset.blackLift) }

        // --- mapa glow na zmniejszonym obrazie ---
        val glowAmt = st.glow.coerceIn(0f, 1f)
        var map: FloatArray? = null
        var mw = 0
        var mh = 0
        if (glowAmt > 0.001f) {
            val scale = MAP_LONG_EDGE.toFloat() / max(w, h)
            mw = max(8, (w * min(1f, scale)).toInt())
            mh = max(8, (h * min(1f, scale)).toInt())
            val small = Bitmap.createScaledBitmap(bmp, mw, mh, true)
            val px = IntArray(mw * mh)
            small.getPixels(px, 0, mw, 0, 0, mw, mh)
            if (small !== bmp) small.recycle()
            val hm = FloatArray(mw * mh)
            for (i in px.indices) {
                val c = px[i]
                val g = gray(c shr 16 and 255, c shr 8 and 255, c and 255)
                val t = lut[(g * (LUT_SIZE - 1)).toInt()]
                hm[i] = t * smooth(0.82f, 1.0f, t)
            }
            val r = max(2, (max(mw, mh) * 0.022f).toInt())
            var b = hm
            repeat(3) { b = boxBlur(b, mw, mh, r) }
            map = b
        }

        val x0 = IntArray(w)
        val x1 = IntArray(w)
        val fx = FloatArray(w)
        if (map != null) {
            for (x in 0 until w) {
                val sx = ((x + 0.5f) * mw / w - 0.5f).coerceIn(0f, mw - 1f)
                val ix = sx.toInt()
                x0[x] = ix
                x1[x] = min(ix + 1, mw - 1)
                fx[x] = sx - ix
            }
        }

        val tint = preset.warmTint
        val sat = 1f + st.saturation
        val temp = st.temperature
        val buf = IntArray(w * BAND)
        var y0 = 0
        while (y0 < h) {
            val rows = min(BAND, h - y0)
            bmp.getPixels(buf, 0, w, 0, y0, w, rows)
            for (ry in 0 until rows) {
                var row0 = 0
                var row1 = 0
                var fy = 0f
                if (map != null) {
                    val sy = ((y0 + ry + 0.5f) * mh / h - 0.5f).coerceIn(0f, mh - 1f)
                    val iy = sy.toInt()
                    row0 = iy * mw
                    row1 = min(iy + 1, mh - 1) * mw
                    fy = sy - iy
                }
                val base = ry * w
                for (x in 0 until w) {
                    val c = buf[base + x]
                    val r0 = c shr 16 and 255
                    val g0 = c shr 8 and 255
                    val b0 = c and 255
                    val lum = gray(r0, g0, b0)
                    var gl = 0f
                    if (map != null) {
                        val a = map[row0 + x0[x]] + (map[row0 + x1[x]] - map[row0 + x0[x]]) * fx[x]
                        val b = map[row1 + x0[x]] + (map[row1 + x1[x]] - map[row1 + x0[x]]) * fx[x]
                        gl = (a + (b - a) * fy) * glowAmt * 0.5f
                    }
                    var rr: Float
                    var gg: Float
                    var bb: Float
                    if (color) {
                        rr = lut[(r0 * (LUT_SIZE - 1)) / 255]
                        gg = lut[(g0 * (LUT_SIZE - 1)) / 255]
                        bb = lut[(b0 * (LUT_SIZE - 1)) / 255]
                        if (gl > 0f) {
                            rr = 1f - (1f - rr) * (1f - gl)
                            gg = 1f - (1f - gg) * (1f - gl)
                            bb = 1f - (1f - bb) * (1f - gl)
                        }
                        val l = 0.3f * rr + 0.59f * gg + 0.11f * bb
                        rr = l + (rr - l) * sat
                        gg = l + (gg - l) * sat
                        bb = l + (bb - l) * sat
                        rr *= 1f + 0.12f * temp
                        bb *= 1f - 0.12f * temp
                    } else {
                        var t = lut[(lum * (LUT_SIZE - 1)).toInt()]
                        if (gl > 0f) t = 1f - (1f - t) * (1f - gl) // Screen
                        if (tint) { rr = t; gg = t * 0.94f; bb = t * 0.82f } else { rr = t; gg = t; bb = t }
                    }
                    buf[base + x] = pack(rr, gg, bb)
                }
            }
            bmp.setPixels(buf, 0, w, 0, y0, w, rows)
            y0 += rows
        }
    }

    private fun pack(r: Float, g: Float, b: Float): Int {
        val ri = (r.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val gi = (g.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val bi = (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    // ───────────────────────── Look z Lightroom ─────────────────────────

    private fun lookValue(v0: Float, l: LookParams, curve: FloatArray?): Float {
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

    private fun applyLook(bmp: Bitmap, l: LookParams, strength: Float) {
        if (strength <= 0.001f) return
        val w = bmp.width
        val h = bmp.height
        val curve = l.curve?.let { LightroomPreset.curveLut(it, LUT_SIZE) }
        val lut = FloatArray(LUT_SIZE) { lookValue(it / (LUT_SIZE - 1f), l, curve) }
        val sat = 1f + l.saturation
        val buf = IntArray(w * BAND)
        var y0 = 0
        while (y0 < h) {
            val rows = min(BAND, h - y0)
            bmp.getPixels(buf, 0, w, 0, y0, w, rows)
            for (i in 0 until w * rows) {
                val c = buf[i]
                val r0 = c shr 16 and 255
                val g0 = c shr 8 and 255
                val b0 = c and 255
                var rr: Float
                var gg: Float
                var bb: Float
                if (l.gray) {
                    val t = lut[(gray(r0, g0, b0) * (LUT_SIZE - 1)).toInt()]
                    rr = t; gg = t; bb = t
                } else {
                    rr = lut[r0 * (LUT_SIZE - 1) / 255]
                    gg = lut[g0 * (LUT_SIZE - 1) / 255]
                    bb = lut[b0 * (LUT_SIZE - 1) / 255]
                    rr *= 1f + 0.15f * l.temperature
                    bb *= 1f - 0.15f * l.temperature
                    gg *= 1f - 0.10f * l.tint
                    val mx = max(rr, max(gg, bb))
                    val mn = min(rr, min(gg, bb))
                    val chroma = (mx - mn).coerceIn(0f, 1f)
                    val s = sat * (1f + l.vibrance * (1f - chroma))
                    val lum = 0.3f * rr + 0.59f * gg + 0.11f * bb
                    rr = lum + (rr - lum) * s
                    gg = lum + (gg - lum) * s
                    bb = lum + (bb - lum) * s
                }
                if (strength < 0.999f) {
                    rr = r0 / 255f + (rr - r0 / 255f) * strength
                    gg = g0 / 255f + (gg - g0 / 255f) * strength
                    bb = b0 / 255f + (bb - b0 / 255f) * strength
                }
                buf[i] = pack(rr, gg, bb)
            }
            bmp.setPixels(buf, 0, w, 0, y0, w, rows)
            y0 += rows
        }
    }

    private fun boxBlur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        val div = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (i in -r..r) acc += src[row + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = acc / div
                acc += src[row + min(x + r + 1, w - 1)] - src[row + max(x - r, 0)]
            }
        }
        for (x in 0 until w) {
            var acc = 0f
            for (i in -r..r) acc += tmp[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = acc / div
                acc += tmp[min(y + r + 1, h - 1) * w + x] - tmp[max(y - r, 0) * w + x]
            }
        }
        return out
    }
}
