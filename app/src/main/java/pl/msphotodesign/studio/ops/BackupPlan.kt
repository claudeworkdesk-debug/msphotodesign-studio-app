package pl.msphotodesign.studio.ops

/** Logika decyzji kopii zapasowej (czysta, testowalna na JVM). */
object BackupPlan {
    data class LocalMeta(val name: String, val size: Long, val mtime: Long) {
        val signature: String get() = "$size:$mtime"
    }

    /**
     * Kopiujemy, gdy: pliku nie ma na nośniku, rozmiar się różni, albo lokalny plik zmienił się
     * względem zapisu w manifeście (rozmiar+mtime). Mtime zdalny jest niewiarygodny w SAF, więc
     * kontrolujemy go przez lokalny manifest.
     */
    fun shouldCopy(local: LocalMeta, remoteSize: Long?, manifestSignature: String?): Boolean = when {
        remoteSize == null -> true
        remoteSize != local.size -> true
        manifestSignature != null && manifestSignature != local.signature -> true
        else -> false
    }

    fun manifestKey(tree: String, event: String, group: String, name: String) = "$tree|$event/$group/$name"

    /** Bezpieczna nazwa podfolderu (wydarzenie) – zgodna z ImageIO.saveToGallery. */
    fun folderName(event: String, fallback: String): String =
        event.ifBlank { fallback }.replace(Regex("[^A-Za-z0-9ĄąĆćĘęŁłŃńÓóŚśŹźŻż _.-]"), "_")
}

data class BackupStatus(
    val running: Boolean = false,
    val total: Int = 0,
    val copied: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val lastError: String? = null,
    val finishedAt: Long? = null
) {
    val processed: Int get() = copied + skipped + failed
    val progress: Float get() = if (total <= 0) 0f else (processed.toFloat() / total).coerceIn(0f, 1f)
}
