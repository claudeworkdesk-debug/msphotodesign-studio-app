package pl.msphotodesign.studio.ops

enum class PaperLevel { OK, LOW, EMPTY }

/** Licznik odbitek w kasecie SELPHY (RP-108 = 108 odbitek). */
data class PaperState(val capacity: Int = DEFAULT_CAPACITY, val remaining: Int = DEFAULT_CAPACITY) {
    val level: PaperLevel
        get() = when {
            remaining <= 0 -> PaperLevel.EMPTY
            remaining <= LOW_THRESHOLD -> PaperLevel.LOW
            else -> PaperLevel.OK
        }

    fun consume(n: Int) = copy(remaining = (remaining - n).coerceAtLeast(0))
    fun newCassette() = copy(remaining = capacity)
    fun withCapacity(c: Int): PaperState {
        val cap = c.coerceIn(1, 999)
        return PaperState(cap, remaining.coerceAtMost(cap))
    }

    /** Komunikat, gdy po zużyciu papieru poziom się pogorszył względem [prev]; w przeciwnym razie null. */
    fun warningAfter(prev: PaperState): String? = when {
        level == PaperLevel.EMPTY && prev.level != PaperLevel.EMPTY -> "Kaseta pusta – wymień kasetę papieru i naciśnij „Nowa kaseta”"
        level == PaperLevel.LOW && prev.level == PaperLevel.OK -> "Zostało $remaining odbitek w kasecie – przygotuj nową"
        else -> null
    }

    companion object {
        const val DEFAULT_CAPACITY = 108
        const val LOW_THRESHOLD = 10
    }
}
