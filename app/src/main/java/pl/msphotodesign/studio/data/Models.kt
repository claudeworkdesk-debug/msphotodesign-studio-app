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
    val isRaw: Boolean = false,
    /** Ocena 0 (brak) .. 5 gwiazdek, flaga odrzucenia i tag tekstowy (np. "Panna Młoda"). */
    val rating: Int = 0,
    val rejected: Boolean = false,
    val tag: String = "",
    /** Zaznaczone "do pracy" (edycja / wydruk) w kolejce importu. */
    val marked: Boolean = false
)

/** Look zaimportowany z presetu Lightroom (.xmp / .lrtemplate). Wartości znormalizowane. */
data class LookParams(
    val id: String,
    val name: String,
    val exposure: Float = 0f,      // EV
    val contrast: Float = 0f,      // -1..1
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val temperature: Float = 0f,   // -1 (chłodniej) .. 1 (cieplej)
    val tint: Float = 0f,          // -1 (zieleń) .. 1 (magenta)
    val gray: Boolean = false,
    val curve: List<Float>? = null, // x0,y0,x1,y1... w skali 0..255
    /** Tonowanie stref: przesunięcia RGB dla cieni, półtonów i świateł (9 wartości, ok. -0.1..0.1). */
    val grade: List<Float>? = null,
    /** HSL: 8 pasm (czerwony, pomarańcz, żółty, zielony, aqua, niebieski, fiolet, magenta) x [odcień, nasycenie, jasność], po 8 wartości każdego, -1..1. */
    val hsl: List<Float>? = null,
    val builtIn: Boolean = false
)

/** Presety wbudowane w aplikację. */
object BuiltInLooks {
    /**
     * "Nowy Trzcionka" – barwa wzorowana na dostarczonych zdjęciach referencyjnych (reportaż ślubny):
     * ciemna, filmowa ekspozycja, przycięte światła bez czystej bieli, ciepłe cienie i półtony,
     * neutralno-ciepłe światła, oliwkowa przyciemniona zieleń, bogate ciepłe czerwienie/pomarańcze.
     * Parametry dobrane pomiarowo (percentyle luminancji, balans RGB w strefach, odcień zieleni).
     */
    val TRZCIONKA = LookParams(
        id = "builtin_trzcionka", name = "Nowy Trzcionka", builtIn = true,
        contrast = 0.12f, highlights = -0.10f, saturation = 0.10f, vibrance = 0.10f, temperature = 0.08f,
        curve = listOf(0f, 0f, 40f, 20f, 90f, 70f, 128f, 107f, 180f, 168f, 220f, 219f, 255f, 250f),
        grade = listOf(0.010f, 0.003f, -0.006f, 0.038f, 0.010f, -0.046f, 0.026f, 0.004f, -0.026f),
        hsl = listOf(
            0f, -0.1f, 0f, -0.05f, 0f, 0f, 0f, 0f,       // odcień
            0f, 0.05f, -0.10f, 0.05f, -0.1f, 0f, 0f, 0f, // nasycenie
            0f, 0f, -0.10f, -0.90f, -0.15f, -0.1f, 0f, 0f // jasność
        )
    )
    val all = listOf(TRZCIONKA)
}

/** Presety stylu. Suwaki: glow 0..1, contrast -0.5..1, whites -0.5..1, shadows -0.5..0.5. */
enum class BwPreset(
    val label: String,
    val glow: Float,
    val contrast: Float,
    val whites: Float,
    val shadows: Float,
    val blackLift: Float = 0f,
    val warmTint: Boolean = false,
    val mono: Boolean = true,
    val color: Boolean = false,
    val saturation: Float = 0f,
    val temperature: Float = 0f
) {
    WHITE_STUDIO("★ B&W WHITE STUDIO (GLOW)", 0.85f, 0.45f, 0.20f, -0.15f),
    HIGH_CONTRAST("B&W WYSOKI KONTRAST", 0.15f, 0.85f, 0.10f, -0.30f),
    SOFT_GLOW("B&W MIĘKKI GLOW", 1.00f, 0.10f, 0.25f, 0.00f),
    RETRO("B&W RETRO", 0.30f, 0.20f, -0.10f, 0.10f, blackLift = 0.07f, warmTint = true),
    ORIGINAL("ORYGINAŁ", 0f, 0f, 0f, 0f, mono = false),
    COLOR_NATURAL("KOLOR NATURALNY", 0.15f, 0.20f, 0.10f, -0.05f, mono = false, color = true, saturation = 0.05f),
    COLOR_WEDDING("KOLOR WEDDING (JASNY)", 0.40f, 0.15f, 0.30f, 0.05f, blackLift = 0.03f, mono = false, color = true, saturation = -0.05f, temperature = 0.10f),
    COLOR_CONTRAST("KOLOR KONTRAST", 0.00f, 0.60f, 0.10f, -0.20f, mono = false, color = true, saturation = 0.20f),
    LIGHTROOM("PRESET LIGHTROOM", 0f, 0f, 0f, 0f, mono = false)
}

data class EditStyle(
    val preset: BwPreset = BwPreset.WHITE_STUDIO,
    val glow: Float = BwPreset.WHITE_STUDIO.glow,
    val contrast: Float = BwPreset.WHITE_STUDIO.contrast,
    val whites: Float = BwPreset.WHITE_STUDIO.whites,
    val shadows: Float = BwPreset.WHITE_STUDIO.shadows,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val look: LookParams? = null,
    val strength: Float = 1f
) {
    companion object {
        fun of(p: BwPreset) = EditStyle(p, p.glow, p.contrast, p.whites, p.shadows, p.saturation, p.temperature)
        fun of(look: LookParams) = EditStyle(preset = BwPreset.LIGHTROOM, look = look)
    }
}

/**
 * Geometria kadru i retusz pojedynczego zdjęcia: obrót w ćwiartkach, przesunięcie kadru (-1..1),
 * prostowanie horyzontu w stopniach (-10..10, dodatnie = zgodnie z ruchem wskazówek zegara)
 * oraz wygładzanie skóry (0..1).
 */
data class Geometry(
    val quarterTurns: Int = 0,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val straighten: Float = 0f,
    val smooth: Float = 0f
)

enum class PrintState(val label: String) {
    QUEUED("W kolejce"),
    PREPARING("Przygotowanie"),
    DIALOG("Okno wydruku"),
    SENDING("Drukowanie"),
    INTERRUPTED("Przerwano – ponów"),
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
