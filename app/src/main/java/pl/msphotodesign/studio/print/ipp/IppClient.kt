package pl.msphotodesign.studio.print.ipp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/** Błąd transportu lub protokołu IPP przed przyjęciem zadania – bezpieczny do fallbacku na okno systemowe. */
class IppUnavailable(message: String, val afterSend: Boolean = false) : Exception(message)

/**
 * Klient IPP po surowym gnieździe HTTP. [socketFactory] i [resolve] pozwalają związać połączenie z siecią
 * Wi-Fi drukarki (która zwykle nie ma Internetu). Anulowanie korutyny zamyka gniazdo i przerywa blokujące IO.
 */
class IppClient(
    private val socketFactory: () -> Socket = { Socket() },
    private val resolve: (String) -> InetAddress = { InetAddress.getByName(it) },
    private val connectTimeoutMs: Int = 4000
) {
    private val ids = AtomicInteger(1)
    fun nextId() = ids.getAndIncrement()

    suspend fun execute(ep: IppEndpoint, msg: IppMessage, readTimeoutMs: Int = 15000): IppMessage = coroutineScope {
        val socket = socketFactory()
        val work = async(Dispatchers.IO) {
            var sent = false // po wysłaniu żądania nie wiemy, czy drukarka przyjęła zadanie
            try {
                socket.connect(InetSocketAddress(resolve(ep.host), ep.port), connectTimeoutMs)
                socket.soTimeout = readTimeoutMs
                IppHttp.writeRequest(socket.getOutputStream(), ep, IppCodec.encode(msg))
                sent = true
                val http = IppHttp.readResponse(socket.getInputStream())
                if (http.status != 200) throw IppUnavailable("Drukarka odpowiedziała HTTP ${http.status}")
                IppCodec.decode(http.body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IppUnavailable) {
                throw e
            } catch (e: IppException) {
                throw IppUnavailable(e.message ?: "Błąd protokołu IPP", afterSend = sent)
            } catch (e: IOException) {
                throw IppUnavailable("Brak połączenia z drukarką (${e.message ?: e.javaClass.simpleName})", afterSend = sent)
            } finally {
                runCatching { socket.close() }
            }
        }
        try {
            work.await()
        } catch (e: CancellationException) {
            runCatching { socket.close() } // odblokowuje wątek IO
            throw e
        }
    }
}
