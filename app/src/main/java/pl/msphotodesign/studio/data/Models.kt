package pl.msphotodesign.studio.data

import android.net.Uri

enum class PhotoStatus { OCZEKUJE, GOTOWE, WYDRUKOWANO }

enum class SourceType(val label: String, val short: String) {
    DEMO("Demo / Symulator", "Demo"),
    FOLDER("Folder obserwowany", "Folder"),
    USB("USB-C OTG (MTP / PTP)", "USB-C"),
    WIFI("Wi-Fi PTP/IP", "Wi-Fi")
}

data class ExifInfo(
    val iso: String? = null,
    val focal: String? = null,
    val aperture: String? = null,
    val shutter: String? = null,
    val model: String? = null
) {
    fun summary(): String =
        listOfNotNull(iso?.let { "ISO $it" }, focal, aperture, shutter, model).joinToString("  ·  ")
}

data class PhotoItem(
    val id: String,
    val path: String,
    val name: String,
    val source: SourceType,
    val status: PhotoStatus,
    val exif: ExifInfo,
    val addedAt: Long,
    val isRaw: Boolean = false
)

/** Presety stylu. Suwaki: glow 0..1, contrast -0.5..1, whites -0.5..1, shadows -0.5..0.5. */
enum class BwPreset(
    val label: String,
    val glow: Float,
    val contrast: Float,
    val whites: Float,
    val shadows: Float,
    val blackLift: Float = 0f,
    val warmTint: Boolean = false,
    val mono: Boolean = true
) {
    WHITE_STUDIO("★ B&W WHITE STUDIO (GLOW)", 0.85f, 0.45f, 0.20f, -0.15f),
    HIGH_CONTRAST("B&W WYSOKI KONTRAST", 0.15f, 0.85f, 0.10f, -0.30f),
    SOFT_GLOW("B&W MIĘKKI GLOW", 1.00f, 0.10f, 0.25f, 0.00f),
    RETRO("B&W RETRO", 0.30f, 0.20f, -0.10f, 0.10f, blackLift = 0.07f, warmTint = true),
    ORIGINAL("ORYGINAŁ", 0f, 0f, 0f, 0f, mono = false)
}

data class EditStyle(
    val preset: BwPreset = BwPreset.WHITE_STUDIO,
    val glow: Float = BwPreset.WHITE_STUDIO.glow,
    val contrast: Float = BwPreset.WHITE_STUDIO.contrast,
    val whites: Float = BwPreset.WHITE_STUDIO.whites,
    val shadows: Float = BwPreset.WHITE_STUDIO.shadows
) {
    companion object {
        fun of(p: BwPreset) = EditStyle(p, p.glow, p.contrast, p.whites, p.shadows)
    }
}

/** Geometria kadru dla pojedynczego zdjęcia: obrót w ćwiartkach oraz przesunięcie kadru (-1..1). */
data class Geometry(val quarterTurns: Int = 0, val panX: Float = 0f, val panY: Float = 0f)

enum class PrintState(val label: String) {
    QUEUED("W kolejce"),
    PREPARING("Przygotowanie"),
    DIALOG("Okno wydruku"),
    SENDING("Drukowanie"),
    DONE("Zakończono"),
    FAILED("Błąd"),
    CANCELED("Anulowano")
}

data class PrintJobItem(
    val id: String,
    val photoId: String,
    val photoName: String,
    val copies: Int,
    val state: PrintState,
    val progress: Float,
    val saveToDisk: Boolean = false,
    val note: String = ""
)

data class SourceState(
    val connected: Boolean = false,
    val busy: Boolean = false,
    val label: String = "Rozłączony",
    val battery: Int? = null
)

data class ImportSettings(
    val source: SourceType = SourceType.DEMO,
    val folderUri: Uri? = null,
    val wifiHost: String = "192.168.1.1",
    val eventName: String = ""
)
