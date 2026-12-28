package pl.msphotodesign.studio.print.ipp

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import pl.msphotodesign.studio.data.PrintState
import java.io.File

/** Drukarka odmówiła zadania z powodu stanu sprzętu (papier/kaseta/zacięcie) – bez fallbacku na okno systemowe. */
class IppBlocked(message: String) : Exception(message)

class IppResult(val state: PrintState, val note: String)

/**
 * Druk bezpośredni IPP/1.1 (Print-Job, Get-Printer-Attributes, Get-Job-Attributes).
 * EKSPERYMENTALNE – nie testowane z fizyczną drukarką SELPHY CP1500.
 */
class IppPrinterService(private val ctx: Context) {
    private val resolved = HashMap<String, IppEndpoint>()

    /** Get-Printer-Attributes z ewentualnym podmienieniem ścieżki (/ipp/print, /ipp, /), zapamiętywanym po udanej próbie. */
    private suspend fun fetchInfo(client: IppClient, ep: IppEndpoint): Pair<IppEndpoint, IppPrinterInfo> {
        val key = "${ep.host}:${ep.port}"
        val candidates = (listOfNotNull(resolved[key]) + ep + IppEndpoint.FALLBACK_PATHS.map { ep.copy(path = it) }).distinct()
        var last: Exception? = null
        for (c in candidates) {
            try {
                val r = client.execute(c, IppRequests.getPrinterAttributes(client.nextId(), c.uri), readTimeoutMs = 8000)
                if (r.isSuccess) { resolved[key] = c; return c to IppPrinterInfo.from(r) }
                last = IppUnavailable("IPP status 0x%04X".format(r.code))
            } catch (e: IppUnavailable) {
                last = e
                if (e.message?.startsWith("Brak połączenia") == true) break // ścieżki nie pomogą, gdy host nieosiągalny
            }
        }
        throw (last as? IppUnavailable ?: IppUnavailable("Drukarka nie odpowiada"))
    }

    /** Odpytanie stanu do pigułki DRUKARKA; błędy zamieniane na stan "Niedostępna". */
    suspend fun status(ep: IppEndpoint): PrinterSnapshot = try {
        IppPrinterStatus.snapshot(fetchInfo(WifiNetwork.client(ctx), ep).second)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        IppPrinterStatus.offline(e.message ?: "Niedostępna")
    }

    /**
     * Wysyła [jpeg] jako Print-Job i śledzi zadanie. Wyjątki IppUnavailable/IppBlocked oznaczają, że zadanie
     * NIE zostało przyjęte; po przyjęciu zawsze zwracany jest [IppResult] (bez ryzyka podwójnego wydruku).
     */
    suspend fun print(
        ep: IppEndpoint, jpeg: File, jobName: String, copies: Int,
        onProgress: (Float, String) -> Unit
    ): IppResult {
        val client = WifiNetwork.client(ctx)
        val (endpoint, info) = fetchInfo(client, ep)
        val health = IppPrinterStatus.classify(info)
        if (health in setOf(PrinterHealth.NO_PAPER, PrinterHealth.NO_INK, PrinterHealth.JAM)) throw IppBlocked("Drukarka: ${health.label}")
        if (health == PrinterHealth.OFFLINE || (info.formats.isNotEmpty() && "image/jpeg" !in info.formats)) {
            throw IppUnavailable(if (health == PrinterHealth.OFFLINE) "Drukarka niedostępna" else "Drukarka nie przyjmuje image/jpeg")
        }
        val media = IppMedia.choose(info.mediaReady, info.mediaSupported)
        val bytes = withContext(Dispatchers.IO) { jpeg.readBytes() }
        onProgress(0.35f, "Wysyłanie do drukarki (IPP)")
        val resp = try {
            client.execute(endpoint, IppRequests.printJob(client.nextId(), endpoint.uri, jobName, copies, media, bytes), readTimeoutMs = 45000)
        } catch (e: IppUnavailable) {
            // żądanie wyszło, a odpowiedzi brak: drukarka mogła przyjąć zadanie – nie przechodzimy do okna systemowego (podwójny wydruk)
            if (e.afterSend) throw IppBlocked("Brak potwierdzenia z drukarki (${e.message}) – sprawdź, czy odbitka wychodzi; użyj PONÓW tylko jeśli nie")
            throw e
        }
        if (!resp.isSuccess) throw IppUnavailable("Drukarka odrzuciła zadanie (IPP 0x%04X)".format(resp.code))
        val jobId = resp.int("job-id") ?: return IppResult(PrintState.DONE, "Wysłano (drukarka nie zwróciła numeru zadania)")
        return track(client, endpoint, jobId, copies, onProgress)
    }

    private suspend fun track(client: IppClient, ep: IppEndpoint, jobId: Int, copies: Int, onProgress: (Float, String) -> Unit): IppResult {
        var failures = 0
        var sawProcessing = false
        val deadline = System.currentTimeMillis() + 10 * 60_000L
        while (System.currentTimeMillis() < deadline) {
            delay(1500)
            try {
                val r = client.execute(ep, IppRequests.getJobAttributes(client.nextId(), ep.uri, jobId), readTimeoutMs = 8000)
                failures = 0
                if (r.code == 0x0406) { // client-error-not-found: drukarka zapomniała zakończone zadanie
                    return if (sawProcessing) IppResult(PrintState.DONE, "Zakończono") else IppResult(PrintState.FAILED, "Drukarka zgubiła zadanie")
                }
                val p = IppJobProgress.of(r.int("job-state"), r.int("job-media-sheets-completed"), copies, r.strings("job-state-reasons"))
                if (p.phase == IppJobPhase.PROCESSING) sawProcessing = true
                onProgress(p.progress, p.note)
                if (p.terminal) return IppResult(
                    when (p.phase) { IppJobPhase.DONE -> PrintState.DONE; IppJobPhase.CANCELED -> PrintState.CANCELED; else -> PrintState.FAILED },
                    p.note
                )
            } catch (e: IppUnavailable) {
                if (++failures >= 4) return IppResult(PrintState.FAILED, "Utracono kontakt z drukarką: ${e.message}")
            }
        }
        return IppResult(PrintState.FAILED, "Przekroczono czas oczekiwania na drukarkę")
    }
}
