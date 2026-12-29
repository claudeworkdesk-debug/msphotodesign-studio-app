package pl.msphotodesign.studio.importer

import pl.msphotodesign.studio.imaging.ImageIO

/** Plik widziany w obserwowanym folderze. Klucz zawiera rozmiar i datę – zmiana pliku = nowy klucz. */
data class FolderEntry(val docId: String, val name: String, val size: Long, val modified: Long) {
    val key get() = "folder:$docId:$size:$modified"
    val base get() = name.substringBeforeLast('.').lowercase()
    val ext get() = name.substringAfterLast('.', "").lowercase()
}

/**
 * Czysta logika obserwacji folderu (bez Androida – testowana na JVM).
 *
 * - Pierwszy odczyt to "stan wyjściowy": zdjęcia już leżące w folderze NIE są importowane automatycznie,
 *   ale NIE są też uznane za zaimportowane – import ręczny nadal może je pobrać.
 * - Nowy plik jest zwracany dopiero, gdy w dwóch kolejnych odczytach ma ten sam klucz (zapis się skończył).
 * - Nieudane kopiowanie jest ponawiane (do [MAX_RETRIES] razy), plik jest oznaczany jako zaimportowany
 *   dopiero po sukcesie (robi to wywołujący).
 */
class FolderWatchLogic {
    private var started = false
    private val baseline = HashSet<String>()
    private val pending = HashSet<String>()
    private val retries = HashMap<String, Int>()

    val hasBaseline get() = started

    /** @return pliki gotowe do pobrania (kolejność: od najstarszych). */
    fun poll(snapshot: List<FolderEntry>, isImported: (String) -> Boolean): List<FolderEntry> {
        if (!started) {
            started = true
            baseline += snapshot.map { it.key }
            return emptyList()
        }
        val ready = ArrayList<FolderEntry>()
        val current = HashSet<String>()
        for (e in snapshot.sortedBy { it.modified }) {
            if (e.key in baseline || isImported(e.key)) continue
            current += e.key
            if (e.key in pending) ready += e else pending += e.key
        }
        pending.retainAll(current) // plik, który się zmienił lub zniknął, zaczyna od nowa
        return ready
    }

    /** Kopia się nie udała: spróbuj ponownie w następnym odczycie albo zrezygnuj po [MAX_RETRIES]. */
    fun failed(e: FolderEntry) {
        val n = (retries[e.key] ?: 0) + 1
        retries[e.key] = n
        if (n >= MAX_RETRIES) { baseline += e.key; pending.remove(e.key) } else pending += e.key
    }

    companion object {
        const val MAX_RETRIES = 5

        /** Gdy obok RAW leży JPG o tej samej nazwie, importujemy tylko JPG. */
        fun preferJpg(all: List<FolderEntry>): List<FolderEntry> {
            val jpgBases = all.filter { it.ext == "jpg" || it.ext == "jpeg" }.map { it.base }.toSet()
            return all.filterNot { it.ext in ImageIO.RAW_EXT && it.base in jpgBases }
        }

        /** Import ręczny: najnowsze nieimportowane (niezależnie od stanu wyjściowego), od najstarszych. */
        fun manual(snapshot: List<FolderEntry>, isImported: (String) -> Boolean, limit: Int): List<FolderEntry> =
            snapshot.filterNot { isImported(it.key) }.sortedByDescending { it.modified }.take(limit).reversed()
    }
}
