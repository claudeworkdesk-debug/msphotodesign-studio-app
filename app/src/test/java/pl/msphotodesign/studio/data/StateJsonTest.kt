package pl.msphotodesign.studio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.msphotodesign.studio.ops.EventStats

class StateJsonTest {
    @Test
    fun roundTrip() {
        val look = LookParams("lr_1", "Mój", exposure = 0.3f, curve = listOf(0f, 0f, 255f, 255f), hsl = List(24) { 0.1f })
        val st = PersistedState(
            photoMeta = mapOf("a.jpg" to PhotoMeta(PhotoStatus.WYDRUKOWANO, 4, false, "Panna Młoda"), "b.jpg" to PhotoMeta(rejected = true)),
            style = EditStyle(BwPreset.COLOR_WEDDING, 0.4f, 0.15f, 0.3f, 0.05f, 0.1f, 0.2f, look, 0.7f),
            geometries = mapOf("a.jpg" to Geometry(3, 0.25f, -0.5f)),
            queue = listOf(PrintJobItem("j1", "a.jpg", "a.jpg", 2, PrintState.SENDING, 0.7f, true, "x")),
            stats = mapOf("Wesele" to EventStats(5, 7, 2, 1, mapOf(123L to 4)))
        )
        val back = StateJson.decode(StateJson.encode(st))!!
        assertEquals(st.photoMeta, back.photoMeta)
        assertEquals(st.geometries, back.geometries)
        assertEquals(st.queue, back.queue)
        assertEquals(st.stats, back.stats)
        assertEquals(st.style, back.style)
    }

    @Test
    fun builtInLookIsResolvedFromApp() {
        val st = PersistedState(style = EditStyle.of(BuiltInLooks.TRZCIONKA))
        assertEquals(BuiltInLooks.TRZCIONKA, StateJson.decode(StateJson.encode(st))!!.style!!.look)
    }

    @Test
    fun toleratesUnknownAndMissingFields() {
        val back = StateJson.decode("""{"version":99,"future":{"x":1},"photos":{"a.jpg":{"rating":9,"newField":true}},"style":{"preset":"NOPE"}}""")!!
        assertEquals(5, back.photoMeta["a.jpg"]!!.rating)
        assertEquals(PhotoStatus.OCZEKUJE, back.photoMeta["a.jpg"]!!.status)
        assertEquals(BwPreset.WHITE_STUDIO, back.style!!.preset)
        assertNotNull(back.queue)
    }

    @Test
    fun corruptedFileGivesNull() {
        assertNull(StateJson.decode("{ucięty"))
    }
}
