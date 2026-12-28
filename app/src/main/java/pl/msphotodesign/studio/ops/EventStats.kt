package pl.msphotodesign.studio.ops

/** Statystyki jednego wydarzenia. Kubełki godzinowe: klucz = czas w ms / godzina. */
data class EventStats(
    val imported: Int = 0,
    val printed: Int = 0,
    val exports: Int = 0,
    val failed: Int = 0,
    val printsByHour: Map<Long, Int> = emptyMap()
) {
    fun onImported() = copy(imported = imported + 1)
    fun onExport() = copy(exports = exports + 1)
    fun onFailed() = copy(failed = failed + 1)

    fun onPrinted(copies: Int, now: Long): EventStats {
        val h = now / HOUR_MS
        return copy(printed = printed + copies, printsByHour = printsByHour + (h to (printsByHour[h] ?: 0) + copies))
    }

    /** Ostatnie [hours] kubełków (od najstarszego do bieżącego), także puste – do wykresu słupkowego. */
    fun hourly(now: Long, hours: Int = 12): List<Pair<Long, Int>> {
        val cur = now / HOUR_MS
        return (cur - hours + 1..cur).map { it to (printsByHour[it] ?: 0) }
    }

    /** Średnia odbitek na godzinę w okresie od pierwszego wydruku do teraz (pełne godziny, min. 1). */
    fun perHourAverage(now: Long): Double {
        val first = printsByHour.keys.minOrNull() ?: return 0.0
        val span = (now / HOUR_MS - first + 1).coerceAtLeast(1)
        return printed.toDouble() / span
    }

    companion object { const val HOUR_MS = 3_600_000L }
}
