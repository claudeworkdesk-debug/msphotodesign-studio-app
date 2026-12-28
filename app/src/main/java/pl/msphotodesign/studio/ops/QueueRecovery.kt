package pl.msphotodesign.studio.ops

import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState

/** Odtwarzanie kolejki druku po restarcie aplikacji. */
object QueueRecovery {
    const val MAX_PERSISTED = 50

    /**
     * QUEUED/PREPARING wracają do kolejki (nic jeszcze nie poszło do drukarki), DIALOG/SENDING są
     * oznaczone jako przerwane – użytkownik decyduje o ponowieniu, bo odbitka mogła już wyjść.
     * Zadania, których zdjęcia już nie ma, kończą się błędem.
     */
    fun recover(queue: List<PrintJobItem>, photoExists: (String) -> Boolean): List<PrintJobItem> =
        queue.take(MAX_PERSISTED).map { j ->
            when {
                j.state in ACTIVE && !photoExists(j.photoId) -> j.copy(state = PrintState.FAILED, note = "Brak zdjęcia po restarcie")
                j.state == PrintState.QUEUED || j.state == PrintState.PREPARING ->
                    j.copy(state = PrintState.QUEUED, progress = 0f, note = "Wznowiono po restarcie")
                j.state == PrintState.DIALOG || j.state == PrintState.SENDING ->
                    j.copy(state = PrintState.INTERRUPTED, note = "Przerwano – ponów")
                else -> j
            }
        }

    private val ACTIVE = setOf(PrintState.QUEUED, PrintState.PREPARING, PrintState.DIALOG, PrintState.SENDING)
}
