package pl.msphotodesign.studio.data

import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** Preset użytkownika: zapisany styl (preset bazowy + suwaki + ewentualnie look Lightroom). */
data class UserPreset(val id: String, val name: String, val style: EditStyle)

/**
 * Serializacja presetów użytkownika do tekstu `java.util.Properties` (bez zależności od Androida,
 * testowalna na JVM). Look Lightroom jest zapisywany w całości, więc preset nie zależy od listy looków.
 */
object UserPresetCodec {

    private fun List<Float>.join() = joinToString(",")
    private fun String?.floats(): List<Float>? =
        this?.takeIf { it.isNotBlank() }?.split(',')?.map { it.toFloat() }

    fun encode(p: UserPreset): String {
        val s = p.style
        val pr = Properties()
        pr["id"] = p.id
        pr["name"] = p.name
        pr["preset"] = s.preset.name
        pr["glow"] = s.glow.toString()
        pr["contrast"] = s.contrast.toString()
        pr["whites"] = s.whites.toString()
        pr["shadows"] = s.shadows.toString()
        pr["saturation"] = s.saturation.toString()
        pr["temperature"] = s.temperature.toString()
        pr["strength"] = s.strength.toString()
        s.look?.let { l ->
            pr["look.id"] = l.id
            pr["look.name"] = l.name
            pr["look.exposure"] = l.exposure.toString()
            pr["look.contrast"] = l.contrast.toString()
            pr["look.highlights"] = l.highlights.toString()
            pr["look.shadows"] = l.shadows.toString()
            pr["look.whites"] = l.whites.toString()
            pr["look.blacks"] = l.blacks.toString()
            pr["look.saturation"] = l.saturation.toString()
            pr["look.vibrance"] = l.vibrance.toString()
            pr["look.temperature"] = l.temperature.toString()
            pr["look.tint"] = l.tint.toString()
            pr["look.gray"] = l.gray.toString()
            pr["look.builtIn"] = l.builtIn.toString()
            l.curve?.let { pr["look.curve"] = it.join() }
            l.grade?.let { pr["look.grade"] = it.join() }
            l.hsl?.let { pr["look.hsl"] = it.join() }
        }
        return StringWriter().also { pr.store(it, null) }.toString()
    }

    fun decode(text: String): UserPreset? = try {
        val pr = Properties().apply { load(StringReader(text)) }
        fun f(k: String, d: Float = 0f) = pr.getProperty(k)?.toFloat() ?: d
        val look = pr.getProperty("look.id")?.let { id ->
            LookParams(
                id = id, name = pr.getProperty("look.name") ?: id,
                exposure = f("look.exposure"), contrast = f("look.contrast"), highlights = f("look.highlights"),
                shadows = f("look.shadows"), whites = f("look.whites"), blacks = f("look.blacks"),
                saturation = f("look.saturation"), vibrance = f("look.vibrance"),
                temperature = f("look.temperature"), tint = f("look.tint"),
                gray = pr.getProperty("look.gray") == "true",
                curve = pr.getProperty("look.curve").floats(),
                grade = pr.getProperty("look.grade").floats(),
                hsl = pr.getProperty("look.hsl").floats(),
                builtIn = pr.getProperty("look.builtIn") == "true"
            )
        }
        UserPreset(
            id = pr.getProperty("id")!!, name = pr.getProperty("name")!!,
            style = EditStyle(
                preset = BwPreset.valueOf(pr.getProperty("preset")),
                glow = f("glow"), contrast = f("contrast"), whites = f("whites"), shadows = f("shadows"),
                saturation = f("saturation"), temperature = f("temperature"), look = look, strength = f("strength", 1f)
            )
        )
    } catch (_: Exception) {
        null
    }
}
