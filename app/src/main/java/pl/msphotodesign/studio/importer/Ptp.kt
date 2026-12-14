package pl.msphotodesign.studio.importer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.app.PendingIntent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.msphotodesign.studio.data.SourceState
import pl.msphotodesign.studio.imaging.ImageIO
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

// ───────────────────────── PTP – protokół ─────────────────────────

object Ptp {
    const val OP_GET_DEVICE_INFO = 0x1001
    const val OP_OPEN_SESSION = 0x1002
    const val OP_CLOSE_SESSION = 0x1003
    const val OP_GET_OBJECT_HANDLES = 0x1007
    const val OP_GET_OBJECT_INFO = 0x1008
    const val OP_GET_OBJECT = 0x1009
    const val OP_GET_DEVICE_PROP_VALUE = 0x1015
    const val PROP_BATTERY_LEVEL = 0x5001
    const val RC_OK = 0x2001
}

class PtpException(msg: String) : Exception(msg)

class PtpResponse(val code: Int, val params: IntArray, val data: ByteArray?)

/** Warstwa transportowa PTP (USB bulk lub PTP/IP po TCP). Tylko operacje bez fazy danych wychodzących. */
interface PtpTransport : Closeable {
    /** Wysyła operację i odbiera fazę danych (do [sink] lub do pamięci) oraz odpowiedź. */
    fun transact(op: Int, tid: Int, params: IntArray, sink: OutputStream?): PtpResponse
}

class PtpInfo(val handle: Int, val name: String, val format: Int, val size: Long)

class PtpCamera(private val t: PtpTransport) : Closeable {
    private var tid = 0

    private fun tx(op: Int, vararg p: Int, sink: OutputStream? = null): PtpResponse {
        val r = t.transact(op, ++tid, p, sink)
        if (r.code != Ptp.RC_OK) throw PtpException("PTP 0x%04X → 0x%04X".format(op, r.code))
        return r
    }

    fun open() {
        tid = 0
        t.transact(Ptp.OP_OPEN_SESSION, 0, intArrayOf(1), null) // transakcja 0 / sesja 1; błąd "SessionAlreadyOpen" ignorujemy
        tid = 0
    }

    fun deviceModel(): String? = try {
        val d = ByteBuffer.wrap(tx(Ptp.OP_GET_DEVICE_INFO).data!!).order(ByteOrder.LITTLE_ENDIAN)
        d.position(8) // StandardVersion(2) + VendorExtID(4) + VendorExtVersion(2)
        readStr(d)
        d.position(d.position() + 2) // FunctionalMode
        repeat(5) { skipArray16(d) } // ops, events, device props, capture fmts, image fmts
        readStr(d) // manufacturer
        readStr(d) // model
    } catch (_: Throwable) {
        null
    }

    fun battery(): Int? = try {
        val d = tx(Ptp.OP_GET_DEVICE_PROP_VALUE, Ptp.PROP_BATTERY_LEVEL).data
        d?.firstOrNull()?.toInt()?.and(0xFF)?.takeIf { it in 0..100 }
    } catch (_: Throwable) {
        null
    }

    fun handles(): IntArray {
        val d = ByteBuffer.wrap(tx(Ptp.OP_GET_OBJECT_HANDLES, -1, 0, 0).data ?: return IntArray(0))
            .order(ByteOrder.LITTLE_ENDIAN)
        val n = d.int
        return IntArray(n.coerceIn(0, 200_000)) { d.int }
    }

    fun info(handle: Int): PtpInfo {
        val d = ByteBuffer.wrap(tx(Ptp.OP_GET_OBJECT_INFO, handle).data!!).order(ByteOrder.LITTLE_ENDIAN)
        d.int // storage
        val fmt = d.short.toInt() and 0xFFFF
        d.short // protection
        val size = d.int.toLong() and 0xFFFFFFFFL
        d.position(d.position() + 2 + 4 * 3 + 4 * 3 + 4 + 2 + 4 + 4) // thumb fmt..seq number
        val name = readStr(d)
        return PtpInfo(handle, name, fmt, size)
    }

    fun download(handle: Int, out: OutputStream) {
        tx(Ptp.OP_GET_OBJECT, handle, sink = out)
    }

    override fun close() {
        try { t.transact(Ptp.OP_CLOSE_SESSION, ++tid, IntArray(0), null) } catch (_: Throwable) {}
        try { t.close() } catch (_: Throwable) {}
    }

    private fun skipArray16(d: ByteBuffer) {
        val n = d.int
        d.position(d.position() + n * 2)
    }

    private fun readStr(d: ByteBuffer): String {
        val n = d.get().toInt() and 0xFF
        if (n == 0) return ""
        val sb = StringBuilder()
        repeat(n) { val ch = d.short.toInt().toChar(); if (ch != '\u0000') sb.append(ch) }
        return sb.toString()
    }
}

// ───────────────────────── Transport USB ─────────────────────────

class UsbPtpTransport(
    private val conn: UsbDeviceConnection,
    private val intf: UsbInterface,
    private val epIn: UsbEndpoint,
    private val epOut: UsbEndpoint
) : PtpTransport {

    override fun transact(op: Int, tid: Int, params: IntArray, sink: OutputStream?): PtpResponse {
        val cmd = ByteBuffer.allocate(12 + 4 * params.size).order(ByteOrder.LITTLE_ENDIAN)
        cmd.putInt(cmd.capacity()).putShort(1).putShort(op.toShort()).putInt(tid)
        params.forEach { cmd.putInt(it) }
        val arr = cmd.array()
        if (conn.bulkTransfer(epOut, arr, arr.size, 5000) < 0) throw PtpException("USB: błąd zapisu")

        var data: ByteArrayOutputStream? = null
        val buf = ByteArray(16384)
        while (true) {
            var n = 0
            var tries = 0
            while (n <= 0 && tries++ < 200) n = conn.bulkTransfer(epIn, buf, buf.size, 8000)
            if (n < 12) throw PtpException("USB: brak odpowiedzi")
            val bb = ByteBuffer.wrap(buf, 0, n).order(ByteOrder.LITTLE_ENDIAN)
            val len = bb.int.toLong() and 0xFFFFFFFFL
            val type = bb.short.toInt() and 0xFFFF
            val code = bb.short.toInt() and 0xFFFF
            bb.int // tid
            if (type == 2) { // data
                val out: OutputStream = sink ?: ByteArrayOutputStream().also { data = it }
                var got = (n - 12)
                out.write(buf, 12, got)
                while (got.toLong() < len - 12) {
                    var m = 0
                    var t = 0
                    while (m <= 0 && t++ < 200) m = conn.bulkTransfer(epIn, buf, buf.size, 8000)
                    if (m < 0) throw PtpException("USB: przerwany transfer")
                    out.write(buf, 0, m)
                    got += m
                }
            } else if (type == 3) { // response
                val ps = IntArray(((n - 12) / 4).coerceAtMost(5)) { bb.int }
                return PtpResponse(code, ps, data?.toByteArray())
            }
        }
    }

    override fun close() {
        try { conn.releaseInterface(intf) } catch (_: Throwable) {}
        conn.close()
    }
}

// ───────────────────────── Transport PTP/IP ─────────────────────────

class IpPtpTransport(private val cmd: Socket, private val evt: Socket?) : PtpTransport {
    private val inp = DataInputStream(cmd.getInputStream().buffered(65536))
    private val outp = cmd.getOutputStream()

    companion object {
        fun readPacket(inp: DataInputStream): Pair<Int, ByteArray> {
            val hdr = ByteArray(8); inp.readFully(hdr)
            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            val len = bb.int
            val type = bb.int
            val body = ByteArray(len - 8); inp.readFully(body)
            return type to body
        }

        fun packet(type: Int, body: ByteArray): ByteArray {
            val bb = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(8 + body.size).putInt(type).put(body)
            return bb.array()
        }

        fun connect(host: String, port: Int, name: String, factory: (() -> Socket)): IpPtpTransport {
            val guid = ByteArray(16) { (it * 17 + 3).toByte() }
            val nameBytes = (name + "\u0000").toByteArray(Charsets.UTF_16LE)
            val initBody = ByteBuffer.allocate(16 + nameBytes.size + 4).order(ByteOrder.LITTLE_ENDIAN)
                .put(guid).put(nameBytes).putInt(0x00010000).array()
            val cmd = factory()
            cmd.connect(InetSocketAddress(host, port), 5000)
            cmd.soTimeout = 15000
            cmd.tcpNoDelay = true
            cmd.getOutputStream().apply { write(packet(1, initBody)); flush() }
            val din = DataInputStream(cmd.getInputStream())
            val (type, body) = readPacket(din)
            if (type != 2) throw PtpException("PTP/IP: aparat odrzucił połączenie (typ $type)")
            val connNo = ByteBuffer.wrap(body, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val evt = factory()
            evt.connect(InetSocketAddress(host, port), 5000)
            evt.getOutputStream().apply {
                write(packet(3, ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(connNo).array())); flush()
            }
            evt.soTimeout = 5000
            try { readPacket(DataInputStream(evt.getInputStream())) } catch (_: Throwable) {}
            return IpPtpTransport(cmd, evt)
        }
    }

    override fun transact(op: Int, tid: Int, params: IntArray, sink: OutputStream?): PtpResponse {
        val b = ByteBuffer.allocate(4 + 2 + 4 + 4 * params.size).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(1).putShort(op.toShort()).putInt(tid)
        params.forEach { b.putInt(it) }
        outp.write(packet(6, b.array())); outp.flush()

        var data: ByteArrayOutputStream? = null
        while (true) {
            val (type, body) = readPacket(inp)
            when (type) {
                9 -> {} // Start_Data
                10, 12 -> { // Data / End_Data: tid(4) + payload
                    val o: OutputStream = sink ?: (data ?: ByteArrayOutputStream().also { data = it })
                    o.write(body, 4, body.size - 4)
                }
                7 -> {
                    val bb = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
                    val code = bb.short.toInt() and 0xFFFF
                    bb.int
                    val ps = IntArray(((body.size - 6) / 4).coerceAtMost(5)) { bb.int }
                    return PtpResponse(code, ps, data?.toByteArray())
                }
                else -> if (type == 14) throw PtpException("PTP/IP: błąd operacji")
            }
        }
    }

    override fun close() {
        try { cmd.close() } catch (_: Throwable) {}
        try { evt?.close() } catch (_: Throwable) {}
    }
}

// ───────────────────────── Źródła PTP ─────────────────────────

abstract class PtpSourceBase(private val tag: String, private val modeLabel: String) : ImportSource {

    /** Otwiera sesję z aparatem; zgłasza własne stany; zwraca null, gdy się nie udało. */
    protected abstract suspend fun connect(ctx: SourceContext): PtpCamera?

    private fun state(cam: PtpCamera?, battery: Int?, busy: Boolean = false) = SourceState(
        connected = cam != null, busy = busy, label = if (cam != null) "$modeLabel • połączony" else "$modeLabel • oczekiwanie", battery = battery
    )

    private suspend fun fetchNew(ctx: SourceContext, cam: PtpCamera, handles: List<Int>) {
        val infos = handles.mapNotNull { h -> try { cam.info(h) } catch (_: Throwable) { null } }
            .filter { it.name.substringAfterLast('.', "").lowercase() in ImageIO.IMAGE_EXT }
        val jpgBases = infos.filter { !ImageIO.isRaw(it.name) }.map { it.name.substringBeforeLast('.').lowercase() }.toSet()
        for (i in infos) {
            if (ImageIO.isRaw(i.name) && i.name.substringBeforeLast('.').lowercase() in jpgBases) {
                ctx.markSeen("$tag:${i.handle}"); continue
            }
            val key = "$tag:${i.handle}"
            ctx.markSeen(key)
            val f = ctx.targetFile(i.name)
            try {
                withContext(Dispatchers.IO) { f.outputStream().use { cam.download(i.handle, it) } }
                ctx.emit(f)
            } catch (t: CancellationException) {
                f.delete(); throw t
            } catch (_: Throwable) {
                f.delete()
            }
        }
    }

    override suspend fun run(ctx: SourceContext) {
        while (currentCoroutineContext().isActive) {
            val cam = withContext(Dispatchers.IO) { connect(ctx) }
            if (cam == null) { delay(4000); continue }
            try {
                var battery = withContext(Dispatchers.IO) { cam.battery() }
                ctx.report(state(cam, battery))
                var known = withContext(Dispatchers.IO) { cam.handles().toHashSet() }
                known.forEach { ctx.markSeen("$tag:$it") }
                var tick = 0
                while (currentCoroutineContext().isActive) {
                    delay(2000)
                    val all = withContext(Dispatchers.IO) { cam.handles() }
                    val fresh = all.filter { it !in known }
                    if (fresh.isNotEmpty()) {
                        ctx.report(state(cam, battery, busy = true))
                        // krótka zwłoka – aparat kończy zapis pliku
                        delay(600)
                        fetchNew(ctx, cam, fresh)
                        known = all.toHashSet()
                    }
                    if (++tick % 15 == 0) battery = withContext(Dispatchers.IO) { cam.battery() } ?: battery
                    ctx.report(state(cam, battery))
                }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
                ctx.report(SourceState(false, false, "$modeLabel • utracono połączenie"))
            } finally {
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { cam.close() }
            }
            delay(3000)
        }
    }

    override suspend fun scanOnce(ctx: SourceContext) {
        val cam = withContext(Dispatchers.IO) { connect(ctx) } ?: return
        try {
            val battery = withContext(Dispatchers.IO) { cam.battery() }
            ctx.report(state(cam, battery, busy = true))
            val all = withContext(Dispatchers.IO) { cam.handles() }
            val todo = all.filter { !ctx.isSeen("$tag:$it") }.takeLast(MANUAL_LIMIT)
            fetchNew(ctx, cam, todo)
            ctx.report(state(cam, battery))
        } catch (t: CancellationException) {
            throw t
        } catch (_: Throwable) {
            ctx.report(SourceState(false, false, "$modeLabel • błąd importu"))
        } finally {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { cam.close() }
        }
    }
}

/** USB-C OTG: aparat w trybie importu zdjęć (klasa Still Image / PTP; zwykle widoczny także jako MTP). */
class UsbSource : PtpSourceBase("usb", "USB-C") {

    private val action = "pl.msphotodesign.studio.USB_PERMISSION"

    private suspend fun requestPermission(ctx: Context, um: UsbManager, dev: UsbDevice): Boolean {
        if (um.hasPermission(dev)) return true
        val result = CompletableDeferred<Boolean>()
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                result.complete(i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
            }
        }
        val filter = IntentFilter(action)
        androidx.core.content.ContextCompat.registerReceiver(ctx, rcv, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val pi = PendingIntent.getBroadcast(ctx, 0, Intent(action).setPackage(ctx.packageName), PendingIntent.FLAG_MUTABLE)
            um.requestPermission(dev, pi)
            return withTimeoutOrNull(60_000) { result.await() } ?: false
        } finally {
            ctx.unregisterReceiver(rcv)
        }
    }

    override suspend fun connect(ctx: SourceContext): PtpCamera? {
        val app = ctx.app
        val um = app.getSystemService(Context.USB_SERVICE) as UsbManager
        val dev = um.deviceList.values.firstOrNull { d ->
            (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE }
        }
        if (dev == null) {
            ctx.report(SourceState(false, false, "USB-C • podłącz aparat (tryb importu zdjęć)"))
            return null
        }
        ctx.report(SourceState(false, true, "USB-C • oczekiwanie na zgodę"))
        if (!requestPermission(app, um, dev)) {
            ctx.report(SourceState(false, false, "USB-C • brak zgody na dostęp"))
            return null
        }
        val intf = (0 until dev.interfaceCount).map { dev.getInterface(it) }
            .first { it.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE }
        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (e in 0 until intf.endpointCount) {
            val ep = intf.getEndpoint(e)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
            }
        }
        val conn = um.openDevice(dev)
        if (conn == null || epIn == null || epOut == null || !conn.claimInterface(intf, true)) {
            conn?.close()
            ctx.report(SourceState(false, false, "USB-C • nie można otworzyć aparatu"))
            return null
        }
        return try {
            val cam = PtpCamera(UsbPtpTransport(conn, intf, epIn, epOut))
            cam.open()
            cam
        } catch (_: Throwable) {
            conn.close()
            ctx.report(SourceState(false, false, "USB-C • aparat nie odpowiada"))
            null
        }
    }
}

/** Wi-Fi PTP/IP (port 15740). Transport zgodny ze standardem – aparat musi udostępniać PTP/IP. */
class WifiPtpSource(private val host: String) : PtpSourceBase("wifi:$host", "Wi-Fi") {
    override suspend fun connect(ctx: SourceContext): PtpCamera? {
        ctx.report(SourceState(false, true, "Wi-Fi • łączenie z $host…"))
        return try {
            val cm = ctx.app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            // Sieć aparatu zwykle nie ma Internetu – wymuszamy gniazda przez interfejs Wi-Fi.
            val wifi = cm.allNetworks.firstOrNull {
                cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            val factory: () -> Socket = { wifi?.socketFactory?.createSocket() ?: Socket() }
            val cam = PtpCamera(IpPtpTransport.connect(host, 15740, "msphotodesign-studio", factory))
            cam.open()
            cam
        } catch (t: CancellationException) {
            throw t
        } catch (e: Throwable) {
            ctx.report(SourceState(false, false, "Wi-Fi • brak połączenia z $host"))
            null
        }
    }
}
