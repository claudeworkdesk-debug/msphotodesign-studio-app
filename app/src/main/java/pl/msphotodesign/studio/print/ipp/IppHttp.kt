package pl.msphotodesign.studio.print.ipp

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Docelowa drukarka: host, port i ścieżka IPP (domyślnie ipp://host:631/ipp/print). */
data class IppEndpoint(val host: String, val port: Int = 631, val path: String = "/ipp/print") {
    val uri: String get() = "ipp://$host:$port$path"

    companion object {
        const val DEFAULT_PATH = "/ipp/print"

        /** Ścieżki do wypróbowania, gdy zadana nie działa (kolejność: najczęstsze na drukarkach AirPrint/Mopria). */
        val FALLBACK_PATHS = listOf("/ipp/print", "/ipp", "/")

        /** Parsuje "192.168.1.50", "192.168.1.50:631" lub "ipp://192.168.1.50:631/ipp/print". */
        fun parse(text: String): IppEndpoint? {
            var t = text.trim()
            if (t.isEmpty()) return null
            t = t.substringAfter("://")
            val hostPort = t.substringBefore('/')
            val path = t.substring(hostPort.length).ifEmpty { DEFAULT_PATH }
            val host = hostPort.substringBefore(':').trim()
            if (host.isEmpty() || host.any { it.isWhitespace() }) return null
            val port = if (hostPort.contains(':')) hostPort.substringAfter(':').toIntOrNull() ?: return null else 631
            if (port !in 1..65535) return null
            return IppEndpoint(host, port, path)
        }
    }
}

class HttpResult(val status: Int, val body: ByteArray)

/** Minimalny HTTP/1.1 POST na surowym gnieździe (omija politykę cleartext systemu, gniazdo wiąże się z siecią Wi-Fi). */
object IppHttp {

    fun writeRequest(out: OutputStream, ep: IppEndpoint, body: ByteArray) {
        val head = "POST ${ep.path} HTTP/1.1\r\nHost: ${ep.host}:${ep.port}\r\nContent-Type: application/ipp\r\n" +
            "Accept: application/ipp\r\nUser-Agent: msphotodesign-studio\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    /** Czyta odpowiedź HTTP: pomija 1xx, obsługuje Content-Length, chunked oraz odczyt do zamknięcia połączenia. */
    fun readResponse(input: InputStream): HttpResult {
        while (true) {
            val statusLine = readLine(input) ?: throw IppException("Brak odpowiedzi HTTP z drukarki")
            val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IppException("Nieprawidłowa odpowiedź HTTP: $statusLine")
            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val i = line.indexOf(':')
                if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            }
            if (status in 100..199) continue
            val body = when {
                headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> readChunked(input)
                headers["content-length"]?.toIntOrNull() != null -> readFully(input, headers["content-length"]!!.toInt())
                else -> input.readBytes()
            }
            return HttpResult(status, body)
        }
    }

    private fun readLine(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = i.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) throw IppException("Za długi nagłówek HTTP")
        }
    }

    private const val MAX_BODY = 8 * 1024 * 1024

    private fun readFully(i: InputStream, n: Int): ByteArray {
        if (n < 0 || n > MAX_BODY) throw IppException("Nieprawidłowy rozmiar odpowiedzi drukarki")
        val out = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = i.read(out, off, n - off)
            if (r < 0) throw IppException("Ucięta odpowiedź HTTP")
            off += r
        }
        return out
    }

    private fun readChunked(i: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val size = (readLine(i) ?: throw IppException("Ucięta odpowiedź chunked")).substringBefore(';').trim().toIntOrNull(16)
                ?: throw IppException("Nieprawidłowy rozmiar chunka")
            if (size == 0) {
                while (true) { val l = readLine(i); if (l.isNullOrEmpty()) break } // opcjonalne trailery
                return out.toByteArray()
            }
            out.write(readFully(i, size))
            readLine(i) // CRLF po chunku
        }
    }
}
