package pl.msphotodesign.studio.importer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
 * Canon Camera Connect lub katalog DCIM na karcie w czytniku OTG). Cała praca na wątku IO.
 * Logika (stan wyjściowy, stabilność pliku, ponawianie) jest w [FolderWatchLogic].
 */
class FolderSource(private val tree: Uri) : ImportSource {

    private class FolderUnavailable(msg: String) : Exception(msg)

    private fun list(ctx: Context, parentDocId: String, depth: Int, out: MutableList<FolderEntry>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val cursor = ctx.contentResolver.query(children, cols, null, null, null)
            ?: throw FolderUnavailable("brak dostępu do folderu")
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                if (c.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < 3) list(ctx, id, depth + 1, out)
                } else if (name.substringAfterLast('.', "").lowercase() in ImageIO.IMAGE_EXT) {
                    out += FolderEntry(id, name, if (c.isNull(2)) 0L else c.getLong(2), if (c.isNull(3)) 0L else c.getLong(3))
                }
            }
        }
    }

    private fun snapshot(ctx: Context): List<FolderEntry> {
        val all = mutableListOf<FolderEntry>()
        list(ctx, DocumentsContract.getTreeDocumentId(tree), 0, all)
        return FolderWatchLogic.preferJpg(all)
    }

    /** Kopiuje plik do kolejki; zwraca null, gdy się nie udało (puste dane = niepełny plik). */
    private fun copy(ctx: SourceContext, e: FolderEntry): File? {
        val target = ctx.targetFile(e.name)
        return try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
            ctx.app.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
            if (target.length() > 0) target else { target.delete(); null }
        } catch (t: CancellationException) {
            target.delete(); throw t
        } catch (_: Throwable) {
            target.delete(); null
        }
    }

    /** @return true, gdy plik trafił do kolejki. Oznaczany jako zaimportowany dopiero po sukcesie. */
    private suspend fun import(ctx: SourceContext, e: FolderEntry): Boolean {
        val f = withContext(Dispatchers.IO) { copy(ctx, e) } ?: return false
        ctx.markSeen(e.key)
        ctx.emit(f)
        return true
    }

    private fun problem(t: Throwable) = when (t) {
        is SecurityException -> "brak uprawnień – wybierz folder ponownie"
        is FolderUnavailable -> t.message ?: "folder niedostępny"
        else -> "błąd odczytu folderu (${t.javaClass.simpleName})"
    }

    override suspend fun run(ctx: SourceContext) {
        ctx.report(SourceState(false, true, "Folder • skanowanie…"))
        val logic = FolderWatchLogic()
        while (currentCoroutineContext().isActive) {
            try {
                val snap = withContext(Dispatchers.IO) { snapshot(ctx.app) }
                val first = !logic.hasBaseline
                var imported = 0
                for (e in logic.poll(snap) { ctx.isSeen(it) }) {
                    if (import(ctx, e)) imported++ else logic.failed(e)
                }
                ctx.report(
                    SourceState(
                        true, false,
                        if (first) "Folder • ${snap.size} plików w folderze, czekam na nowe"
                        else "Folder • obserwacja (${snap.size} plików)" + if (imported > 0) " • +$imported" else ""
                    )
                )
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                ctx.report(SourceState(false, false, "Folder • ${problem(t)}"))
            }
            delay(2000)
        }
    }

    override suspend fun scanOnce(ctx: SourceContext) {
        ctx.report(SourceState(false, true, "Folder • import ręczny…"))
        try {
            val snap = withContext(Dispatchers.IO) { snapshot(ctx.app) }
            var imported = 0
            for (e in FolderWatchLogic.manual(snap, { ctx.isSeen(it) }, MANUAL_LIMIT)) if (import(ctx, e)) imported++
            ctx.report(
                SourceState(
                    true, false,
                    if (imported > 0) "Folder • zaimportowano $imported (w folderze: ${snap.size})"
                    else "Folder • brak nowych zdjęć (w folderze: ${snap.size})"
                )
            )
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            ctx.report(SourceState(false, false, "Folder • ${problem(t)}"))
        }
    }
}
