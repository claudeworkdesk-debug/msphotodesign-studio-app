package pl.msphotodesign.studio.print.ipp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class IppCodecTest {

    private fun u16(b: ByteArray, p: Int) = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF)
    private fun s(b: ByteArray, p: Int, n: Int) = String(b, p, n, Charsets.UTF_8)

    @Test
    fun printJobHeaderAndAttributeOrder() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val bytes = IppCodec.encode(IppRequests.printJob(7, "ipp://10.0.0.5:631/ipp/print", "foto.jpg", 2, "na_index-4x6_4x6in", jpeg))

        assertEquals(0x0101, u16(bytes, 0))            // wersja 1.1
        assertEquals(0x0002, u16(bytes, 2))            // Print-Job
        assertEquals(7, u16(bytes, 6))                 // request-id (młodsze 16 bitów)
        assertEquals(0x01, bytes[8].toInt())           // grupa operacji

        // pierwszy atrybut: charset
        var p = 9
        assertEquals(IppTag.CHARSET, bytes[p].toInt()); p++
        val n1 = u16(bytes, p); p += 2
        assertEquals("attributes-charset", s(bytes, p, n1)); p += n1
        val v1 = u16(bytes, p); p += 2
        assertEquals("utf-8", s(bytes, p, v1)); p += v1
        // drugi: język
        assertEquals(IppTag.NATURAL_LANGUAGE, bytes[p].toInt()); p++
        val n2 = u16(bytes, p); p += 2
        assertEquals("attributes-natural-language", s(bytes, p, n2)); p += n2
        p += 2 + u16(bytes, p)
        // trzeci: printer-uri
        assertEquals(IppTag.URI, bytes[p].toInt()); p++
        val n3 = u16(bytes, p); p += 2
        assertEquals("printer-uri", s(bytes, p, n3))

        // tag końca (0x03) i dane JPEG na końcu
        val end = bytes.size - jpeg.size - 1
        assertEquals(IppTag.END, bytes[end].toInt())
        assertArrayEquals(jpeg, bytes.copyOfRange(end + 1, bytes.size))
    }

    @Test
    fun printJobCarriesCopiesMediaAndFormat() {
        val msg = IppCodec.decode(IppCodec.encode(IppRequests.printJob(1, "ipp://h/ipp/print", "job", 3, "na_index-4x6_4x6in", ByteArray(4))))
        assertEquals(3, msg.attr("copies", IppTag.JOB)?.ints()?.single())
        assertEquals("na_index-4x6_4x6in", msg.strings("media").single())
        assertEquals("image/jpeg", msg.strings("document-format").single())
        assertEquals("job", msg.strings("job-name").single())
        assertEquals(4, msg.data.size)
    }

    @Test
    fun mediaOmittedWhenUnknown() {
        val msg = IppRequests.printJob(1, "ipp://h/", "j", 1, null, ByteArray(0))
        assertNull(msg.attr("media"))
    }

    @Test
    fun multiValueAttributeUsesEmptyNameForAdditionalValues() {
        val m = IppRequests.getPrinterAttributes(3, "ipp://h/ipp/print")
        val bytes = IppCodec.encode(m)
        val back = IppCodec.decode(bytes)
        assertEquals(IppRequests.PRINTER_ATTRIBUTES, back.strings("requested-attributes"))
        assertEquals(0x000B, back.code)
    }

    private fun response(build: ByteArrayOutputStream.() -> Unit): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(1, 1, 0, 0, 0, 0, 0, 5)) // 1.1, status ok, request-id 5
        o.build()
        o.write(IppTag.END)
        return o.toByteArray()
    }

    private fun ByteArrayOutputStream.attr(tag: Int, name: String, value: ByteArray) {
        write(tag); write(name.length ushr 8); write(name.length); write(name.toByteArray())
        write(value.size ushr 8); write(value.size); write(value)
    }

    @Test
    fun decodesStatusAndAttributes() {
        val bytes = response {
            write(IppTag.OPERATION)
            attr(IppTag.CHARSET, "attributes-charset", "utf-8".toByteArray())
            write(IppTag.PRINTER)
            attr(IppTag.ENUM, "printer-state", IppValue.int32(3))
            attr(IppTag.KEYWORD, "printer-state-reasons", "media-empty-error".toByteArray())
            attr(IppTag.KEYWORD, "", "marker-supply-low-warning".toByteArray())
            attr(IppTag.INTEGER, "marker-levels", IppValue.int32(40))
            attr(IppTag.BOOLEAN, "printer-is-accepting-jobs", byteArrayOf(1))
        }
        val m = IppCodec.decode(bytes)
        assertEquals(0, m.code)
        assertTrue(m.isSuccess)
        assertEquals(5, m.requestId)
        assertEquals(3, m.int("printer-state"))
        assertEquals(listOf("media-empty-error", "marker-supply-low-warning"), m.strings("printer-state-reasons"))
        assertEquals(listOf(40), m.ints("marker-levels"))
        assertEquals(true, m.attr("printer-is-accepting-jobs")?.values?.single()?.asBool())
        assertEquals(2, m.groups.size)
    }

    @Test
    fun decodeSkipsCollectionsAndKeepsFollowingAttributes() {
        val bytes = response {
            write(IppTag.PRINTER)
            attr(IppTag.BEG_COLLECTION, "media-col-ready", ByteArray(0))
            attr(0x4A, "", "media-size".toByteArray())          // memberAttrName
            attr(IppTag.BEG_COLLECTION, "", ByteArray(0))
            attr(0x4A, "", "x-dimension".toByteArray())
            attr(IppTag.INTEGER, "", IppValue.int32(10160))
            attr(IppTag.END_COLLECTION, "", ByteArray(0))
            attr(IppTag.END_COLLECTION, "", ByteArray(0))
            attr(IppTag.ENUM, "printer-state", IppValue.int32(4))
        }
        val m = IppCodec.decode(bytes)
        assertNotNull(m.attr("media-col-ready"))
        assertEquals(4, m.int("printer-state"))
        assertNull(m.attr("x-dimension"))
    }

    @Test
    fun errorStatusAndTruncation() {
        val bytes = byteArrayOf(1, 1, 0x04, 0x0A, 0, 0, 0, 1, IppTag.END.toByte())
        assertFalse(IppCodec.decode(bytes).isSuccess)
        try { IppCodec.decode(byteArrayOf(1, 1, 0)); throw AssertionError("brak wyjątku") } catch (_: IppException) {}
    }

    @Test
    fun httpChunkedAndContentLength() {
        val chunked = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nContent-Type: application/ipp\r\n\r\n3\r\nabc\r\n2\r\nde\r\n0\r\n\r\n"
        val r = IppHttp.readResponse(ByteArrayInputStream(chunked.toByteArray()))
        assertEquals(200, r.status); assertEquals("abcde", String(r.body))
        val cl = "HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\nwxyz-extra"
        val r2 = IppHttp.readResponse(ByteArrayInputStream(cl.toByteArray()))
        assertEquals("wxyz", String(r2.body))
        val bad = IppHttp.readResponse(ByteArrayInputStream("HTTP/1.1 426 Upgrade Required\r\nContent-Length: 0\r\n\r\n".toByteArray()))
        assertEquals(426, bad.status)
    }

    @Test
    fun httpRequestFormat() {
        val out = ByteArrayOutputStream()
        IppHttp.writeRequest(out, IppEndpoint("10.0.0.5", 631, "/ipp/print"), byteArrayOf(1, 2, 3))
        val text = String(out.toByteArray(), Charsets.ISO_8859_1)
        assertTrue(text.startsWith("POST /ipp/print HTTP/1.1\r\nHost: 10.0.0.5:631\r\n"))
        assertTrue(text.contains("Content-Type: application/ipp\r\n"))
        assertTrue(text.contains("Content-Length: 3\r\n"))
    }

    @Test
    fun endpointParsing() {
        assertEquals(IppEndpoint("192.168.1.50", 631, "/ipp/print"), IppEndpoint.parse("192.168.1.50"))
        assertEquals(IppEndpoint("h", 8631, "/ipp"), IppEndpoint.parse("ipp://h:8631/ipp"))
        assertEquals("ipp://192.168.1.50:631/ipp/print", IppEndpoint.parse(" 192.168.1.50 ")!!.uri)
        assertNull(IppEndpoint.parse(""))
        assertNull(IppEndpoint.parse("host:abc"))
        assertNull(IppEndpoint.parse("host:99999"))
    }
}
