package pl.msphotodesign.studio.print.ipp

import java.io.ByteArrayOutputStream

/** Tagi IPP/1.1 (RFC 8010). */
object IppTag {
    const val OPERATION = 0x01
    const val JOB = 0x02
    const val END = 0x03
    const val PRINTER = 0x04
    const val UNSUPPORTED = 0x05

    const val INTEGER = 0x21
    const val BOOLEAN = 0x22
    const val ENUM = 0x23
    const val BEG_COLLECTION = 0x34
    const val END_COLLECTION = 0x37
    const val TEXT = 0x41
    const val NAME = 0x42
    const val KEYWORD = 0x44
    const val URI = 0x45
    const val CHARSET = 0x47
    const val NATURAL_LANGUAGE = 0x48
    const val MIME_TYPE = 0x49
}

object IppOp {
    const val PRINT_JOB = 0x0002
    const val CANCEL_JOB = 0x0008
    const val GET_JOB_ATTRIBUTES = 0x0009
    const val GET_PRINTER_ATTRIBUTES = 0x000B
}

class IppException(message: String) : Exception(message)

class IppValue(val tag: Int, val bytes: ByteArray) {
    fun asInt(): Int? =
        if ((tag == IppTag.INTEGER || tag == IppTag.ENUM) && bytes.size == 4)
            ((bytes[0].toInt() and 0xFF) shl 24) or ((bytes[1].toInt() and 0xFF) shl 16) or ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
        else null

    fun asBool(): Boolean? = if (tag == IppTag.BOOLEAN && bytes.size == 1) bytes[0].toInt() != 0 else null
    fun asString(): String = bytes.toString(Charsets.UTF_8)

    companion object {
        fun int(v: Int) = IppValue(IppTag.INTEGER, int32(v))
        fun enum(v: Int) = IppValue(IppTag.ENUM, int32(v))
        fun bool(v: Boolean) = IppValue(IppTag.BOOLEAN, byteArrayOf(if (v) 1 else 0))
        fun str(tag: Int, s: String) = IppValue(tag, s.toByteArray(Charsets.UTF_8))
        fun keyword(s: String) = str(IppTag.KEYWORD, s)
        internal fun int32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    }
}

class IppAttribute(val name: String, val values: List<IppValue>) {
    constructor(name: String, value: IppValue) : this(name, listOf(value))

    fun ints(): List<Int> = values.mapNotNull { it.asInt() }
    fun strings(): List<String> = values.filter { it.tag != IppTag.BEG_COLLECTION }.map { it.asString() }
}

class IppGroup(val tag: Int, val attributes: List<IppAttribute>)

/** Wiadomość IPP: żądanie (code = operacja) lub odpowiedź (code = status), opcjonalnie z danymi dokumentu po tagu end. */
class IppMessage(
    val code: Int,
    val requestId: Int,
    val groups: List<IppGroup>,
    val data: ByteArray = ByteArray(0),
    val version: Int = 0x0101
) {
    val isSuccess: Boolean get() = code < 0x0100

    fun attr(name: String, groupTag: Int? = null): IppAttribute? =
        groups.asSequence().filter { groupTag == null || it.tag == groupTag }
            .flatMap { it.attributes.asSequence() }.firstOrNull { it.name == name }

    fun ints(name: String) = attr(name)?.ints() ?: emptyList()
    fun strings(name: String) = attr(name)?.strings() ?: emptyList()
    fun int(name: String) = ints(name).firstOrNull()
}

object IppCodec {

    fun encode(m: IppMessage): ByteArray {
        val out = ByteArrayOutputStream()
        fun u8(v: Int) = out.write(v and 0xFF)
        fun u16(v: Int) { u8(v ushr 8); u8(v) }
        u16(m.version); u16(m.code)
        out.write(IppValue.int32(m.requestId))
        for (g in m.groups) {
            u8(g.tag)
            for (a in g.attributes) {
                a.values.forEachIndexed { i, v ->
                    u8(v.tag)
                    if (i == 0) {
                        val n = a.name.toByteArray(Charsets.UTF_8)
                        u16(n.size); out.write(n)
                    } else u16(0) // kolejne wartości tego samego atrybutu mają pustą nazwę
                    u16(v.bytes.size); out.write(v.bytes)
                }
            }
        }
        u8(IppTag.END)
        out.write(m.data)
        return out.toByteArray()
    }

    fun decode(b: ByteArray): IppMessage {
        var p = 0
        fun need(n: Int) { if (p + n > b.size) throw IppException("Uciętą odpowiedź IPP") }
        fun u8(): Int { need(1); return b[p++].toInt() and 0xFF }
        fun u16(): Int { val h = u8(); return (h shl 8) or u8() }
        fun bytes(n: Int): ByteArray { need(n); return b.copyOfRange(p, p + n).also { p += n } }

        val version = u16()
        val code = u16()
        need(4)
        val requestId = (u16() shl 16) or u16()

        val groups = ArrayList<IppGroup>()
        var gTag = -1
        var attrs = ArrayList<IppAttribute>()
        var curName: String? = null
        var curValues = ArrayList<IppValue>()
        var depth = 0 // zagnieżdżenie kolekcji – ich zawartość pomijamy

        fun flushAttr() { curName?.let { attrs.add(IppAttribute(it, curValues)) }; curName = null; curValues = ArrayList() }
        fun flushGroup() { flushAttr(); if (gTag >= 0) groups.add(IppGroup(gTag, attrs)); attrs = ArrayList() }

        var data = ByteArray(0)
        while (true) {
            val tag = u8()
            if (tag == IppTag.END) { flushGroup(); data = b.copyOfRange(p, b.size); break }
            if (tag <= 0x0F) { flushGroup(); gTag = tag; continue }
            val name = bytes(u16()).toString(Charsets.UTF_8)
            val value = bytes(u16())
            when {
                tag == IppTag.BEG_COLLECTION -> {
                    if (depth == 0) {
                        if (name.isNotEmpty()) { flushAttr(); curName = name }
                        curValues.add(IppValue(tag, ByteArray(0)))
                    }
                    depth++
                }
                tag == IppTag.END_COLLECTION -> depth = (depth - 1).coerceAtLeast(0)
                depth > 0 -> {}
                name.isNotEmpty() -> { flushAttr(); curName = name; curValues.add(IppValue(tag, value)) }
                else -> curValues.add(IppValue(tag, value))
            }
        }
        return IppMessage(code, requestId, groups, data, version)
    }
}

/** Budowanie żądań IPP. Kolejność atrybutów operacji: charset, język, printer-uri (wymagane przez RFC 8011). */
object IppRequests {
    private fun operation(printerUri: String, vararg extra: IppAttribute) = IppGroup(
        IppTag.OPERATION,
        listOf(
            IppAttribute("attributes-charset", IppValue.str(IppTag.CHARSET, "utf-8")),
            IppAttribute("attributes-natural-language", IppValue.str(IppTag.NATURAL_LANGUAGE, "en")),
            IppAttribute("printer-uri", IppValue.str(IppTag.URI, printerUri))
        ) + extra
    )

    val PRINTER_ATTRIBUTES = listOf(
        "printer-state", "printer-state-reasons", "printer-state-message", "printer-is-accepting-jobs",
        "printer-make-and-model", "marker-names", "marker-levels", "marker-types",
        "media-ready", "media-supported", "document-format-supported", "queued-job-count"
    )

    val JOB_ATTRIBUTES = listOf("job-state", "job-state-reasons", "job-media-sheets-completed", "job-impressions-completed")

    private fun requested(l: List<String>) = IppAttribute("requested-attributes", l.map { IppValue.keyword(it) })

    fun getPrinterAttributes(requestId: Int, printerUri: String) =
        IppMessage(IppOp.GET_PRINTER_ATTRIBUTES, requestId, listOf(operation(printerUri, requested(PRINTER_ATTRIBUTES))))

    fun getJobAttributes(requestId: Int, printerUri: String, jobId: Int) = IppMessage(
        IppOp.GET_JOB_ATTRIBUTES, requestId,
        listOf(operation(printerUri, IppAttribute("job-id", IppValue.int(jobId)), requested(JOB_ATTRIBUTES)))
    )

    fun cancelJob(requestId: Int, printerUri: String, jobId: Int) = IppMessage(
        IppOp.CANCEL_JOB, requestId, listOf(operation(printerUri, IppAttribute("job-id", IppValue.int(jobId))))
    )

    /** Print-Job: dokument (JPEG) idzie po tagu końca atrybutów. [media] = null pomija atrybut (drukarka użyje domyślnego). */
    fun printJob(requestId: Int, printerUri: String, jobName: String, copies: Int, media: String?, jpeg: ByteArray): IppMessage {
        val job = buildList {
            add(IppAttribute("copies", IppValue.int(copies.coerceAtLeast(1))))
            if (media != null) add(IppAttribute("media", IppValue.keyword(media)))
        }
        return IppMessage(
            IppOp.PRINT_JOB, requestId,
            listOf(
                operation(
                    printerUri,
                    IppAttribute("requesting-user-name", IppValue.str(IppTag.NAME, "msphotodesign")),
                    IppAttribute("job-name", IppValue.str(IppTag.NAME, jobName)),
                    IppAttribute("document-format", IppValue.str(IppTag.MIME_TYPE, "image/jpeg"))
                ),
                IppGroup(IppTag.JOB, job)
            ),
            jpeg
        )
    }
}
