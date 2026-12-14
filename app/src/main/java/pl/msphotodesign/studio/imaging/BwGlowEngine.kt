package pl.msphotodesign.studio.imaging

import android.graphics.Bitmap
import pl.msphotodesign.studio.data.EditStyle
import kotlin.math.max
import kotlin.math.min

/**
 * Silnik "WHITE STUDIO B&W GLOW".
 *
 * 1. Konwersja do skali szarości (z przewagą kanału czerwonego – jasne, naturalne tony skóry).
 * 2. Krzywa tonalna: Biele (high-key, wybicie tła do bieli) -> Kontrast -> Cienie (głębia czerni).
 * 3. Glow / Halation: ekstrakcja najjaśniejszych tonów, rozmycie Gaussa (3x box blur) liczone
 *    na zmniejszonej mapie, mieszanie w trybie Screen.
 *
 * Obróbka działa w miejscu na mutowalnym bitmapie ARGB_8888, pasami po 128 wierszy
 * (mały narzut pamięci – także dla zdjęć 30+ Mpx).
 */
object BwGlowEngine {

    private const val MAP_LONG_EDGE = 640
    private const val LUT_SIZE = 1024

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun curveS(v: Float) = v * v * (3f - 2f * v)

    private fun tone(g: Float, st: EditStyle, lift: Float): Float {
        // Biele / rozświetlenie: lekkie wzmocnienie + dociśnięcie TYLKO najjaśniejszego tła do czystej bieli
        // (jasna skóra zachowuje detal).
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

    fun apply(bmp: Bitmap, st: EditStyle) {
        val preset = st.preset
        if (!preset.mono) return
        val w = bmp.width
        val h = bmp.height
        if (w < 4 || h < 4) return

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

        // --- indeksy próbkowania bilinearnego mapy ---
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
        val band = 128
        val buf = IntArray(w * band)
        var y0 = 0
        while (y0 < h) {
            val rows = min(band, h - y0)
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
                    val g = gray(c shr 16 and 255, c shr 8 and 255, c and 255)
                    var t = lut[(g * (LUT_SIZE - 1)).toInt()]
                    if (map != null) {
                        val a = map[row0 + x0[x]] + (map[row0 + x1[x]] - map[row0 + x0[x]]) * fx[x]
                        val b = map[row1 + x0[x]] + (map[row1 + x1[x]] - map[row1 + x0[x]]) * fx[x]
                        val gl = (a + (b - a) * fy) * glowAmt * 0.5f
                        t = 1f - (1f - t) * (1f - gl) // Screen
                    }
                    val rr: Int
                    val gg: Int
                    val bb: Int
                    if (tint) {
                        rr = (t * 255f * 1.00f + 0.5f).toInt()
                        gg = (t * 255f * 0.94f + 0.5f).toInt()
                        bb = (t * 255f * 0.82f + 0.5f).toInt()
                    } else {
                        rr = (t * 255f + 0.5f).toInt()
                        gg = rr
                        bb = rr
                    }
                    buf[base + x] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
            bmp.setPixels(buf, 0, w, 0, y0, w, rows)
            y0 += rows
        }
    }

    private fun gray(r: Int, g: Int, b: Int): Float = (0.35f * r + 0.55f * g + 0.10f * b) / 255f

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
