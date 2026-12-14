package pl.msphotodesign.studio.importer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import pl.msphotodesign.studio.data.SourceState
import pl.msphotodesign.studio.imaging.DemoPortraits
import pl.msphotodesign.studio.imaging.ImageIO
import java.io.File

/** Kontekst przekazywany źródłom importu przez [ImportManager]. */
class SourceContext(
    val app: Context,
    val importDir: File,
    private val seen: MutableSet<String>,
    val report: (SourceState) -> Unit,
    val emit: suspend (File) -> Unit
) {
    fun isSeen(key: String) = synchronized(seen) { key in seen }
    fun markSeen(key: String) = synchronized(seen) { seen.add(key) }

    /** Unikalny plik docelowy w katalogu kolejki. */
    fun targetFile(name: String): File {
        val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        var f = File(importDir, clean)
        if (f.exists()) f = File(importDir, "${System.currentTimeMillis()}_$clean")
        return f
    }
}

interface ImportSource {
    /** Ciągła obserwacja (auto-import). Anulowana przez anulowanie korutyny. */
    suspend fun run(ctx: SourceContext)

    /** Jednorazowy import ręczny – pobiera ostatnie zdjęcia, których jeszcze nie zaimportowano. */
    suspend fun scanOnce(ctx: SourceContext)
}

const val MANUAL_LIMIT = 24

// ───────────────────────────── DEMO ─────────────────────────────

class DemoSource : ImportSource {
    private var counter = 0
    private var battery = 87

    private suspend fun shoot(ctx: SourceContext) {
        val seed = counter++
        val f = ctx.targetFile("DEMO_%04d.jpg".format(seed + 1))
        DemoPortraits.create(seed, f)
        ctx.emit(f)
    }

    override suspend fun run(ctx: SourceContext) {
        ctx.report(SourceState(true, false, "Demo • symulator", battery))
        if (counter == 0) repeat(4) { shoot(ctx); delay(150) }
        while (currentCoroutineContext().isActive) {
            delay(15_000)
            shoot(ctx)
            if (counter % 3 == 0 && battery > 5) battery--
            ctx.report(SourceState(true, false, "Demo • symulator", battery))
        }
    }

    override suspend fun scanOnce(ctx: SourceContext) {
        ctx.report(SourceState(true, false, "Demo • symulator", battery))
        shoot(ctx)
    }
}

// ───────────────────────── FOLDER OBSERWOWANY ─────────────────────────

/**
 * Obserwuje folder wskazany przez Storage Access Framework (np. folder synchronizowany przez
 * Canon Camera Connect lub katalog DCIM na karcie w czytniku OTG).
 * Nowy plik jest importowany dopiero, gdy jego rozmiar przestanie rosnąć (kończy się zapis/synchronizacja).
 * Gdy obok RAW leży JPG o tej samej nazwie, importowany jest JPG.
 */
class FolderSource(private val tree: Uri) : ImportSource {

    private data class Entry(val docId: String, val name: String, val size: Long, val modified: Long) {
        val key get() = "folder:$docId:$size:$modified"
        val base get() = name.substringBeforeLast('.').lowercase()
        val ext get() = name.substringAfterLast('.', "").lowercase()
    }

    private fun list(ctx: Context, parentDocId: String, depth: Int, out: MutableList<Entry>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        ctx.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                if (c.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < 3) list(ctx, id, depth + 1, out)
                } else if (name.substringAfterLast('.', "").lowercase() in ImageIO.IMAGE_EXT) {
                    out += Entry(id, name, c.getLong(2), c.getLong(3))
                }
            }
        }
    }

    private fun snapshot(ctx: Context): List<Entry> {
        val root = DocumentsContract.getTreeDocumentId(tree)
        val all = mutableListOf<Entry>()
        list(ctx, root, 0, all)
        val jpgBases = all.filter { it.ext in setOf("jpg", "jpeg") }.map { it.base }.toSet()
        return all.filterNot { it.ext in ImageIO.RAW_EXT && it.base in jpgBases }
    }

    private fun copy(ctx: SourceContext, e: Entry): File? {
        return try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
            val target = ctx.targetFile(e.name)
            val ok = ctx.app.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { input.copyTo(it) }
                true
            } ?: false
            if (ok) target else null
        } catch (t: CancellationException) {
            throw t
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun import(ctx: SourceContext, e: Entry) {
        ctx.markSeen(e.key)
        copy(ctx, e)?.let { ctx.emit(it) }
    }

    override suspend fun run(ctx: SourceContext) {
        ctx.report(SourceState(false, true, "Skanowanie folderu…"))
        val pending = HashMap<String, Long>() // key -> rozmiar z poprzedniego skanu
        var first = true
        while (currentCoroutineContext().isActive) {
            try {
                val snap = snapshot(ctx.app)
                if (first) { // zdjęcia już obecne w folderze to "stan wyjściowy"
                    snap.forEach { ctx.markSeen(it.key) }
                    first = false
                }
                for (e in snap.sortedBy { it.modified }) {
                    if (ctx.isSeen(e.key)) continue
                    val prev = pending[e.key]
                    if (prev != null && prev == e.size && e.size > 0) {
                        pending.remove(e.key)
                        import(ctx, e)
                    } else pending[e.key] = e.size
                }
                ctx.report(SourceState(true, false, "Folder • obserwacja"))
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
                ctx.report(SourceState(false, false, "Folder niedostępny"))
            }
            delay(2000)
        }
    }

    override suspend fun scanOnce(ctx: SourceContext) {
        ctx.report(SourceState(false, true, "Import z folderu…"))
        try {
            snapshot(ctx.app).filterNot { ctx.isSeen(it.key) }
                .sortedByDescending { it.modified }.take(MANUAL_LIMIT).reversed()
                .forEach { import(ctx, it) }
            ctx.report(SourceState(true, false, "Folder • import ręczny"))
        } catch (t: CancellationException) {
            throw t
        } catch (_: Throwable) {
            ctx.report(SourceState(false, false, "Folder niedostępny"))
        }
    }
}
