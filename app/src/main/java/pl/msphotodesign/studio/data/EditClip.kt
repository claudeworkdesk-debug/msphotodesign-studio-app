package pl.msphotodesign.studio.data

/**
 * Schowek ustawień edycji ("Kopiuj / Wklej ustawienia"): styl oraz retusz zdjęcia.
 * Obrót i przesunięcie kadru nie są kopiowane – zależą od kompozycji konkretnego zdjęcia.
 */
data class EditClip(val style: EditStyle, val smooth: Float, val straighten: Float)
