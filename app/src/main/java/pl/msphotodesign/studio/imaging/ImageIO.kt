package pl.msphotodesign.studio.imaging

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.ExifInfo
import pl.msphotodesign.studio.data.Geometry
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageIO {

    const val SIGNATURE = "msphotodesign.pl"

    /** Wymiary wydruku 10x15 cm @ 300 DPI. */
    const val PRINT_LONG = 1800
    const val PRINT_SHORT = 1200

    val RAW_EXT = setOf("cr3", "cr2", "crw", "dng", "arw", "nef", "raf", "orf", "rw2")
    val IMAGE_EXT = setOf("jpg", "jpeg", "png", "heic", "heif", "webp") + RAW_EXT

    fun isRaw(name: String) = name.substringAfterLast('.', "").lowercase() in RAW_EXT

    fun readExif(path: String): ExifInfo = try {
        val e = ExifInterface(path)
        val iso = e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
            ?: e.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
        val focal = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
        val fn = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
        val exp = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
        ExifInfo(
            iso = iso,
            focal = if (focal > 0) "${focal.roundToInt()} mm" else null,
            aperture = if (fn > 0) "f/" + trimNum(fn) else null,
            shutter = if (exp > 0) (if (exp >= 1) "${trimNum(exp)} s" else "1/${(1 / exp).roundToInt()} s") else null,
            model = e.getAttribute(ExifInterface.TAG_MODEL)
        )
    } catch (_: Throwable) {
        ExifInfo()
    }

    private fun trimNum(d: Double): String =
        if (d == d.toLong().toDouble()) d.toLong().toString() else "%.1f".format(java.util.Locale.US, d)

    /**
     * Dekoduje obraz tak, aby dłuższy bok był >= [minLongEdge] (o ile to możliwe).
     * ImageDecoder stosuje orientację EXIF automatycznie. Dla RAW bez wsparcia systemu
     * używana jest osadzona miniatura EXIF.
     */
    fun decode(path: String, minLongEdge: Int): Bitmap? {
        try {
            val src = ImageDecoder.createSource(File(path))
            return ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                val long = max(info.size.width, info.size.height)
                var s = 1
                while (long / (s * 2) >= minLongEdge) s *= 2
                if (s > 1) dec.setTargetSampleSize(s)
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: OutOfMemoryError) {
            throw OutOfMemoryError("decode")
        } catch (_: Throwable) {
            // spadamy do miniatury EXIF (RAW)
        }
        return try {
            val thumb = ExifInterface(path).thumbnailBitmap ?: return null
            thumb.copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Throwable) {
            null
        }
    }

    private fun rotate(src: Bitmap, quarterTurns: Int): Bitmap {
        val q = ((quarterTurns % 4) + 4) % 4
        if (q == 0) return src
        val m = Matrix().apply { postRotate(90f * q) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    /**
     * Składa gotowy kadr 10x15 cm (2:3 / 3:2): obrót, kadr z przesunięciem, obróbka B&W Glow,
     * opcjonalna biała ramka studyjna i podpis msphotodesign.pl.
     *
     * @param outLong dłuższy bok wynikowego obrazu w px (1800 = 300 DPI dla 10x15 cm).
     */
    fun render(
        src: Bitmap,
        geo: Geometry,
        style: EditStyle,
        frame: Boolean,
        signature: Boolean,
        outLong: Int,
        processed: Boolean = true
    ): Bitmap {
        val rotated = rotate(src, geo.quarterTurns)
        val landscape = rotated.width >= rotated.height
        val cw = if (landscape) outLong else (outLong * 2f / 3f).roundToInt()
        val ch = if (landscape) (outLong * 2f / 3f).roundToInt() else outLong

        val rect: RectF = if (frame) {
            val m = 0.045f * min(cw, ch)
            val band = 0.085f * ch
            RectF(m, m, cw - m, ch - m - band)
        } else RectF(0f, 0f, cw.toFloat(), ch.toFloat())
        val rw = rect.width().roundToInt()
        val rh = rect.height().roundToInt()

        // kadr "cover" z przesunięciem
        val rectAspect = rw.toFloat() / rh
        val srcAspect = rotated.width.toFloat() / rotated.height
        val crop: Rect = if (srcAspect > rectAspect) {
            val cwSrc = (rotated.height * rectAspect).roundToInt()
            val extra = rotated.width - cwSrc
            val x = (extra * (0.5f + 0.5f * geo.panX)).roundToInt().coerceIn(0, max(0, extra))
            Rect(x, 0, x + cwSrc, rotated.height)
        } else {
            val chSrc = (rotated.width / rectAspect).roundToInt()
            val extra = rotated.height - chSrc
            val y = (extra * (0.5f + 0.5f * geo.panY)).roundToInt().coerceIn(0, max(0, extra))
            Rect(0, y, rotated.width, y + chSrc)
        }

        val photo = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(photo)
        if (abs(geo.straighten) > 0.01f) {
            // prostowanie: obrót wokół środka + powiększenie tak, by w rogach nie było pustych pól
            val k = Retouch.straightenScale(rw.toFloat(), rh.toFloat(), geo.straighten)
            canvas.rotate(geo.straighten, rw / 2f, rh / 2f)
            canvas.scale(k, k, rw / 2f, rh / 2f)
        }
        canvas.drawBitmap(
            rotated, crop, Rect(0, 0, rw, rh),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        if (rotated !== src) rotated.recycle()
        if (processed) {
            // wygładzanie skóry przed stylem, bo maska skóry korzysta z oryginalnych barw
            Retouch.smoothSkin(photo, geo.smooth)
            BwGlowEngine.apply(photo, style)
        }

        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(photo, rect.left, rect.top, null)
        photo.recycle()

        if (signature) drawSignature(c, cw, ch, rect, frame)
        return out
    }

    private fun drawSignature(c: Canvas, cw: Int, ch: Int, photo: RectF, frame: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.22f
        }
        if (frame) {
            val bandTop = photo.bottom
            val bandBottom = ch - 0.045f * min(cw, ch)
            p.color = Color.parseColor("#1A1A1A")
            p.textSize = (bandBottom - bandTop) * 0.34f
            val cy = (bandTop + bandBottom) / 2f - (p.descent() + p.ascent()) / 2f
            c.drawText(SIGNATURE, cw / 2f, cy, p)
        } else {
            p.color = Color.WHITE
            p.textSize = ch * 0.028f
            p.setShadowLayer(ch * 0.004f, 0f, 0f, Color.argb(160, 0, 0, 0))
            c.drawText(SIGNATURE, cw / 2f, ch - ch * 0.035f, p)
        }
    }

    fun saveJpeg(bmp: Bitmap, file: File, quality: Int = 95) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    /** Zapis do Pictures/msphotodesign/<event> przez MediaStore. Zwraca opis lokalizacji. */
    fun saveToGallery(ctx: Context, bmp: Bitmap, displayName: String, event: String, quality: Int = 95): String {
        val folder = "msphotodesign/" + event.replace(Regex("[^A-Za-z0-9ĄąĆćĘęŁłŃńÓóŚśŹźŻż _.-]"), "_")
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + folder)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
        return "Pictures/$folder/$displayName"
    }
}
