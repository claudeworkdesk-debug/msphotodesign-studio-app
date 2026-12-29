package pl.msphotodesign.studio.importer

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pl.msphotodesign.studio.data.ImportSettings
import pl.msphotodesign.studio.data.SourceState
import pl.msphotodesign.studio.data.SourceType
import java.io.File

/**
 * Zarządza aktywnym źródłem importu: auto-import (ciągła obserwacja) oraz import ręczny.
 * Wszystkie pobrane pliki trafiają do prywatnego katalogu kolejki aplikacji.
 */
class ImportManager(
    private val app: Context,
    private val scope: CoroutineScope,
    private val importDir: File,
    private val onState: (SourceState) -> Unit,
    private val onFile: suspend (File, SourceType) -> Unit
) {
    private val seen = HashSet<String>()
    private var job: Job? = null
    private var settings = ImportSettings()
    private var auto = true
    private var demo: DemoSource? = null

    private fun build(): ImportSource? = when (settings.source) {
        SourceType.DEMO -> demo ?: DemoSource().also { demo = it }
        SourceType.FOLDER -> settings.folderUri?.let { FolderSource(it) }
        SourceType.USB -> UsbSource()
        SourceType.WIFI -> WifiPtpSource(settings.wifiHost.trim())
    }

    private fun ctx(type: SourceType) = SourceContext(app, importDir, seen, onState) { f -> onFile(f, type) }

    /** Stosuje ustawienia i (re)startuje obserwację, jeśli auto-import jest włączony. */
    fun apply(s: ImportSettings, autoImport: Boolean) {
        job?.cancel()
        settings = s
        auto = autoImport
        val src = build()
        if (src == null) {
            onState(SourceState(false, false, "Wybierz folder do obserwacji"))
            return
        }
        if (!autoImport) {
            onState(SourceState(false, false, "${s.source.short} • auto-import wyłączony"))
            return
        }
        val c = ctx(s.source)
        job = scope.launch(Dispatchers.Default) {
            try { src.run(c) } catch (_: CancellationException) {} catch (_: Throwable) {
                onState(SourceState(false, false, "${s.source.short} • błąd źródła"))
            }
        }
    }

    /** "Odśwież / Importuj ręcznie": pobiera ostatnie nieimportowane zdjęcia. */
    fun manualImport() {
        val src = build() ?: return
        val old = job
        old?.cancel()
        val c = ctx(settings.source)
        job = scope.launch(Dispatchers.Default) {
            try {
                old?.join()
                src.scanOnce(c)
            } catch (_: CancellationException) {
            } catch (_: Throwable) {
                onState(SourceState(false, false, "${settings.source.short} • błąd importu"))
            }
            if (auto) {
                try { src.run(c) } catch (_: CancellationException) {} catch (_: Throwable) {}
            }
        }
    }

    fun stop() { job?.cancel() }
}
