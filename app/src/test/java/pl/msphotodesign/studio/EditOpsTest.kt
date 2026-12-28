package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.data.EditClip
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.ExifInfo
import pl.msphotodesign.studio.data.Geometry
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.SourceType
import pl.msphotodesign.studio.vm.EditOps
import pl.msphotodesign.studio.vm.UiState

class EditOpsTest {

    private fun photo(id: String, st: PhotoStatus = PhotoStatus.OCZEKUJE) =
        PhotoItem(id, "/x/$id", id, SourceType.DEMO, st, ExifInfo(), 0L)

    private val base = UiState(
        photos = listOf(photo("a"), photo("b"), photo("c", PhotoStatus.WYDRUKOWANO)),
        selectedId = "a",
        styles = mapOf("a" to EditStyle.of(BwPreset.HIGH_CONTRAST)),
        geometries = mapOf("a" to Geometry(quarterTurns = 1, smooth = 0.4f, straighten = -2.5f), "b" to Geometry(panX = 0.5f))
    )

    @Test fun clipCapturesStyleAndRetouchOnly() {
        val clip = EditOps.clipOf(base)!!
        assertEquals(EditStyle.of(BwPreset.HIGH_CONTRAST), clip.style)
        assertEquals(0.4f, clip.smooth, 0f)
        assertEquals(-2.5f, clip.straighten, 0f)
        assertNull(EditOps.clipOf(base.copy(selectedId = null)))
    }

    @Test fun applyClipKeepsOwnCropAndUpdatesStatuses() {
        val clip = EditOps.clipOf(base)!!
        val s = EditOps.applyClip(base, setOf("b", "c", "nieistnieje"), clip)
        assertEquals(clip.style, s.styleFor("b"))
        assertEquals(Geometry(panX = 0.5f, smooth = 0.4f, straighten = -2.5f), s.geometries["b"])
        assertNull(s.styles["nieistnieje"])
        assertEquals(PhotoStatus.GOTOWE, s.photos.first { it.id == "b" }.status)
        assertEquals(PhotoStatus.WYDRUKOWANO, s.photos.first { it.id == "c" }.status) // wydrukowane zostaje
        assertEquals(PhotoStatus.OCZEKUJE, s.photos.first { it.id == "a" }.status)
    }

    @Test fun applyStyleToAllSetsDefaultForNewPhotos() {
        val st = EditStyle.of(BwPreset.RETRO)
        val s = EditOps.applyStyle(base, base.photos.map { it.id }.toSet(), st, asDefault = true)
        assertEquals(st, s.defaultStyle)
        assertEquals(st, s.styleFor("a"))
        assertEquals(st, s.styleFor("c"))
        assertNotNull(s.styles["b"])
        assertEquals(PhotoStatus.GOTOWE, s.photos.first { it.id == "a" }.status)
    }

    @Test fun emptySelectionChangesNothing() {
        assertEquals(base, EditOps.applyStyle(base, emptySet(), EditStyle.of(BwPreset.RETRO)))
        assertEquals(base, EditOps.applyClip(base, emptySet(), EditClip(EditStyle(), 0f, 0f)))
    }
}
