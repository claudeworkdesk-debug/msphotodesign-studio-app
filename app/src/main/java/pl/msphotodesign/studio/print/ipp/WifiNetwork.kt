package pl.msphotodesign.studio.print.ipp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/** Sieć Wi-Fi do wiązania gniazd (jak w importer/Ptp.kt) – sieć drukarki bywa bez Internetu. */
object WifiNetwork {
    fun find(ctx: Context): Network? {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    fun client(ctx: Context): IppClient {
        val net = find(ctx)
        return IppClient(
            socketFactory = { net?.socketFactory?.createSocket() ?: java.net.Socket() },
            resolve = { host -> net?.getByName(host) ?: java.net.InetAddress.getByName(host) }
        )
    }
}
