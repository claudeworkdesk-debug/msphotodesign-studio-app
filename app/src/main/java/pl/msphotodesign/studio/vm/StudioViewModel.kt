package pl.msphotodesign.studio.vm

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.data.EditClip
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.UserPreset
import pl.msphotodesign.studio.data.UserPresetCodec
import pl.msphotodesign.studio.imaging.XmpExport
import pl.msphotodesign.studio.data.Geometry
import pl.msphotodesign.studio.data.ImportSettings
import pl.msphotodesign.studio.data.BuiltInLooks
import pl.msphotodesign.studio.data.LookParams
import pl.msphotodesign.studio.imaging.LightroomPreset
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState
import pl.msphotodesign.studio.data.SourceState
import pl.msphotodesign.studio.data.SourceType
import pl.msphotodesign.studio.imaging.ImageIO
import pl.msphotodesign.studio.importer.ImportManager
import pl.msphotodesign.studio.print.PrintController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class UiState(
    val photos: List<PhotoItem> = emptyList(),
    val selectedId: String? = null,
    /** Styl domyślny (ostatnio wybrany) – dziedziczą go zdjęcia bez własnego stylu. */
    val defaultStyle: EditStyle = EditStyle(),
    /** Style ustawione indywidualnie dla zdjęć (klucz = id zdjęcia). */
    val styles: Map<String, EditStyle> = emptyMap(),
    val geometries: Map<String, Geometry> = emptyMap(),
    val frame: Boolean = true,
    val signature: Boolean = true,
    val copies: Int = 1,
    val autoImport: Boolean = true,
    val autoPrint: Boolean = false,
    val settings: ImportSettings = ImportSettings(),
    val camera: SourceState = SourceState(),
    val queue: List<PrintJobItem> = emptyList(),
    val printedToday: Int = 0,
    val step: Int = 0,
    val showSourceDialog: Boolean = false,
    val preview: Bitmap? = null,
    val previewBefore: Bitmap? = null,
    val previewBusy: Boolean = false,
    val looks: List<LookParams> = BuiltInLooks.all,
    val userPresets: List<UserPreset> = emptyList(),
    /** Miniatury kolejki z naniesionym efektywnym stylem każdego zdjęcia. */
    val thumbStyled: Boolean = false,
    /** Siatka "trzecich" w podglądzie (tylko nakładka UI). */
    val showGrid: Boolean = false,
    val clipboard: EditClip? = null,
    /** Tryb zaznaczania wielu zdjęć w kolejce i zaznaczone id. */
    val selecting: Boolean = false,
    val checked: Set<String> = emptySet(),
    val exporting: Boolean = false,
    val message: String? = null
) {
    val selected: PhotoItem? get() = photos.firstOrNull { it.id == selectedId }
    val geometry: Geometry get() = selectedId?.let { geometries[it] } ?: Geometry()
    /** Efektywny styl zaznaczonego zdjęcia. */
    val style: EditStyle get() = selectedId?.let { styles[it] } ?: defaultStyle
    fun styleFor(photoId: String): EditStyle = styles[photoId] ?: defaultStyle
    val printing: PrintJobItem? get() = queue.firstOrNull { it.state == PrintState.SENDING || it.state == PrintState.DIALOG }
}

/** Ustawia styl zaznaczonego zdjęcia i jednocześnie styl domyślny (dla kolejnych zdjęć). */
internal fun withStyle(s: UiState, st: EditStyle): UiState =
    s.copy(defaultStyle = st, styles = s.selectedId?.let { s.styles + (it to st) } ?: s.styles)

private data class RenderKey(val id: String?, val style: EditStyle, val geo: Geometry, val frame: Boolean, val sig: Boolean)
private data class PrintRequest(val jobId: String, val photoId: String)

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("studio", 0)
    private val importDir = File(app.filesDir, "queue").apply { mkdirs() }
    private val printDir = File(app.cacheDir, "prints").apply { mkdirs() }
    private val presetDir = File(app.filesDir, "presets").apply { mkdirs() }
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val printChannel = Channel<PrintRequest>(Channel.UNLIMITED)
    private var previewSrc: Pair<String, Bitmap>? = null

    private val manager = ImportManager(
        app, viewModelScope, importDir,
        onState = { s -> _state.update { it.copy(camera = s) } },
        onFile = { f, type -> onImported(f, type) }
    )

    private fun today() = dayFmt.format(Date())

    private fun loadInitial(): UiState {
        val src = runCatching { SourceType.valueOf(prefs.getString("source", "DEMO")!!) }.getOrDefault(SourceType.DEMO)
        val printed = if (prefs.getString("printedDay", "") == today()) prefs.getInt("printed", 0) else 0
        val photos = importDir.listFiles { f -> f.isFile && f.extension.lowercase() in ImageIO.IMAGE_EXT }
            ?.sortedByDescending { it.lastModified() }?.take(60)?.map { toItem(it, SourceType.DEMO) } ?: emptyList()
        return UiState(
            photos = photos,
            selectedId = photos.firstOrNull()?.id,
            autoImport = prefs.getBoolean("autoImport", true),
            autoPrint = false,
            frame = prefs.getBoolean("frame", true),
            signature = prefs.getBoolean("signature", true),
            copies = prefs.getInt("copies", 1).coerceIn(1, 20),
            printedToday = printed,
            settings = ImportSettings(
                source = src,
                folderUri = prefs.getString("folderUri", null)?.let(Uri::parse),
                wifiHost = prefs.getString("wifiHost", "192.168.1.1") ?: "192.168.1.1",
                eventName = prefs.getString("event", "") ?: ""
            )
        )
    }

    init {
        // podgląd live: renderowanie w tle, przy każdej zmianie zadaje się tylko ostatni stan
        viewModelScope.launch {
            _state.map { RenderKey(it.selectedId, it.style, it.geometry, it.frame, it.signature) }
                .distinctUntilChanged()
                .collectLatest { renderPreview(it) }
        }
        viewModelScope.launch { printWorker() }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = presetDir.listFiles()?.sortedBy { it.name }?.mapNotNull { f ->
                runCatching { LightroomPreset.parse(f.readText(), f.name, f.nameWithoutExtension) }.getOrNull()
            } ?: emptyList()
            _state.update { it.copy(looks = BuiltInLooks.all + loaded) }
        }
        _state.value.let { manager.apply(it.settings, it.autoImport) }
    }

    // ───────────── import ─────────────

    private fun toItem(f: File, type: SourceType) = PhotoItem(
        id = f.name, path = f.absolutePath, name = f.name, source = type, status = PhotoStatus.OCZEKUJE,
        exif = ImageIO.readExif(f.absolutePath), addedAt = f.lastModified(), isRaw = ImageIO.isRaw(f.name)
    )

    private suspend fun onImported(f: File, type: SourceType) {
        val item = withContext(Dispatchers.IO) { toItem(f, type) }
        _state.update { s ->
            if (s.photos.any { it.id == item.id }) s
            else s.copy(photos = listOf(item) + s.photos, selectedId = s.selectedId ?: item.id)
        }
        if (_state.value.autoPrint) enqueuePrint(item.id, save = false)
    }

    fun manualImport() = manager.manualImport()

    fun setAutoImport(on: Boolean) {
        prefs.edit().putBoolean("autoImport", on).apply()
        _state.update { it.copy(autoImport = on) }
        manager.apply(_state.value.settings, on)
    }

    fun showSourceDialog(show: Boolean) = _state.update { it.copy(showSourceDialog = show) }

    fun applySettings(s: ImportSettings) {
        prefs.edit().putString("source", s.source.name).putString("folderUri", s.folderUri?.toString())
            .putString("wifiHost", s.wifiHost).putString("event", s.eventName).apply()
        _state.update { it.copy(settings = s, showSourceDialog = false) }
        manager.apply(s, _state.value.autoImport)
    }

    // ───────────── nawigacja / zaznaczenie ─────────────

    fun setStep(step: Int) = _state.update { it.copy(step = step) }

    fun select(id: String, goToEdit: Boolean) = _state.update {
        it.copy(selectedId = id, step = if (goToEdit) 1 else it.step)
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    // ───────────── edycja ─────────────

    private fun touchSelected() {
        val id = _state.value.selectedId ?: return
        setStatus(id) { if (it == PhotoStatus.OCZEKUJE) PhotoStatus.GOTOWE else it }
    }

    private fun setStatus(id: String, f: (PhotoStatus) -> PhotoStatus) = _state.update { s ->
        s.copy(photos = s.photos.map { if (it.id == id) it.copy(status = f(it.status)) else it })
    }

    fun setPreset(p: BwPreset) { _state.update { withStyle(it, EditStyle.of(p)).copy(step = 1) }; touchSelected() }

    fun setSaturation(v: Float) = style { copy(saturation = v) }
    fun setTemperature(v: Float) = style { copy(temperature = v) }
    fun setStrength(v: Float) = style { copy(strength = v) }

    // ── retusz, kopiowanie ustawień, edycja zbiorcza, presety użytkownika ──

    private val userPresetDir = File(app.filesDir, "user_presets").apply { mkdirs() }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = userPresetDir.listFiles { f -> f.extension == "properties" }?.sortedBy { it.name }
                ?.mapNotNull { f -> UserPresetCodec.decode(f.readText()) } ?: emptyList()
            _state.update { it.copy(userPresets = loaded) }
        }
    }

    fun setSmooth(v: Float) = geo { copy(smooth = v) }
    fun setStraighten(v: Float) = geo { copy(straighten = v) }
    fun setGrid(on: Boolean) = _state.update { it.copy(showGrid = on) }
    fun setThumbStyled(on: Boolean) = _state.update { it.copy(thumbStyled = on) }

    fun copySettings() = _state.update { s ->
        EditOps.clipOf(s)?.let { s.copy(clipboard = it, message = "Skopiowano ustawienia zdjęcia") } ?: s
    }

    fun pasteSettings() = _state.update { s ->
        val clip = s.clipboard; val id = s.selectedId
        if (clip == null || id == null) s else EditOps.applyClip(s, setOf(id), clip).copy(defaultStyle = clip.style, message = "Wklejono ustawienia")
    }

    /** Styl zaznaczonego zdjęcia dla wszystkich zdjęć w kolejce (i jako domyślny dla nowych). */
    fun applyToAll() = _state.update { s ->
        EditOps.applyStyle(s, s.photos.map { it.id }.toSet(), s.style, asDefault = true).copy(message = "Zastosowano styl do wszystkich zdjęć")
    }

    fun startSelecting(id: String) = _state.update { it.copy(selecting = true, checked = it.checked + id, selectedId = id) }
    fun toggleChecked(id: String) = _state.update {
        val c = if (id in it.checked) it.checked - id else it.checked + id
        it.copy(checked = c)
    }
    fun checkAll() = _state.update { s -> s.copy(checked = s.photos.map { it.id }.toSet()) }
    fun cancelSelecting() = _state.update { it.copy(selecting = false, checked = emptySet()) }

    /** Styl zaznaczonego (źródłowego) zdjęcia dla wszystkich zaznaczonych miniatur. */
    fun applyStyleToChecked() = _state.update { s ->
        EditOps.applyStyle(s, s.checked, s.style).copy(selecting = false, checked = emptySet(), message = "Zastosowano styl do ${s.checked.size} zdjęć")
    }

    fun pasteToChecked() = _state.update { s ->
        val clip = s.clipboard
        if (clip == null) s.copy(message = "Najpierw skopiuj ustawienia zdjęcia")
        else EditOps.applyClip(s, s.checked, clip).copy(selecting = false, checked = emptySet(), message = "Wklejono ustawienia do ${s.checked.size} zdjęć")
    }

    fun saveUserPreset(name: String) {
        val clean = name.trim().take(40)
        if (clean.isEmpty()) return
        val preset = UserPreset("up_" + System.currentTimeMillis(), clean, _state.value.style)
        viewModelScope.launch(Dispatchers.IO) { File(userPresetDir, preset.id + ".properties").writeText(UserPresetCodec.encode(preset)) }
        _state.update { it.copy(userPresets = it.userPresets + preset, message = "Zapisano preset „$clean”") }
    }

    fun selectUserPreset(p: UserPreset) { _state.update { withStyle(it, p.style).copy(step = 1) }; touchSelected() }

    fun deleteUserPreset(p: UserPreset) {
        File(userPresetDir, p.id + ".properties").delete()
        _state.update { it.copy(userPresets = it.userPresets.filter { u -> u.id != p.id }) }
    }

    /** Nazwa aktualnego stylu (preset użytkownika, look albo etykieta presetu bazowego) – do eksportu .xmp. */
    fun currentStyleName(): String {
        val s = _state.value
        return s.userPresets.firstOrNull { it.style == s.style }?.name ?: s.style.look?.name
            ?: s.style.preset.label.trimStart('★', ' ')
    }

    /** Zapis aktualnego stylu jako .xmp do pliku wskazanego przez użytkownika (SAF). */
    fun exportXmp(uri: Uri) {
        val s = _state.value
        val xmp = XmpExport.export(currentStyleName(), s.style)
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(xmp.toByteArray(Charsets.UTF_8)) }
                    "Wyeksportowano preset .xmp"
                }.getOrElse { "Eksport .xmp nie powiódł się: ${it.message}" }
            }
            _state.update { it.copy(message = msg) }
        }
    }

    fun selectLook(l: LookParams) { _state.update { withStyle(it, EditStyle.of(l)).copy(step = 1) }; touchSelected() }

    /** Import presetów Lightroom (.xmp / .lrtemplate) wskazanych przez użytkownika. */
    fun importLooks(uris: List<Uri>) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { u ->
                    runCatching {
                        val text = ctx.contentResolver.openInputStream(u)!!.use { it.readBytes().take(2_000_000).toByteArray().toString(Charsets.UTF_8) }
                        val label = (u.lastPathSegment ?: "preset").substringAfterLast('/').substringBeforeLast('.')
                        val id = "lr_" + System.currentTimeMillis() + "_" + label.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".preset"
                        LightroomPreset.parse(text, id, label)?.also { File(presetDir, id).writeText(text) }
                    }.getOrNull()
                }
            }
            _state.update { s ->
                s.copy(
                    looks = s.looks + added,
                    message = when {
                        added.isEmpty() -> "Nie rozpoznano presetu. Obsługiwane: Lightroom .xmp i .lrtemplate (nie .dng / .lrcat)"
                        else -> "Zaimportowano presetów: ${added.size}"
                    }
                )
            }
            added.firstOrNull()?.let { selectLook(it) }
        }
    }

    fun deleteLook(l: LookParams) {
        if (l.builtIn) return
        File(presetDir, l.id).delete()
        _state.update { s ->
            s.copy(
                looks = s.looks.filter { it.id != l.id },
                defaultStyle = if (s.defaultStyle.look?.id == l.id) EditStyle() else s.defaultStyle,
                styles = s.styles.mapValues { (_, v) -> if (v.look?.id == l.id) EditStyle() else v }
            )
        }
    }

    fun setGlow(v: Float) = style { copy(glow = v) }
    fun setContrast(v: Float) = style { copy(contrast = v) }
    fun setWhites(v: Float) = style { copy(whites = v) }
    fun setShadows(v: Float) = style { copy(shadows = v) }

    private fun style(f: EditStyle.() -> EditStyle) {
        _state.update { withStyle(it, it.style.f()).copy(step = 1) }
        touchSelected()
    }

    private fun geo(f: Geometry.() -> Geometry) {
        val id = _state.value.selectedId ?: return
        _state.update { it.copy(geometries = it.geometries + (id to (it.geometries[id] ?: Geometry()).f()), step = 1) }
        touchSelected()
    }

    fun rotate90() = geo { copy(quarterTurns = (quarterTurns + 1) % 4, panX = 0f, panY = 0f) }
    fun pan(dx: Float, dy: Float) = geo { copy(panX = (panX + dx).coerceIn(-1f, 1f), panY = (panY + dy).coerceIn(-1f, 1f)) }
    fun setFrame(on: Boolean) { prefs.edit().putBoolean("frame", on).apply(); _state.update { it.copy(frame = on) } }
    fun setSignature(on: Boolean) { prefs.edit().putBoolean("signature", on).apply(); _state.update { it.copy(signature = on) } }
    fun setCopies(n: Int) { val c = n.coerceIn(1, 20); prefs.edit().putInt("copies", c).apply(); _state.update { it.copy(copies = c) } }
    fun setAutoPrint(on: Boolean) = _state.update {
        it.copy(autoPrint = on, step = if (on) 2 else it.step, message = if (on) "Auto-wydruk: każde nowe zdjęcie trafi do druku z wybranym stylem" else null)
    }

    private suspend fun renderPreview(k: RenderKey) {
        val photo = _state.value.photos.firstOrNull { it.id == k.id }
        if (photo == null) {
            _state.update { it.copy(preview = null, previewBefore = null, previewBusy = false) }
            return
        }
        _state.update { it.copy(previewBusy = true) }
        val result = withContext(Dispatchers.Default) {
            try {
                var src = previewSrc?.takeIf { it.first == photo.id }?.second
                if (src == null) {
                    src = ImageIO.decode(photo.path, 1800)
                    if (src != null) previewSrc = photo.id to src
                }
                src?.let {
                    val after = ImageIO.render(it, k.geo, k.style, k.frame, k.sig, 1350, processed = true)
                    val before = ImageIO.render(it, k.geo, k.style, k.frame, k.sig, 1350, processed = false)
                    after to before
                }
            } catch (_: OutOfMemoryError) {
                null
            }
        }
        _state.update {
            if (it.selectedId != k.id) it
            else it.copy(preview = result?.first, previewBefore = result?.second, previewBusy = false)
        }
    }

    // ───────────── druk i eksport ─────────────

    fun printSelected(save: Boolean) {
        val id = _state.value.selectedId ?: run { _state.update { it.copy(message = "Najpierw wybierz zdjęcie") }; return }
        enqueuePrint(id, save)
    }

    /** Eksport do JPG (pełna rozdzielczość, z aktualnym stylem/ramką/podpisem) bez druku. */
    fun exportSelected() {
        val s = _state.value
        val photo = s.selected ?: run { _state.update { it.copy(message = "Najpierw wybierz zdjęcie") }; return }
        if (s.exporting) return
        _state.update { it.copy(exporting = true) }
        viewModelScope.launch {
            val geo = s.geometries[photo.id] ?: Geometry()
            val msg = try {
                withContext(Dispatchers.Default) { saveFullRes(photo, geo, s) }
            } catch (t: Throwable) {
                "Eksport nie powiódł się: ${t.message}"
            }
            setStatus(photo.id) { if (it == PhotoStatus.WYDRUKOWANO) it else PhotoStatus.GOTOWE }
            _state.update { it.copy(exporting = false, message = msg) }
        }
    }

    private fun enqueuePrint(photoId: String, save: Boolean) {
        val s = _state.value
        val photo = s.photos.firstOrNull { it.id == photoId } ?: return
        val job = PrintJobItem(
            id = UUID.randomUUID().toString(), photoId = photoId, photoName = photo.name,
            copies = s.copies, state = PrintState.QUEUED, progress = 0f, saveToDisk = save
        )
        _state.update { it.copy(queue = listOf(job) + it.queue, step = 2) }
        printChannel.trySend(PrintRequest(job.id, photoId))
    }

    fun cancelJob(id: String) = updateJob(id) {
        if (it.state == PrintState.QUEUED) it.copy(state = PrintState.CANCELED, note = "Anulowano") else it
    }

    fun clearFinished() = _state.update {
        it.copy(queue = it.queue.filter { j -> j.state in setOf(PrintState.QUEUED, PrintState.PREPARING, PrintState.DIALOG, PrintState.SENDING) })
    }

    private fun updateJob(id: String, f: (PrintJobItem) -> PrintJobItem) = _state.update { s ->
        s.copy(queue = s.queue.map { if (it.id == id) f(it) else it })
    }

    /** Przetwarza zadania pojedynczo: render 300 DPI -> (zapis) -> okno wydruku -> śledzenie stanu. */
    private suspend fun printWorker() {
        for (req in printChannel) {
            val job = _state.value.queue.firstOrNull { it.id == req.jobId } ?: continue
            if (job.state == PrintState.CANCELED) continue
            val photo = _state.value.photos.firstOrNull { it.id == req.photoId } ?: continue
            try {
                updateJob(job.id) { it.copy(state = PrintState.PREPARING, progress = 0.1f) }
                val st = _state.value
                val geo = st.geometries[photo.id] ?: Geometry()
                val file = File(printDir, "print_${job.id}.jpg")
                var savedNote = ""
                withContext(Dispatchers.Default) {
                    // 1200x1800 px = 10x15 cm @ 300 DPI
                    val src = ImageIO.decode(photo.path, ImageIO.PRINT_LONG) ?: error("Nie można odczytać zdjęcia")
                    val out = ImageIO.render(src, geo, st.styleFor(photo.id), st.frame, st.signature, ImageIO.PRINT_LONG)
                    ImageIO.saveJpeg(out, file, 96)
                    out.recycle(); src.recycle()
                    if (job.saveToDisk) savedNote = saveFullRes(photo, geo, st)
                }
                setStatus(photo.id) { if (it == PhotoStatus.WYDRUKOWANO) it else PhotoStatus.GOTOWE }
                updateJob(job.id) { it.copy(state = PrintState.DIALOG, progress = 0.3f, note = savedNote) }

                val pj = withContext(Dispatchers.Main) { PrintController.print(photo.name, file, job.copies) }
                var result: PrintState? = null
                var waited = 0
                while (result == null && waited < 1800) { // do 15 min
                    delay(500); waited++
                    val i = pj.info ?: continue
                    when {
                        pj.isCompleted -> result = PrintState.DONE
                        pj.isFailed -> result = PrintState.FAILED
                        pj.isCancelled -> result = PrintState.CANCELED
                        pj.isStarted -> updateJob(job.id) { it.copy(state = PrintState.SENDING, progress = maxOf(it.progress, 0.7f)) }
                        pj.isQueued -> updateJob(job.id) { it.copy(state = PrintState.SENDING, progress = maxOf(it.progress, 0.5f)) }
                        pj.isBlocked -> updateJob(job.id) { it.copy(state = PrintState.SENDING, note = "Wstrzymane: " + (i.label ?: "sprawdź drukarkę")) }
                    }
                }
                val final = result ?: PrintState.FAILED
                updateJob(job.id) { it.copy(state = final, progress = if (final == PrintState.DONE) 1f else it.progress) }
                if (final == PrintState.DONE) {
                    setStatus(photo.id) { PhotoStatus.WYDRUKOWANO }
                    addPrinted(job.copies)
                }
                file.delete()
            } catch (t: Throwable) {
                updateJob(job.id) { it.copy(state = PrintState.FAILED, note = t.message ?: "Błąd") }
            }
        }
    }

    private fun addPrinted(n: Int) {
        val total = (if (prefs.getString("printedDay", "") == today()) prefs.getInt("printed", 0) else 0) + n
        prefs.edit().putString("printedDay", today()).putInt("printed", total).apply()
        _state.update { it.copy(printedToday = total) }
    }

    /** Pełna rozdzielczość: przetworzony JPG do Pictures/msphotodesign/<wydarzenie>. */
    private fun saveFullRes(photo: PhotoItem, geo: Geometry, st: UiState): String {
        val event = st.settings.eventName.ifBlank { "Event_" + today() }
        var long = 6000
        while (true) {
            try {
                val src = ImageIO.decode(photo.path, long) ?: error("Nie można odczytać zdjęcia")
                val target = minOf(long, maxOf(src.width, src.height).coerceAtLeast(ImageIO.PRINT_LONG))
                val out = ImageIO.render(src, geo, st.styleFor(photo.id), st.frame, st.signature, target)
                src.recycle()
                val name = photo.name.substringBeforeLast('.') + (if (st.styleFor(photo.id).preset.mono) "_BW_" else "_EDIT_") + System.currentTimeMillis() % 100000 + ".jpg"
                val where = ImageIO.saveToGallery(getApplication(), out, name, event, 95)
                out.recycle()
                return "Zapisano: $where"
            } catch (_: OutOfMemoryError) {
                if (long <= 2400) return "Zapis pełnej rozdzielczości nie powiódł się (pamięć)"
                long = long * 3 / 4
            }
        }
    }

    override fun onCleared() {
        manager.stop()
        printChannel.close()
    }
}
