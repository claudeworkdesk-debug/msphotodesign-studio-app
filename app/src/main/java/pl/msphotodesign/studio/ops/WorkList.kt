package pl.msphotodesign.studio.ops

import pl.msphotodesign.studio.data.PhotoItem

/**
 * Lista zdjęć "do pracy" (edycja / wydruk). Gdy nic nie jest zaznaczone, pracujemy na wszystkich widocznych zdjęciach.
 * Czysta logika – testowana na JVM.
 */
object WorkList {
    fun of(shown: List<PhotoItem>): List<PhotoItem> = shown.filter { it.marked }.ifEmpty { shown }

    /** Id sąsiedniego zdjęcia na liście (bez zapętlania); null = brak (koniec listy). Gdy bieżące nie jest na liście: pierwsze/ostatnie. */
    fun step(list: List<PhotoItem>, currentId: String?, delta: Int): String? {
        if (list.isEmpty()) return null
        val i = list.indexOfFirst { it.id == currentId }
        if (i < 0) return (if (delta >= 0) list.first() else list.last()).id
        return list.getOrNull(i + delta)?.id
    }

    /** Pozycja "n z m" bieżącego zdjęcia; null, gdy nie ma go na liście. */
    fun position(list: List<PhotoItem>, currentId: String?): Pair<Int, Int>? {
        val i = list.indexOfFirst { it.id == currentId }
        return if (i < 0) null else (i + 1) to list.size
    }

    /** Zdjęcia do wydruku zaznaczonych: chronologicznie, bez już wydrukowanych. */
    fun toPrint(photos: List<PhotoItem>): Pair<List<PhotoItem>, Int> {
        val marked = photos.filter { it.marked }.sortedBy { it.addedAt }
        val todo = marked.filter { it.status != pl.msphotodesign.studio.data.PhotoStatus.WYDRUKOWANO }
        return todo to (marked.size - todo.size)
    }
}
