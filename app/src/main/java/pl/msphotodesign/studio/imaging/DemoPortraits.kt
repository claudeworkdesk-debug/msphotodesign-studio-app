package pl.msphotodesign.studio.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.random.Random

/**
 * Generator przykładowych "portretów studyjnych" dla trybu Demo (bez aparatu).
 * Rysuje ilustrowane sceny: para młoda, panna młoda, pan młody – na jasnym tle studyjnym.
 */
object DemoPortraits {

    private val skins = intArrayOf(0xFFF1C9A5.toInt(), 0xFFE0AC84.toInt(), 0xFFC68863.toInt(), 0xFFF6D5BB.toInt())
    private val hairs = intArrayOf(0xFF2B1B12.toInt(), 0xFF5A3825.toInt(), 0xFF1A1A1A.toInt(), 0xFF8C5A2B.toInt())
    private val tints = intArrayOf(0xFFDCE6F0.toInt(), 0xFFF0E6DC.toInt(), 0xFFE4EFE3.toInt(), 0xFFEFE0EA.toInt())

    fun create(seed: Int, file: File) {
        val bmp = render(seed)
        ImageIO.saveJpeg(bmp, file, 90)
        bmp.recycle()
        try {
            ExifInterface(file.absolutePath).apply {
                setAttribute(ExifInterface.TAG_MODEL, "Canon EOS R6 Mark III")
                setAttribute(ExifInterface.TAG_MAKE, "Canon")
                setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, listOf("100", "200", "400", "640")[seed.mod(4)])
                setAttribute(ExifInterface.TAG_F_NUMBER, listOf("28/10", "20/10", "40/10")[seed.mod(3)])
                setAttribute(ExifInterface.TAG_FOCAL_LENGTH, listOf("85/1", "70/1", "50/1")[seed.mod(3)])
                setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.005")
                saveAttributes()
            }
        } catch (_: Throwable) {
        }
    }

    fun render(seed: Int, w: Int = 1200, h: Int = 1800): Bitmap {
        val rnd = Random(seed * 7919L + 13)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val fw = w.toFloat()
        val fh = h.toFloat()

        // tło studyjne: jasny gradient + rozproszone światło
        val tint = tints[seed.mod(tints.size)]
        p.shader = LinearGradient(0f, 0f, 0f, fh, Color.WHITE, tint, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, fw, fh, p)
        p.shader = RadialGradient(fw * 0.5f, fh * 0.32f, fw * 0.9f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, fw, fh, p)
        p.shader = null
        repeat(14) { // bokeh
            p.color = Color.argb(30 + rnd.nextInt(40), 255, 255, 255)
            c.drawCircle(rnd.nextFloat() * fw, rnd.nextFloat() * fh * 0.6f, 30f + rnd.nextFloat() * 90f, p)
        }
        // podłoga / cień
        p.shader = RadialGradient(fw / 2, fh * 0.93f, fw * 0.55f, 0x44000000, 0x00000000, Shader.TileMode.CLAMP)
        c.save(); c.scale(1f, 0.18f, fw / 2, fh * 0.93f); c.drawCircle(fw / 2, fh * 0.93f, fw * 0.55f, p); c.restore()
        p.shader = null

        val skin = skins[seed.mod(skins.size)]
        val hair = hairs[(seed / 2).mod(hairs.size)]
        when (seed.mod(3)) {
            0 -> { groom(c, p, fw * 0.36f, fh, skin, hair, 1.0f); bride(c, p, fw * 0.66f, fh, skins[(seed + 1).mod(4)], hairs[(seed + 3).mod(4)], 1.0f) }
            1 -> bride(c, p, fw * 0.5f, fh, skin, hair, 1.25f)
            else -> groom(c, p, fw * 0.5f, fh, skin, hair, 1.25f)
        }
        return bmp
    }

    private fun head(c: Canvas, p: Paint, cx: Float, cy: Float, r: Float, skin: Int, hair: Int, long: Boolean) {
        p.color = skin
        c.drawRoundRect(RectF(cx - r * 0.28f, cy + r * 0.6f, cx + r * 0.28f, cy + r * 1.5f), 20f, 20f, p) // szyja
        c.drawOval(RectF(cx - r * 0.82f, cy - r, cx + r * 0.82f, cy + r), p)
        p.color = Color.argb(70, 255, 255, 255)
        c.drawOval(RectF(cx - r * 0.5f, cy - r * 0.8f, cx + r * 0.1f, cy - r * 0.1f), p)
        p.color = hair
        val hp = Path().apply {
            moveTo(cx - r * 0.86f, cy - r * 0.1f)
            quadTo(cx - r * 0.95f, cy - r * 1.25f, cx, cy - r * 1.18f)
            quadTo(cx + r * 0.95f, cy - r * 1.25f, cx + r * 0.86f, cy - r * 0.1f)
            quadTo(cx + r * 0.7f, cy - r * 0.62f, cx, cy - r * 0.66f)
            quadTo(cx - r * 0.7f, cy - r * 0.62f, cx - r * 0.86f, cy - r * 0.1f)
        }
        c.drawPath(hp, p)
        if (long) {
            c.drawRoundRect(RectF(cx - r * 0.98f, cy - r * 0.3f, cx - r * 0.62f, cy + r * 1.6f), 60f, 60f, p)
            c.drawRoundRect(RectF(cx + r * 0.62f, cy - r * 0.3f, cx + r * 0.98f, cy + r * 1.6f), 60f, 60f, p)
        }
        p.color = Color.argb(200, 70, 40, 35) // usta
        c.drawArc(RectF(cx - r * 0.28f, cy + r * 0.28f, cx + r * 0.28f, cy + r * 0.52f), 10f, 160f, false, p.apply { style = Paint.Style.STROKE; strokeWidth = r * 0.05f })
        p.style = Paint.Style.FILL
        p.color = Color.argb(220, 40, 30, 30) // oczy
        c.drawOval(RectF(cx - r * 0.42f, cy - r * 0.12f, cx - r * 0.24f, cy - r * 0.02f), p)
        c.drawOval(RectF(cx + r * 0.24f, cy - r * 0.12f, cx + r * 0.42f, cy - r * 0.02f), p)
    }

    private fun groom(c: Canvas, p: Paint, cx: Float, h: Float, skin: Int, hair: Int, s: Float) {
        val bw = 330f * s
        val top = h * (0.42f - 0.02f * (s - 1f) * 4)
        p.color = 0xFF0C0C0E.toInt()
        val body = Path().apply {
            moveTo(cx - bw * 0.62f, top + 60f * s)
            quadTo(cx - bw * 0.55f, top - 20f, cx, top - 10f)
            quadTo(cx + bw * 0.55f, top - 20f, cx + bw * 0.62f, top + 60f * s)
            lineTo(cx + bw * 0.72f, h * 0.95f)
            lineTo(cx - bw * 0.72f, h * 0.95f)
            close()
        }
        c.drawPath(body, p)
        p.color = Color.WHITE // koszula
        c.drawPath(Path().apply { moveTo(cx - bw * 0.2f, top - 8f); lineTo(cx + bw * 0.2f, top - 8f); lineTo(cx, top + 330f * s); close() }, p)
        p.color = 0xFF1B1B20.toInt() // muszka
        c.drawPath(Path().apply { moveTo(cx, top + 22f); lineTo(cx - 44f * s, top + 4f); lineTo(cx - 44f * s, top + 44f * s); close() }, p)
        c.drawPath(Path().apply { moveTo(cx, top + 22f); lineTo(cx + 44f * s, top + 4f); lineTo(cx + 44f * s, top + 44f * s); close() }, p)
        p.color = 0xFF2A2A30.toInt()
        c.drawPath(Path().apply { moveTo(cx - bw * 0.2f, top - 8f); lineTo(cx - bw * 0.02f, top + 330f * s); lineTo(cx - bw * 0.3f, top + 260f * s); close() }, p)
        c.drawPath(Path().apply { moveTo(cx + bw * 0.2f, top - 8f); lineTo(cx + bw * 0.02f, top + 330f * s); lineTo(cx + bw * 0.3f, top + 260f * s); close() }, p)
        head(c, p, cx, top - 150f * s, 108f * s, skin, hair, false)
    }

    private fun bride(c: Canvas, p: Paint, cx: Float, h: Float, skin: Int, hair: Int, s: Float) {
        val top = h * (0.44f - 0.02f * (s - 1f) * 4)
        val bw = 300f * s
        // welon
        p.color = Color.argb(110, 255, 255, 255)
        c.drawRoundRect(RectF(cx - bw * 0.62f, top - 330f * s, cx + bw * 0.62f, top + 520f * s), 120f, 120f, p)
        // suknia
        p.color = 0xFFFAF8F4.toInt()
        val dress = Path().apply {
            moveTo(cx - bw * 0.42f, top + 20f)
            quadTo(cx, top - 30f, cx + bw * 0.42f, top + 20f)
            lineTo(cx + bw * 0.24f, top + 330f * s)
            quadTo(cx + bw * 1.1f, h * 0.9f, cx + bw * 1.15f, h * 0.95f)
            lineTo(cx - bw * 1.15f, h * 0.95f)
            quadTo(cx - bw * 1.1f, h * 0.9f, cx - bw * 0.24f, top + 330f * s)
            close()
        }
        c.drawPath(dress, p)
        p.color = 0xFFDAD3C8.toInt()
        for (i in -3..3) c.drawLine(cx + i * bw * 0.28f, top + 360f * s, cx + i * bw * 0.4f, h * 0.94f, p.apply { strokeWidth = 5f; style = Paint.Style.STROKE })
        p.style = Paint.Style.FILL
        // dekolt / ramiona
        p.color = skin
        c.drawPath(Path().apply { moveTo(cx - bw * 0.42f, top + 20f); quadTo(cx, top - 30f, cx + bw * 0.42f, top + 20f); quadTo(cx, top + 150f * s, cx - bw * 0.42f, top + 20f) }, p)
        head(c, p, cx, top - 140f * s, 100f * s, skin, hair, true)
        // bukiet
        val bx = cx
        val by = top + 300f * s
        val cols = intArrayOf(0xFFE8A0B0.toInt(), 0xFFC83A5A.toInt(), 0xFFF6D7DC.toInt(), 0xFF5E8F5A.toInt())
        for (i in 0 until 14) {
            p.color = cols[i % cols.size]
            c.drawCircle(bx + (i % 5 - 2) * 34f * s, by + (i / 5) * 30f * s - 20f, 30f * s, p)
        }
    }
}
