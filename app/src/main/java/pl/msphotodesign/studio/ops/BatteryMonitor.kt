package pl.msphotodesign.studio.ops

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Nasłuch ACTION_BATTERY_CHANGED (sticky) – stan baterii tabletu. */
class BatteryMonitor(private val ctx: Context, private val onChange: (BatteryInfo) -> Unit) {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = publish(i)
    }

    fun start() {
        val sticky = ctx.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.let(::publish)
    }

    fun stop() { runCatching { ctx.unregisterReceiver(receiver) } }

    private fun publish(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        onChange(BatteryInfo(if (level < 0 || scale <= 0) null else level * 100 / scale, charging))
    }
}
