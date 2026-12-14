package pl.msphotodesign.studio.print

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintJob
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference

/**
 * Wydruk przez systemowy Android Print Framework (PrintManager) – działa z usługami druku
 * Canon Print Service / Mopria po Wi-Fi lub Wi-Fi Direct. Nośnik: 4x6" (10x15 cm), 300 dpi, bez marginesów.
 */
object PrintController {

    private var activityRef: WeakReference<Activity>? = null

    fun attach(a: Activity) { activityRef = WeakReference(a) }
    fun detach(a: Activity) { if (activityRef?.get() === a) activityRef = null }

    /** Uruchamia zadanie druku dla gotowego pliku JPG (1200x1800 / 1800x1200). Wymaga aktywnej Activity. */
    fun print(jobName: String, file: File, copies: Int): PrintJob {
        val a = activityRef?.get() ?: throw IllegalStateException("Aplikacja nie jest na pierwszym planie")
        val pm = a.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val landscape = bounds.outWidth > bounds.outHeight
        val media = PrintAttributes.MediaSize.NA_INDEX_4X6.let { if (landscape) it.asLandscape() else it.asPortrait() }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(media)
            .setResolution(PrintAttributes.Resolution("r300", "300 dpi", 300, 300))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
        return pm.print(jobName, PhotoAdapter(a, file, copies.coerceAtLeast(1), jobName), attrs)
    }

    private class PhotoAdapter(
        private val ctx: Context,
        private val file: File,
        private val copies: Int,
        private val name: String
    ) : PrintDocumentAdapter() {

        private var attrs: PrintAttributes? = null

        override fun onLayout(
            old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal?,
            cb: LayoutResultCallback, extras: Bundle?
        ) {
            if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
            attrs = new
            val info = PrintDocumentInfo.Builder("$name.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
                .setPageCount(copies)
                .build()
            cb.onLayoutFinished(info, old != new)
        }

        override fun onWrite(
            pages: Array<out PageRange>, dest: ParcelFileDescriptor, cancel: CancellationSignal?,
            cb: WriteResultCallback
        ) {
            val a = attrs
            if (a == null) { cb.onWriteFailed("brak atrybutów"); return }
            val pdf = PrintedPdfDocument(ctx, a)
            try {
                val bmp = BitmapFactory.decodeFile(file.absolutePath)
                    ?: run { cb.onWriteFailed("nie można odczytać pliku"); return }
                for (i in 0 until copies) {
                    if (cancel?.isCanceled == true) { cb.onWriteCancelled(); return }
                    val page = pdf.startPage(i)
                    drawFill(page.canvas, bmp, RectF(page.info.contentRect))
                    pdf.finishPage(page)
                }
                bmp.recycle()
                FileOutputStream(dest.fileDescriptor).use { pdf.writeTo(it) }
                cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (t: Throwable) {
                cb.onWriteFailed(t.message)
            } finally {
                pdf.close()
            }
        }

        private fun drawFill(c: android.graphics.Canvas, bmp: Bitmap, dst: RectF) {
            val bmpLandscape = bmp.width > bmp.height
            val pageLandscape = dst.width() > dst.height()
            val m = Matrix()
            var w = bmp.width.toFloat()
            var h = bmp.height.toFloat()
            if (bmpLandscape != pageLandscape) {
                m.postRotate(90f, 0f, 0f); m.postTranslate(h, 0f)
                val t = w; w = h; h = t
            }
            val s = maxOf(dst.width() / w, dst.height() / h)
            m.postScale(s, s)
            m.postTranslate(dst.left + (dst.width() - w * s) / 2f, dst.top + (dst.height() - h * s) / 2f)
            c.drawBitmap(bmp, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
    }
}
