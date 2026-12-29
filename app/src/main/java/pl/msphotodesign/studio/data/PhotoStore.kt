package pl.msphotodesign.studio.data

import org.json.JSONArray
import org.json.JSONObject
import pl.msphotodesign.studio.ops.EventStats
import java.io.File

/** Trwałe metadane zdjęcia (reszta – ścieżka, EXIF – wynika z pliku w katalogu kolejki). */
data class PhotoMeta(
    val status: PhotoStatus = PhotoStatus.OCZEKUJE,
    val rating: Int = 0,
    val rejected: Boolean = false,
    val tag: String = "",
    val marked: Boolean = false
)

/** Migawka stanu zapisywana na dysku. Pola opcjonalne – brak w pliku = wartość domyślna. */
data class PersistedState(
    val photoMeta: Map<String, PhotoMeta> = emptyMap(),
    /** Styl domyślny (dziedziczą go zdjęcia bez własnego stylu). */
    val style: EditStyle? = null,
    /** Style ustawione indywidualnie dla zdjęć. */
    val styles: Map<String, EditStyle> = emptyMap(),
    val geometries: Map<String, Geometry> = emptyMap(),
    val queue: List<PrintJobItem> = emptyList(),
    val stats: Map<String, EventStats> = emptyMap()
)

/**
 * Wersjonowany JSON stanu aplikacji. Nieznane pola są ignorowane, a brakujące dostają wartości
 * domyślne, więc nowsze wersje formatu można dokładać bez psucia starych plików.
 */
object StateJson {
    const val VERSION = 1

    fun encode(s: PersistedState): String = JSONObject().apply {
        put("version", VERSION)
        put("photos", JSONObject().also { o ->
            s.photoMeta.forEach { (id, m) ->
                o.put(id, JSONObject().put("status", m.status.name).put("rating", m.rating).put("rejected", m.rejected).put("tag", m.tag).put("marked", m.marked))
            }
        })
        s.style?.let { put("style", styleToJson(it)) }
        put("styles", JSONObject().also { o -> s.styles.forEach { (id, st) -> o.put(id, styleToJson(st)) } })
        put("geometries", JSONObject().also { o ->
            s.geometries.forEach { (id, g) ->
                o.put(id, JSONObject().put("turns", g.quarterTurns).put("panX", g.panX.toDouble()).put("panY", g.panY.toDouble())
                    .put("straighten", g.straighten.toDouble()).put("smooth", g.smooth.toDouble()))
            }
        })
        put("queue", JSONArray().also { a -> s.queue.forEach { a.put(jobToJson(it)) } })
        put("stats", JSONObject().also { o -> s.stats.forEach { (k, v) -> o.put(k, statsToJson(v)) } })
    }.toString()

    fun decode(text: String): PersistedState? = try {
        val o = JSONObject(text)
        PersistedState(
            photoMeta = o.optJSONObject("photos").entries { k, v ->
                k to PhotoMeta(
                    status = enumOr(v.optString("status"), PhotoStatus.OCZEKUJE),
                    rating = v.optInt("rating", 0).coerceIn(0, 5),
                    rejected = v.optBoolean("rejected", false),
                    tag = v.optString("tag", ""),
                    marked = v.optBoolean("marked", false)
                )
            },
            style = o.optJSONObject("style")?.let(::styleFromJson),
            styles = o.optJSONObject("styles").entries { k, v -> k to styleFromJson(v) },
            geometries = o.optJSONObject("geometries").entries { k, v ->
                k to Geometry(
                    v.optInt("turns", 0).mod(4), v.optDouble("panX", 0.0).toFloat(), v.optDouble("panY", 0.0).toFloat(),
                    v.optDouble("straighten", 0.0).toFloat().coerceIn(-10f, 10f), v.optDouble("smooth", 0.0).toFloat().coerceIn(0f, 1f)
                )
            },
            queue = o.optJSONArray("queue")?.let { a -> (0 until a.length()).mapNotNull { runCatching { jobFromJson(a.getJSONObject(it)) }.getOrNull() } } ?: emptyList(),
            stats = o.optJSONObject("stats").entries { k, v -> k to statsFromJson(v) }
        )
    } catch (_: Exception) {
        null
    }

    /** Zapis atomowy: plik tymczasowy + rename, żeby awaria w trakcie nie zostawiła uciętego JSON-a. */
    fun write(file: File, s: PersistedState) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(encode(s))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun read(file: File): PersistedState? = runCatching { decode(file.readText()) }.getOrNull()

    // ── pomocnicze ──

    private inline fun <T> JSONObject?.entries(f: (String, JSONObject) -> Pair<String, T>): Map<String, T> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, T>()
        keys().forEach { k -> optJSONObject(k)?.let { v -> val (key, value) = f(k, v); out[key] = value } }
        return out
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
        runCatching { enumValueOf<E>(name) }.getOrDefault(default)

    private fun floats(a: JSONArray?): List<Float>? = a?.let { arr -> (0 until arr.length()).map { arr.getDouble(it).toFloat() } }
    private fun JSONObject.putFloats(key: String, l: List<Float>?) { if (l != null) put(key, JSONArray().also { a -> l.forEach { a.put(it.toDouble()) } }) }

    private fun jobToJson(j: PrintJobItem) = JSONObject().put("id", j.id).put("photoId", j.photoId).put("photoName", j.photoName)
        .put("copies", j.copies).put("state", j.state.name).put("progress", j.progress.toDouble())
        .put("saveToDisk", j.saveToDisk).put("note", j.note)

    private fun jobFromJson(o: JSONObject) = PrintJobItem(
        id = o.getString("id"), photoId = o.getString("photoId"), photoName = o.optString("photoName", ""),
        copies = o.optInt("copies", 1).coerceIn(1, 20), state = enumOr(o.optString("state"), PrintState.FAILED),
        progress = o.optDouble("progress", 0.0).toFloat(), saveToDisk = o.optBoolean("saveToDisk", false), note = o.optString("note", "")
    )

    private fun statsToJson(s: EventStats) = JSONObject().put("imported", s.imported).put("printed", s.printed)
        .put("exports", s.exports).put("failed", s.failed)
        .put("byHour", JSONObject().also { o -> s.printsByHour.forEach { (h, n) -> o.put(h.toString(), n) } })

    private fun statsFromJson(o: JSONObject): EventStats {
        val byHour = HashMap<Long, Int>()
        o.optJSONObject("byHour")?.let { h -> h.keys().forEach { k -> k.toLongOrNull()?.let { byHour[it] = h.optInt(k, 0) } } }
        return EventStats(o.optInt("imported"), o.optInt("printed"), o.optInt("exports"), o.optInt("failed"), byHour)
    }

    private fun styleToJson(s: EditStyle) = JSONObject().put("preset", s.preset.name).put("glow", s.glow.toDouble())
        .put("contrast", s.contrast.toDouble()).put("whites", s.whites.toDouble()).put("shadows", s.shadows.toDouble())
        .put("saturation", s.saturation.toDouble()).put("temperature", s.temperature.toDouble())
        .put("strength", s.strength.toDouble()).also { o -> s.look?.let { o.put("look", lookToJson(it)) } }

    private fun styleFromJson(o: JSONObject): EditStyle {
        val d = EditStyle()
        return EditStyle(
            preset = enumOr(o.optString("preset"), d.preset),
            glow = o.optDouble("glow", d.glow.toDouble()).toFloat(),
            contrast = o.optDouble("contrast", d.contrast.toDouble()).toFloat(),
            whites = o.optDouble("whites", d.whites.toDouble()).toFloat(),
            shadows = o.optDouble("shadows", d.shadows.toDouble()).toFloat(),
            saturation = o.optDouble("saturation", 0.0).toFloat(),
            temperature = o.optDouble("temperature", 0.0).toFloat(),
            look = o.optJSONObject("look")?.let(::lookFromJson),
            strength = o.optDouble("strength", 1.0).toFloat()
        )
    }

    private fun lookToJson(l: LookParams) = JSONObject().put("id", l.id).put("name", l.name)
        .put("exposure", l.exposure.toDouble()).put("contrast", l.contrast.toDouble()).put("highlights", l.highlights.toDouble())
        .put("shadows", l.shadows.toDouble()).put("whites", l.whites.toDouble()).put("blacks", l.blacks.toDouble())
        .put("saturation", l.saturation.toDouble()).put("vibrance", l.vibrance.toDouble())
        .put("temperature", l.temperature.toDouble()).put("tint", l.tint.toDouble())
        .put("gray", l.gray).put("builtIn", l.builtIn)
        .also { it.putFloats("curve", l.curve); it.putFloats("grade", l.grade); it.putFloats("hsl", l.hsl) }

    private fun lookFromJson(o: JSONObject): LookParams? {
        val id = o.optString("id", "")
        if (id.isEmpty()) return null
        // wbudowane presety zawsze z aktualnej definicji w aplikacji
        BuiltInLooks.all.firstOrNull { it.id == id }?.let { return it }
        fun f(k: String) = o.optDouble(k, 0.0).toFloat()
        return LookParams(
            id = id, name = o.optString("name", id), exposure = f("exposure"), contrast = f("contrast"),
            highlights = f("highlights"), shadows = f("shadows"), whites = f("whites"), blacks = f("blacks"),
            saturation = f("saturation"), vibrance = f("vibrance"), temperature = f("temperature"), tint = f("tint"),
            gray = o.optBoolean("gray", false), curve = floats(o.optJSONArray("curve")),
            grade = floats(o.optJSONArray("grade")), hsl = floats(o.optJSONArray("hsl")),
            builtIn = o.optBoolean("builtIn", false)
        )
    }
}
