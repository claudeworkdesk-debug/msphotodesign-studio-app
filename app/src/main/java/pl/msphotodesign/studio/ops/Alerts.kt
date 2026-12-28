package pl.msphotodesign.studio.ops

enum class BatteryTier { OK, LOW, CRITICAL }

/** Progi ostrzeżeń baterii: ≤20% (niski) i ≤10% (krytyczny). Ładowanie wyłącza ostrzeżenie. */
object BatteryPolicy {
    fun tier(level: Int?, charging: Boolean): BatteryTier = when {
        level == null || charging -> BatteryTier.OK
        level <= 10 -> BatteryTier.CRITICAL
        level <= 20 -> BatteryTier.LOW
        else -> BatteryTier.OK
    }

    /** Poziom z histerezą: wyjście z ostrzeżenia dopiero od 25%, żeby wahania 20/21% nie powtarzały komunikatu. */
    fun settle(prev: BatteryTier, level: Int?, charging: Boolean): BatteryTier {
        val raw = tier(level, charging)
        return if (raw == BatteryTier.OK && prev != BatteryTier.OK && !charging && level != null && level < 25) prev else raw
    }

    /** Powiadamiamy (snackbar) tylko przy pogorszeniu poziomu – bez spamu przy każdej zmianie procentu. */
    fun shouldNotify(prev: BatteryTier, now: BatteryTier) = now > prev
}

data class BatteryInfo(val level: Int? = null, val charging: Boolean = false)

data class Alert(val key: String, val text: String, val critical: Boolean)

/** Baner(y) ostrzeżeń widoczne dopóki problem trwa; klucz zawiera poziom, więc nowy, gorszy poziom pojawia się ponownie. */
object AlertBuilder {
    fun build(tablet: BatteryInfo, cameraBattery: Int?, paper: PaperState): List<Alert> = buildList {
        when (BatteryPolicy.tier(tablet.level, tablet.charging)) {
            BatteryTier.CRITICAL -> add(Alert("tablet:CRITICAL", "Bateria tabletu ${tablet.level}% – podłącz zasilanie natychmiast", true))
            BatteryTier.LOW -> add(Alert("tablet:LOW", "Bateria tabletu ${tablet.level}% – podłącz zasilanie", false))
            BatteryTier.OK -> {}
        }
        when (BatteryPolicy.tier(cameraBattery, false)) {
            BatteryTier.CRITICAL -> add(Alert("camera:CRITICAL", "Bateria aparatu $cameraBattery% – wymień akumulator", true))
            BatteryTier.LOW -> add(Alert("camera:LOW", "Bateria aparatu $cameraBattery% – przygotuj zapasowy akumulator", false))
            BatteryTier.OK -> {}
        }
        when (paper.level) {
            PaperLevel.EMPTY -> add(Alert("paper:EMPTY", "Kaseta pusta – wydruk zablokowany, wymień kasetę", true))
            PaperLevel.LOW -> add(Alert("paper:LOW", "Zostało ${paper.remaining} odbitek w kasecie", false))
            PaperLevel.OK -> {}
        }
    }
}
