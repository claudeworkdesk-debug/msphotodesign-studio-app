package pl.msphotodesign.studio.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.media.FaceDetector
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Retusz portretów: wygładzanie skóry (edge-preserving) i matematyka prostowania horyzontu.
 *
 * Wygładzanie liczone jest na zmniejszonej mapie (dłuższy bok [MAP_LONG_EDGE] px): filtr dwustronny
 * (bilateral) zachowuje krawędzie, maska skóry powstaje z odcienia/chromy (YCbCr), a jeśli
 * android.media.FaceDetector znajdzie twarze – dodatkowo ogranicza się ją do okolic twarzy.
 * Mapa jest mieszana z oryginałem pasami po [BAND] wierszy, więc działa dla zdjęć 30+ Mpx bez OOM.
 * Czyste funkcje (bez Androida) są testowane na JVM.
 */
object Retouch {

    private const val MAP_LONG_EDGE = 640
    private const val BAND = 128
    private const val RADIUS = 4
    private const val MAX_FACES = 8

    /** Maksymalny udział wygładzonej wersji (reszta to oryginał – zachowuje fakturę skóry). */
    private const val MAX_BLEND = 0.85f

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Skala powiększenia, przy której obrócony o [deg] stopni kadr [w]x[h] nadal w pełni
     * pokrywa prostokąt wyjściowy (brak pustych rogów).
     */
    fun straightenScale(w: Float, h: Float, deg: Float): Float {
        val a = Math.toRadians(abs(deg).toDouble())
        val ratio = max(w / h, h / w)
        return (cos(a) + sin(a) * ratio).toFloat()
    }

    /** Miękka przynależność koloru do skóry (0..1) wg progów Cb/Cr w YCbCr. */
    fun skinWeight(r: Int, g: Int, b: Int): Float {
        val y = 0.299f * r + 0.587f * g + 0.114f * b
        if (y < 40f) return 0f
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
        val wcb = min(smooth(72f, 80f, cb), 1f - smooth(122f, 128f, cb))
        val wcr = min(smooth(130f, 138f, cr), 1f - smooth(170f, 178f, cr))
        return wcb * wcr * smooth(40f, 70f, y)
    }

    /** Filtr dwustronny na ARGB: wygładza płaskie obszary, krawędzie (duża różnica kolorów) zostają. */
    fun bilateral(px: IntArray, w: Int, h: Int, radius: Int, sigmaColor: Float): IntArray {
        val side = 2 * radius + 1
        val sw = FloatArray(side * side)
        val sigmaS = radius / 2f
        for (dy in -radius..radius) for (dx in -radius..radius) {
            sw[(dy + radius) * side + dx + radius] = exp(-(dx * dx + dy * dy) / (2f * sigmaS * sigmaS))
        }
        // waga koloru wg średniej bezwzględnej różnicy kanałów (0..255)
        val cw = FloatArray(256) { exp(-(it * it) / (2f * sigmaColor * sigmaColor)) }
        val out = IntArray(px.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = px[y * w + x]
                val r0 = c shr 16 and 255
                val g0 = c shr 8 and 255
                val b0 = c and 255
                var sr = 0f; var sg = 0f; var sb = 0f; var sum = 0f
                for (dy in -radius..radius) {
                    val yy = (y + dy).coerceIn(0, h - 1) * w
                    for (dx in -radius..radius) {
                        val q = px[yy + (x + dx).coerceIn(0, w - 1)]
                        val rq = q shr 16 and 255
                        val gq = q shr 8 and 255
                        val bq = q and 255
                        val d = (abs(rq - r0) + abs(gq - g0) + abs(bq - b0)) / 3
                        val wt = sw[(dy + radius) * side + dx + radius] * cw[d]
                        sr += rq * wt; sg += gq * wt; sb += bq * wt; sum += wt
                    }
                }
                out[y * w + x] = (0xFF shl 24) or ((sr / sum + 0.5f).toInt() shl 16) or
                    ((sg / sum + 0.5f).toInt() shl 8) or (sb / sum + 0.5f).toInt()
            }
        }
        return out
    }

    /**
     * Maska obszarów twarzy (0..1) z elips [faces] = (cx, cy, rx, ry) w pikselach mapy;
     * miękkie krawędzie. Dla pustej listy zwraca null (brak ograniczenia).
     */
    fun faceMask(w: Int, h: Int, faces: List<FloatArray>): FloatArray? {
        if (faces.isEmpty()) return null
        val m = FloatArray(w * h)
        for (f in faces) {
            for (y in 0 until h) for (x in 0 until w) {
                val dx = (x - f[0]) / f[2]
                val dy = (y - f[1]) / f[3]
                val v = 1f - smooth(0.8f, 1.25f, sqrt(dx * dx + dy * dy))
                if (v > m[y * w + x]) m[y * w + x] = v
            }
        }
        return m
    }

    /** Maska skóry mapy (0..1): kolor skóry x (opcjonalnie) obszar twarzy, lekko rozmyta. */
    fun skinMask(px: IntArray, w: Int, h: Int, faces: FloatArray?): FloatArray {
        val m = FloatArray(px.size) {
            val c = px[it]
            skinWeight(c shr 16 and 255, c shr 8 and 255, c and 255) * (faces?.get(it) ?: 1f)
        }
        return BwGlowEngine.boxBlur(m, w, h, 2)
    }

    private fun detectFaces(small: Bitmap): List<FloatArray> = try {
        val w = small.width and 1.inv() // FaceDetector wymaga parzystej szerokości
        val h = small.height
        val b565 = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(b565).drawBitmap(small, 0f, 0f, null)
        val found = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
        val n = FaceDetector(w, h, MAX_FACES).findFaces(b565, found)
        b565.recycle()
        val mid = PointF()
        (0 until n).mapNotNull { found[it] }.filter { it.confidence() >= 0.4f }.map { f ->
            f.getMidPoint(mid)
            val d = f.eyesDistance()
            // elipsa obejmuje czoło, policzki, podbródek i górę szyi
            floatArrayOf(mid.x, mid.y + 0.35f * d, 2.0f * d, 2.8f * d)
        }
    } catch (_: Throwable) {
        emptyList()
    }

    /**
     * Wygładza skórę w miejscu. [amount] 0..1. Wymaga mutowalnego ARGB_8888.
     * Bez wykrytych twarzy działa na wszystkich obszarach o barwie skóry.
     */
    fun smoothSkin(bmp: Bitmap, amount: Float) {
        val amt = amount.coerceIn(0f, 1f)
        val w = bmp.width
        val h = bmp.height
        if (amt < 0.005f || w < 16 || h < 16) return

        val scale = min(1f, MAP_LONG_EDGE.toFloat() / max(w, h))
        val mw = max(8, (w * scale).toInt())
        val mh = max(8, (h * scale).toInt())
        val small = Bitmap.createScaledBitmap(bmp, mw, mh, true)
        val px = IntArray(mw * mh)
        small.getPixels(px, 0, mw, 0, 0, mw, mh)
        val faces = detectFaces(small)
        if (small !== bmp) small.recycle()

        val mask = skinMask(px, mw, mh, faceMask(mw, mh, faces))
        val soft = bilateral(px, mw, mh, RADIUS, 22f)

        val x0 = IntArray(w)
        val x1 = IntArray(w)
        val fx = FloatArray(w)
        for (x in 0 until w) {
            val sx = ((x + 0.5f) * mw / w - 0.5f).coerceIn(0f, mw - 1f)
            val ix = sx.toInt()
            x0[x] = ix; x1[x] = min(ix + 1, mw - 1); fx[x] = sx - ix
        }
        val k = amt * MAX_BLEND
        val buf = IntArray(w * BAND)
        var y0 = 0
        while (y0 < h) {
            val rows = min(BAND, h - y0)
            bmp.getPixels(buf, 0, w, 0, y0, w, rows)
            for (ry in 0 until rows) {
                val sy = ((y0 + ry + 0.5f) * mh / h - 0.5f).coerceIn(0f, mh - 1f)
                val iy = sy.toInt()
                val fy = sy - iy
                val row0 = iy * mw
                val row1 = min(iy + 1, mh - 1) * mw
                val base = ry * w
                for (x in 0 until w) {
                    val a = x0[x]; val b = x1[x]; val t = fx[x]
                    val m0 = mask[row0 + a] + (mask[row0 + b] - mask[row0 + a]) * t
                    val m1 = mask[row1 + a] + (mask[row1 + b] - mask[row1 + a]) * t
                    val wgt = (m0 + (m1 - m0) * fy) * k
                    if (wgt < 0.01f) continue
                    val c = buf[base + x]
                    val s00 = soft[row0 + a]; val s01 = soft[row0 + b]
                    val s10 = soft[row1 + a]; val s11 = soft[row1 + b]
                    buf[base + x] = (0xFF shl 24) or
                        (blend(c shr 16 and 255, s00 shr 16 and 255, s01 shr 16 and 255, s10 shr 16 and 255, s11 shr 16 and 255, t, fy, wgt) shl 16) or
                        (blend(c shr 8 and 255, s00 shr 8 and 255, s01 shr 8 and 255, s10 shr 8 and 255, s11 shr 8 and 255, t, fy, wgt) shl 8) or
                        blend(c and 255, s00 and 255, s01 and 255, s10 and 255, s11 and 255, t, fy, wgt)
                }
            }
            bmp.setPixels(buf, 0, w, 0, y0, w, rows)
            y0 += rows
        }
    }

    /** Interpolacja dwuliniowa wygładzonej mapy, a następnie mieszanie z oryginałem wagą [wgt]. */
    private fun blend(orig: Int, s00: Int, s01: Int, s10: Int, s11: Int, fx: Float, fy: Float, wgt: Float): Int {
        val a = s00 + (s01 - s00) * fx
        val b = s10 + (s11 - s10) * fx
        val soft = a + (b - a) * fy
        return (orig + (soft - orig) * wgt + 0.5f).toInt().coerceIn(0, 255)
    }
}
