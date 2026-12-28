package pl.msphotodesign.studio.ops

import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoStatus
import java.util.Calendar
import java.util.TimeZone

enum class FilterMode(val label: String) {
    ALL("Wszystkie"), STARS3("≥3★"), REJECTED("Odrzucone"), UNPRINTED("Niewydrukowane"), PRINTED("Wydrukowane")
}

/** Filtry i sortowanie listy zdjęć w kolumnie importu (czysta logika, bez Androida). */
data class PhotoFilter(
    val mode: FilterMode = FilterMode.ALL,
    val newestFirst: Boolean = true,
    /** Zakres godzin dodania (0..23, włącznie); od > do oznacza zakres przez północ, np. 22–02. */
    val fromHour: Int? = null,
    val toHour: Int? = null,
    val query: String = ""
) {
    /** Czy zawęża listę (samo sortowanie nie jest filtrem). */
    val active: Boolean get() = mode != FilterMode.ALL || fromHour != null || toHour != null || query.isNotBlank()

    fun apply(photos: List<PhotoItem>, zone: TimeZone = TimeZone.getDefault()): List<PhotoItem> {
        val q = query.trim().lowercase()
        val filtered = photos.filter { p ->
            val modeOk = when (mode) {
                FilterMode.ALL -> true
                FilterMode.STARS3 -> p.rating >= 3
                FilterMode.REJECTED -> p.rejected
                FilterMode.UNPRINTED -> p.status != PhotoStatus.WYDRUKOWANO
                FilterMode.PRINTED -> p.status == PhotoStatus.WYDRUKOWANO
            }
            modeOk && inHours(hourOf(p.addedAt, zone)) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.tag.lowercase().contains(q))
        }
        return if (newestFirst) filtered.sortedByDescending { it.addedAt } else filtered.sortedBy { it.addedAt }
    }

    fun inHours(hour: Int): Boolean {
        if (fromHour == null && toHour == null) return true
        val f = fromHour ?: 0
        val t = toHour ?: 23
        return if (f <= t) hour in f..t else hour >= f || hour <= t
    }

    private fun hourOf(ms: Long, zone: TimeZone): Int =
        Calendar.getInstance(zone).apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)
}
