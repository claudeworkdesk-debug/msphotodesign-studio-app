package pl.msphotodesign.studio.imaging

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.Geometry

/**
 * Miniatury kolejki z naniesionym stylem: małe (dłuższy bok [LONG_EDGE] px), liczone w tle,
 * z cache LRU (limit pamięci w bajtach) po kluczu id + styl + geometria. Anulowanie działa przez
 * korutynę wywołującą (zmiana klucza / opuszczenie kompozycji), a równoległość ogranicza semafor.
 */
object ThumbRenderer {

    const val LONG_EDGE = 360

    data class Key(val id: String, val style: EditStyle, val geo: Geometry)

    private val cache = object : LruCache<Key, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceIn(8 shl 20, 32 shl 20)
    ) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(2)

    fun cached(key: Key): Bitmap? = cache.get(key)

    /** Zwraca miniaturę z cache albo renderuje ją w tle (null przy błędzie / braku pamięci). */
    suspend fun get(path: String, key: Key): Bitmap? {
        cache.get(key)?.let { return it }
        return gate.withPermit {
            cache.get(key) ?: withContext(Dispatchers.Default) { render(path, key) }?.also { cache.put(key, it) }
        }
    }

    private fun render(path: String, key: Key): Bitmap? = try {
        val src = ImageIO.decode(path, LONG_EDGE)
        src?.let {
            ImageIO.render(it, key.geo, key.style, frame = false, signature = false, outLong = LONG_EDGE).also { _ -> it.recycle() }
        }
    } catch (_: OutOfMemoryError) {
        null
    }
}
