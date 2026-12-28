package pl.msphotodesign.studio.ops

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import pl.msphotodesign.studio.imaging.ImageIO
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Kopia zapasowa do folderu wybranego przez Storage Access Framework (pendrive OTG, dokumenty w chmurze).
 * Struktura: <folder>/<wydarzenie>/Oryginaly oraz <folder>/<wydarzenie>/Eksport. Kopiowanie przyrostowe.
 */
class BackupManager(private val ctx: Context, private val importDir: File) {

    private class Item(val group: String, val meta: BackupPlan.LocalMeta, val mime: String, val open: () -> InputStream?)

    private val manifestFile = File(ctx.filesDir, "backup_manifest.json")

    suspend fun run(tree: Uri, event: String, onProgress: (BackupStatus) -> Unit): BackupStatus {
        var st = BackupStatus(running = true)
        onProgress(st)
        val resolver = ctx.contentResolver
        val manifest = loadManifest()
        try {
            val eventFolder = BackupPlan.folderName(event, "Event")
            val items = localItems(eventFolder)
            st = st.copy(total = items.size)
            onProgress(st)

            val rootDoc = DocumentsContract.getTreeDocumentId(tree)
            val eventDoc = findOrCreateDir(tree, rootDoc, eventFolder)
            val dirs = HashMap<String, Pair<String, Map<String, Long>>>() // grupa -> (docId, nazwa -> rozmiar)
            var consecutiveFailures = 0

            for (item in items) {
                currentCoroutineContext().ensureActive()
                try {
                    val (dirId, remote) = dirs.getOrPut(item.group) {
                        val id = findOrCreateDir(tree, eventDoc, item.group)
                        id to listFiles(tree, id)
                    }
                    val key = BackupPlan.manifestKey(tree.toString(), eventFolder, item.group, item.meta.name)
                    if (!BackupPlan.shouldCopy(item.meta, remote[item.meta.name], manifest.optString(key, null))) {
                        st = st.copy(skipped = st.skipped + 1)
                    } else {
                        copyOne(tree, dirId, item, remote.containsKey(item.meta.name))
                        manifest.put(key, item.meta.signature)
                        st = st.copy(copied = st.copied + 1)
                    }
                    consecutiveFailures = 0
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    consecutiveFailures++
                    st = st.copy(failed = st.failed + 1, lastError = describe(e, item.meta.name))
                    if (consecutiveFailures >= 3) {
                        st = st.copy(lastError = "Nośnik niedostępny – podłącz pendrive lub wybierz folder ponownie")
                        break
                    }
                }
                onProgress(st)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            st = st.copy(failed = st.failed + 1, lastError = describe(e, null))
        } finally {
            saveManifest(manifest)
        }
        return st.copy(running = false, finishedAt = System.currentTimeMillis())
    }

    private fun describe(e: Exception, name: String?): String = when (e) {
        is SecurityException -> "Brak uprawnień do folderu kopii – wybierz folder ponownie"
        is IllegalArgumentException, is java.io.FileNotFoundException, is UnsupportedOperationException ->
            "Nośnik niedostępny – podłącz pendrive lub wybierz folder ponownie"
        else -> (name?.let { "$it: " } ?: "") + (e.message ?: e.javaClass.simpleName)
    }

    // ── źródła lokalne ──

    private fun localItems(eventFolder: String): List<Item> {
        val originals = importDir.listFiles { f -> f.isFile && f.extension.lowercase() in ImageIO.IMAGE_EXT }.orEmpty().map { f ->
            Item("Oryginaly", BackupPlan.LocalMeta(f.name, f.length(), f.lastModified()), mimeOf(f.name)) { f.inputStream() }
        }
        return originals + exportedItems(eventFolder)
    }

    /** Pliki wyeksportowane przez aplikację (MediaStore: Pictures/msphotodesign/<wydarzenie>/) – własne wpisy czytamy bez uprawnień. */
    private fun exportedItems(eventFolder: String): List<Item> {
        val out = ArrayList<Item>()
        val resolver = ctx.contentResolver
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val like = "Pictures/msphotodesign/$eventFolder/%"
        try {
            resolver.query(
                collection,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.SIZE, MediaStore.Images.Media.DATE_MODIFIED),
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?", arrayOf(like), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val uri = Uri.withAppendedPath(collection, c.getLong(0).toString())
                    out.add(Item("Eksport", BackupPlan.LocalMeta(c.getString(1), c.getLong(2), c.getLong(3) * 1000), "image/jpeg") {
                        resolver.openInputStream(uri)
                    })
                }
            }
        } catch (_: Exception) { /* brak eksportów lub brak dostępu – kopiujemy same oryginały */ }
        return out
    }

    private fun mimeOf(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "heic", "heif" -> "image/heic"
        else -> "application/octet-stream"
    }

    // ── operacje SAF ──

    private fun docUri(tree: Uri, docId: String) = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    private fun listChildren(tree: Uri, parentId: String): List<Triple<String, String, Pair<String, Long>>> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val out = ArrayList<Triple<String, String, Pair<String, Long>>>()
        ctx.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) out.add(Triple(c.getString(0), c.getString(1), c.getString(2) to c.getLong(3)))
        } ?: throw IOException("Nie można odczytać folderu kopii")
        return out
    }

    private fun listFiles(tree: Uri, dirId: String): Map<String, Long> =
        listChildren(tree, dirId).filter { it.third.first != DocumentsContract.Document.MIME_TYPE_DIR }.associate { it.second to it.third.second }

    private fun findOrCreateDir(tree: Uri, parentId: String, name: String): String {
        listChildren(tree, parentId).firstOrNull { it.second == name && it.third.first == DocumentsContract.Document.MIME_TYPE_DIR }
            ?.let { return it.first }
        val created = DocumentsContract.createDocument(ctx.contentResolver, docUri(tree, parentId), DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw IOException("Nie można utworzyć folderu $name")
        return DocumentsContract.getDocumentId(created)
    }

    private fun copyOne(tree: Uri, dirId: String, item: Item, replace: Boolean) {
        val resolver = ctx.contentResolver
        if (replace) {
            listChildren(tree, dirId).firstOrNull { it.second == item.meta.name }?.let {
                DocumentsContract.deleteDocument(resolver, docUri(tree, it.first))
            }
        }
        val doc = DocumentsContract.createDocument(resolver, docUri(tree, dirId), item.mime, item.meta.name)
            ?: throw IOException("Nie można utworzyć pliku")
        try {
            val input = item.open() ?: throw IOException("Nie można odczytać pliku źródłowego")
            input.use { src -> (resolver.openOutputStream(doc, "w") ?: throw IOException("Nie można zapisać pliku")).use { dst -> src.copyTo(dst) } }
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, doc) } // nie zostawiamy uciętego pliku
            throw t
        }
    }

    // ── manifest (nazwa+rozmiar+mtime skopiowanych plików) ──

    private fun loadManifest(): JSONObject = runCatching { JSONObject(manifestFile.readText()) }.getOrDefault(JSONObject())

    private fun saveManifest(m: JSONObject) {
        runCatching {
            val tmp = File(manifestFile.parentFile, manifestFile.name + ".tmp")
            tmp.writeText(m.toString())
            if (!tmp.renameTo(manifestFile)) { manifestFile.delete(); tmp.renameTo(manifestFile) }
        }
    }
}
