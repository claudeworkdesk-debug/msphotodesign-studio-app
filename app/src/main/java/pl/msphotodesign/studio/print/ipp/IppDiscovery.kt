package pl.msphotodesign.studio.print.ipp

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class DiscoveredPrinter(val name: String, val host: String, val port: Int, val path: String) {
    /** Tekst do pola adresu IPP. */
    val address: String get() = "$host:$port$path"
}

/** Wykrywanie drukarek IPP przez mDNS (NsdManager, _ipp._tcp). Nie wymaga dodatkowych uprawnień. */
object IppDiscovery {
    @Suppress("DEPRECATION")
    fun discover(ctx: Context): Flow<DiscoveredPrinter> = callbackFlow {
        val nsd = ctx.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        val pending = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        // NsdManager pozwala na jedno rozwiązywanie naraz – robimy je kolejno
        val resolver = launch {
            for (svc in pending) {
                val done = Channel<Unit>(1)
                nsd.resolveService(svc, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { done.trySend(Unit) }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress
                        if (host != null) {
                            val rp = info.attributes["rp"]?.toString(Charsets.UTF_8)?.trim('/')?.takeIf { it.isNotEmpty() }
                            trySend(DiscoveredPrinter(info.serviceName, host, info.port.takeIf { it > 0 } ?: 631, "/" + (rp ?: "ipp/print")))
                        }
                        done.trySend(Unit)
                    }
                })
                withTimeoutOrNull(5000) { done.receive() }
            }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(info: NsdServiceInfo) { pending.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        nsd.discoverServices("_ipp._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose {
            runCatching { nsd.stopServiceDiscovery(listener) }
            pending.close()
            resolver.cancel()
        }
    }
}
