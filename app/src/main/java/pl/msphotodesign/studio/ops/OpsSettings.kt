package pl.msphotodesign.studio.ops

import android.content.SharedPreferences

enum class PrintMode(val label: String) {
    SYSTEM("Okno systemowe"),
    IPP("Bezpośrednio (IPP) – eksperymentalne")
}

/** Ustawienia operacyjne (ekran, kiosk, tryb druku, kaseta, kopia zapasowa) zapisywane w SharedPreferences. */
data class OpsSettings(
    val keepScreenOn: Boolean = true,
    val kiosk: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val printMode: PrintMode = PrintMode.SYSTEM,
    /** Adres drukarki IPP: "192.168.1.50" lub "192.168.1.50:631/ipp/print". */
    val ippAddress: String = "",
    val autoBackup: Boolean = false,
    val backupUri: String? = null
) {
    val hasPin: Boolean get() = pinHash != null

    fun save(p: SharedPreferences) {
        p.edit().putBoolean("keepScreenOn", keepScreenOn).putBoolean("kiosk", kiosk)
            .putString("pinHash", pinHash).putString("pinSalt", pinSalt)
            .putString("printMode", printMode.name).putString("ippAddress", ippAddress)
            .putBoolean("autoBackup", autoBackup).putString("backupUri", backupUri).apply()
    }

    companion object {
        fun load(p: SharedPreferences) = OpsSettings(
            keepScreenOn = p.getBoolean("keepScreenOn", true),
            kiosk = p.getBoolean("kiosk", false),
            pinHash = p.getString("pinHash", null),
            pinSalt = p.getString("pinSalt", null),
            printMode = runCatching { PrintMode.valueOf(p.getString("printMode", "SYSTEM")!!) }.getOrDefault(PrintMode.SYSTEM),
            ippAddress = p.getString("ippAddress", "") ?: "",
            autoBackup = p.getBoolean("autoBackup", false),
            backupUri = p.getString("backupUri", null)
        )
    }
}
