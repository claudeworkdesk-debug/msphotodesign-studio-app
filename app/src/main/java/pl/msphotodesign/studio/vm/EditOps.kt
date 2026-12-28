package pl.msphotodesign.studio.vm

import pl.msphotodesign.studio.data.EditClip
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.Geometry
import pl.msphotodesign.studio.data.PhotoStatus

/** Czyste operacje na [UiState] dla kopiowania ustawień i edycji zbiorczej (testowalne na JVM). */
internal object EditOps {

    /** Schowek z ustawień zaznaczonego zdjęcia (null, gdy nic nie zaznaczono). */
    fun clipOf(s: UiState): EditClip? = s.selectedId?.let { EditClip(s.style, s.geometry.smooth, s.geometry.straighten) }

    /** Zdjęcia oczekujące po zmianie ustawień dostają status GOTOWE (WYDRUKOWANO zostaje). */
    fun markReady(s: UiState, ids: Set<String>): UiState = s.copy(
        photos = s.photos.map { if (it.id in ids && it.status == PhotoStatus.OCZEKUJE) it.copy(status = PhotoStatus.GOTOWE) else it }
    )

    /** Ustawia [style] wskazanym zdjęciom; [asDefault] ustawia też styl domyślny dla nowych zdjęć. */
    fun applyStyle(s: UiState, ids: Set<String>, style: EditStyle, asDefault: Boolean = false): UiState {
        val valid = s.photos.map { it.id }.filter { it in ids }.toSet()
        if (valid.isEmpty()) return s
        return markReady(
            s.copy(styles = s.styles + valid.associateWith { style }, defaultStyle = if (asDefault) style else s.defaultStyle),
            valid
        )
    }

    /** Wkleja styl i retusz ze schowka wskazanym zdjęciom (kadr/obrót każdego zdjęcia zostaje własny). */
    fun applyClip(s: UiState, ids: Set<String>, clip: EditClip): UiState {
        val valid = s.photos.map { it.id }.filter { it in ids }.toSet()
        if (valid.isEmpty()) return s
        val geos = s.geometries + valid.associateWith { (s.geometries[it] ?: Geometry()).copy(smooth = clip.smooth, straighten = clip.straighten) }
        return applyStyle(s.copy(geometries = geos), valid, clip.style)
    }
}
