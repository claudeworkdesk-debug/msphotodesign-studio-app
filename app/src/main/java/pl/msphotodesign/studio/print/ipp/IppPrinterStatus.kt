package pl.msphotodesign.studio.print.ipp

/** Realny stan drukarki widoczny w pigułce DRUKARKA. */
enum class PrinterHealth(val label: String, val ok: Boolean) {
    READY("Gotowa", true),
    PRINTING("Drukuje", true),
    NO_PAPER("Brak papieru", false),
    NO_INK("Brak kasety", false),
    JAM("Zacięcie", false),
    ERROR("Błąd drukarki", false),
    OFFLINE("Niedostępna", false)
}

/** Dane z Get-Printer-Attributes istotne dla aplikacji. */
data class IppPrinterInfo(
    val stateCode: Int?,
    val reasons: List<String>,
    val markerLevels: List<Int>,
    val mediaReady: List<String>,
    val mediaSupported: List<String>,
    val makeModel: String?,
    val acceptingJobs: Boolean?,
    val formats: List<String>
) {
    companion object {
        fun from(m: IppMessage) = IppPrinterInfo(
            stateCode = m.int("printer-state"),
            reasons = m.strings("printer-state-reasons"),
            markerLevels = m.ints("marker-levels"),
            mediaReady = m.strings("media-ready"),
            mediaSupported = m.strings("media-supported"),
            makeModel = m.strings("printer-make-and-model").firstOrNull(),
            acceptingJobs = m.attr("printer-is-accepting-jobs")?.values?.firstOrNull()?.asBool(),
            formats = m.strings("document-format-supported")
        )
    }
}

/** Migawka do UI: stan + opis + poziom materiałów. */
data class PrinterSnapshot(val health: PrinterHealth, val detail: String, val model: String?, val supplyPercent: Int?)

object IppPrinterStatus {
    private const val STATE_PROCESSING = 4
    private const val STATE_STOPPED = 5

    /** Usuwa przyrostek -error/-warning/-report z printer-state-reasons. */
    private fun base(reason: String) = reason.removeSuffix("-error").removeSuffix("-warning").removeSuffix("-report")

    fun classify(i: IppPrinterInfo): PrinterHealth {
        val r = i.reasons.map(::base).filter { it != "none" }
        return when {
            r.any { it.startsWith("media-jam") || it == "paper-jam" } -> PrinterHealth.JAM
            r.any { it == "media-empty" || it == "media-needed" || it == "input-tray-missing" || it == "media-tray-empty" } -> PrinterHealth.NO_PAPER
            r.any { it == "marker-supply-empty" || it == "toner-empty" || it == "ink-empty" || it == "marker-waste-full" } ||
                i.markerLevels.any { it == 0 } -> PrinterHealth.NO_INK
            r.any { it == "offline" || it == "shutdown" || it == "paused" } || i.acceptingJobs == false -> PrinterHealth.OFFLINE
            r.any { it == "cover-open" || it == "door-open" || it == "other" } || i.stateCode == STATE_STOPPED -> PrinterHealth.ERROR
            i.stateCode == STATE_PROCESSING -> PrinterHealth.PRINTING
            else -> PrinterHealth.READY
        }
    }

    fun snapshot(i: IppPrinterInfo): PrinterSnapshot {
        val health = classify(i)
        // poziom -1/-2/-3 oznacza "nieznany" (RFC 8011), pomijamy
        val supply = i.markerLevels.filter { it in 0..100 }.minOrNull()
        return PrinterSnapshot(health, health.label + (supply?.let { " • materiały $it%" } ?: ""), i.makeModel, supply)
    }

    fun offline(reason: String) = PrinterSnapshot(PrinterHealth.OFFLINE, reason, null, null)
}

/** job-state z RFC 8011: 3 oczekuje, 4 wstrzymane, 5 drukuje, 6 zatrzymane, 7 anulowane, 8 przerwane, 9 zakończone. */
enum class IppJobPhase { WAITING, PROCESSING, DONE, CANCELED, ABORTED }

data class IppJobProgress(val phase: IppJobPhase, val progress: Float, val note: String) {
    val terminal: Boolean get() = phase == IppJobPhase.DONE || phase == IppJobPhase.CANCELED || phase == IppJobPhase.ABORTED

    companion object {
        fun of(jobState: Int?, sheetsDone: Int?, copies: Int, reasons: List<String> = emptyList()): IppJobProgress = when (jobState) {
            9 -> IppJobProgress(IppJobPhase.DONE, 1f, "Wydrukowano")
            7 -> IppJobProgress(IppJobPhase.CANCELED, 0f, "Zadanie anulowane w drukarce")
            8 -> {
                val rs = reasons.filter { it != "none" }
                IppJobProgress(IppJobPhase.ABORTED, 0f, "Drukarka przerwała zadanie" + if (rs.isEmpty()) "" else " (" + rs.joinToString() + ")")
            }
            5, 6 -> {
                val done = (sheetsDone ?: 0).coerceIn(0, copies)
                IppJobProgress(IppJobPhase.PROCESSING, 0.5f + 0.45f * done / copies.coerceAtLeast(1), "Drukarka drukuje ($done/$copies)")
            }
            4 -> IppJobProgress(IppJobPhase.WAITING, 0.4f, "Zadanie wstrzymane w drukarce")
            else -> IppJobProgress(IppJobPhase.WAITING, 0.4f, "Zadanie w kolejce drukarki")
        }
    }
}

object IppMedia {
    private val PREFERRED = listOf("na_index-4x6_4x6in", "na_index-4x6_4x6in.fb", "jpn_hagaki_100x148mm", "om_100x148_100x148mm", "iso_a6_105x148mm")

    /** Wybiera nośnik 10x15 z listy obsługiwanych/gotowych; null = nie podawaj (drukarka użyje własnego domyślnego). */
    fun choose(ready: List<String>, supported: List<String>): String? {
        val all = ready + supported
        PREFERRED.firstOrNull { it in all }?.let { return it }
        return all.firstOrNull { it.contains("4x6") || it.contains("100x148") }
    }
}
