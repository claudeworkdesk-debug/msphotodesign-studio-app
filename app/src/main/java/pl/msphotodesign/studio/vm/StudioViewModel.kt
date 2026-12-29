package pl.msphotodesign.studio.vm

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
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
import pl.msphotodesign.studio.data.PersistedState
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoMeta
import pl.msphotodesign.studio.data.StateJson
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState
import pl.msphotodesign.studio.data.SourceState
import pl.msphotodesign.studio.data.SourceType
import pl.msphotodesign.studio.imaging.ImageIO
import pl.msphotodesign.studio.ops.WorkList
import pl.msphotodesign.studio.importer.ImportManager
import pl.msphotodesign.studio.ops.Alert
import pl.msphotodesign.studio.ops.AlertBuilder
import pl.msphotodesign.studio.ops.BackupManager
import pl.msphotodesign.studio.ops.BackupStatus
import pl.msphotodesign.studio.ops.BatteryInfo
import pl.msphotodesign.studio.ops.BatteryMonitor
import pl.msphotodesign.studio.ops.BatteryPolicy
import pl.msphotodesign.studio.ops.BatteryTier
import pl.msphotodesign.studio.ops.EventStats
import pl.msphotodesign.studio.ops.OpsSettings
import pl.msphotodesign.studio.ops.PaperLevel
import pl.msphotodesign.studio.ops.PaperState
import pl.msphotodesign.studio.ops.PhotoFilter
import pl.msphotodesign.studio.ops.PinLock
import pl.msphotodesign.studio.ops.PrintMode
import pl.msphotodesign.studio.ops.QueueRecovery
import pl.msphotodesign.studio.print.PrintController
import pl.msphotodesign.studio.print.ipp.DiscoveredPrinter
import pl.msphotodesign.studio.print.ipp.IppBlocked
import pl.msphotodesign.studio.print.ipp.IppDiscovery
import pl.msphotodesign.studio.print.ipp.IppEndpoint
import pl.msphotodesign.studio.print.ipp.IppPrinterService
import pl.msphotodesign.studio.print.ipp.IppUnavailable
import pl.msphotodesign.studio.print.ipp.PrinterSnapshot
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
    val showSettings: Boolean = false,
    /** Tryb interfejsu: false = prosty (obsługa stanowiska), true = zaawansowany (pełne narzędzia). */
    val advanced: Boolean = false,
    val ops: OpsSettings = OpsSettings(),
    val filter: PhotoFilter = PhotoFilter(),
    val stats: EventStats = EventStats(),
    val paper: PaperState = PaperState(),
    val tabletBattery: BatteryInfo = BatteryInfo(),
    val dismissedAlerts: Set<String> = emptySet(),
    val printer: PrinterSnapshot? = null,
    val discoveredPrinters: List<DiscoveredPrinter> = emptyList(),
    val discovering: Boolean = false,
    val backup: BackupStatus = BackupStatus(),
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
    val visiblePhotos: List<PhotoItem> get() = filter.apply(photos)
    val ratedCount: Int get() = photos.count { it.rating > 0 }
    /** Zdjęcia widoczne w kolejce (tryb prosty ignoruje filtry). */
    val shownPhotos: List<PhotoItem> get() = if (advanced) visiblePhotos else photos
    val markedCount: Int get() = photos.count { it.marked }
    /** Lista, po której poruszają się przyciski Poprzednie/Następne: zaznaczone, a gdy brak – wszystkie widoczne. */
    val workList: List<PhotoItem> get() = WorkList.of(shownPhotos)
    val alerts: List<Alert> get() = AlertBuilder.build(tabletBattery, camera.battery, paper).filter { it.key !in dismissedAlerts }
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

    private val stateFile = File(app.filesDir, "state.json")
    private val ioLock = Any()
    private val persisted: PersistedState = StateJson.read(stateFile) ?: PersistedState()
    private val statsMap = LinkedHashMap(persisted.stats)

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val printChannel = Channel<PrintRequest>(Channel.UNLIMITED)
    private var previewSrc: Pair<String, Bitmap>? = null

    private val ipp = IppPrinterService(app)
    private val backupMgr = BackupManager(app, importDir)
    private val backupMutex = Mutex()
    private val backupKick = Channel<Unit>(Channel.CONFLATED)
    private val batteryTiers = java.util.concurrent.ConcurrentHashMap<String, BatteryTier>()
    private val batteryMonitor = BatteryMonitor(app) { b -> onTabletBattery(b) }
    private var printerMonitor: Job? = null
    private var discoveryJob: Job? = null

    private val manager = ImportManager(
        app, viewModelScope, importDir,
        onState = { s -> _state.update { it.copy(camera = s) }; checkBattery("camera", "aparatu", s.battery, false) },
        onFile = { f, type -> onImported(f, type) }
    )

    private fun today() = dayFmt.format(Date())

    private fun loadInitial(): UiState {
        val src = runCatching { SourceType.valueOf(prefs.getString("source", "DEMO")!!) }.getOrDefault(SourceType.DEMO)
        val printed = if (prefs.getString("printedDay", "") == today()) prefs.getInt("printed", 0) else 0
        val photos = importDir.listFiles { f -> f.isFile && f.extension.lowercase() in ImageIO.IMAGE_EXT }
            ?.sortedByDescending { it.lastModified() }?.take(200)?.map { withMeta(toItem(it, SourceType.DEMO)) } ?: emptyList()
        val settings = ImportSettings(
            source = src,
            folderUri = prefs.getString("folderUri", null)?.let(Uri::parse),
            wifiHost = prefs.getString("wifiHost", "192.168.1.1") ?: "192.168.1.1",
            eventName = prefs.getString("event", "") ?: ""
        )
        val cap = prefs.getInt("paperCapacity", PaperState.DEFAULT_CAPACITY)
        return UiState(
            photos = photos,
            defaultStyle = persisted.style ?: EditStyle(),
            styles = persisted.styles,
            geometries = persisted.geometries,
            queue = QueueRecovery.recover(persisted.queue) { id -> photos.any { it.id == id } },
            stats = statsMap[eventKey(settings)] ?: EventStats(),
            paper = PaperState(cap, prefs.getInt("paperRemaining", cap).coerceIn(0, cap)),
            ops = OpsSettings.load(prefs),
            selectedId = photos.firstOrNull()?.id,
            autoImport = prefs.getBoolean("autoImport", true),
            autoPrint = false,
            advanced = prefs.getBoolean("advancedMode", false),
            frame = prefs.getBoolean("frame", true),
            signature = prefs.getBoolean("signature", true),
            copies = prefs.getInt("copies", 1).coerceIn(1, 20),
            printedToday = printed,
            settings = settings
        )
    }

    private fun eventKey(s: ImportSettings) = s.eventName.ifBlank { "(bez nazwy)" }

    /** Nakłada trwałe metadane (status, ocena, odrzucenie, tag) na zdjęcie odczytane z dysku. */
    private fun withMeta(p: PhotoItem): PhotoItem = persisted.photoMeta[p.id]?.let {
        p.copy(status = it.status, rating = it.rating, rejected = it.rejected, tag = it.tag, marked = it.marked)
    } ?: p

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
        startOps()
    }

    // ───────────── operacje: trwałość, baterie, kopia zapasowa, IPP ─────────────

    @OptIn(FlowPreview::class)
    private fun startOps() {
        // zapis stanu z opóźnieniem (debounce); atomowo: plik tymczasowy + rename
        viewModelScope.launch {
            _state.map { snapshot(it) }.distinctUntilChanged().debounce(700).collect { snap ->
                withContext(Dispatchers.IO) { synchronized(ioLock) { StateJson.write(stateFile, snap) } }
            }
        }
        // zadania QUEUED sprzed restartu wracają do kolejki (najstarsze pierwsze)
        _state.value.queue.filter { it.state == PrintState.QUEUED }.asReversed().forEach { printChannel.trySend(PrintRequest(it.id, it.photoId)) }
        batteryMonitor.start()
        viewModelScope.launch {
            for (k in backupKick) {
                delay(2000) // grupujemy kolejne zdjęcia w jedną przebiegową kopię
                val o = _state.value.ops
                if (o.autoBackup && o.backupUri != null) runBackup()
            }
        }
        restartPrinterMonitor()
    }

    private fun snapshot(s: UiState) = PersistedState(
        photoMeta = s.photos.associate { it.id to PhotoMeta(it.status, it.rating, it.rejected, it.tag, it.marked) } + persisted.photoMeta.filterKeys { k -> s.photos.none { it.id == k } },
        style = s.defaultStyle,
        styles = s.styles,
        geometries = s.geometries,
        queue = s.queue.take(QueueRecovery.MAX_PERSISTED),
        stats = LinkedHashMap(statsMap)
    )

    /** Natychmiastowy zapis (np. przy zatrzymaniu Activity), żeby nie zgubić zmian z okna debounce. */
    fun flush() {
        val snap = snapshot(_state.value)
        synchronized(ioLock) { StateJson.write(stateFile, snap) }
    }

    // ───────────── import ─────────────

    private fun toItem(f: File, type: SourceType) = PhotoItem(
        id = f.name, path = f.absolutePath, name = f.name, source = type, status = PhotoStatus.OCZEKUJE,
        exif = ImageIO.readExif(f.absolutePath), addedAt = f.lastModified(), isRaw = ImageIO.isRaw(f.name)
    )

    private suspend fun onImported(f: File, type: SourceType) {
        val item = withContext(Dispatchers.IO) { withMeta(toItem(f, type)) }
        var added = false
        _state.update { s ->
            if (s.photos.any { it.id == item.id }) s
            else { added = true; s.copy(photos = listOf(item) + s.photos, selectedId = s.selectedId ?: item.id) }
        }
        if (!added) return
        mutateStats { it.onImported() }
        if (_state.value.ops.autoBackup) backupKick.trySend(Unit)
        if (_state.value.autoPrint) enqueuePrint(item.id, save = false, auto = true)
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
        _state.update { it.copy(settings = s, showSourceDialog = false, stats = statsMap[eventKey(s)] ?: EventStats()) }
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
    // ───────────── lista "do pracy" (zaznaczone zdjęcia) ─────────────

    private fun mapPhotos(f: (PhotoItem) -> PhotoItem) = _state.update { s -> s.copy(photos = s.photos.map(f)) }

    fun toggleMarked(id: String) = mapPhotos { if (it.id == id) it.copy(marked = !it.marked) else it }

    /** Zaznacza wszystkie widoczne zdjęcia. */
    fun markAll() = _state.update { s ->
        val ids = s.shownPhotos.map { it.id }.toSet()
        s.copy(photos = s.photos.map { if (it.id in ids) it.copy(marked = true) else it })
    }

    fun clearMarks() = mapPhotos { if (it.marked) it.copy(marked = false) else it }

    /** Przejście do następnego (+1) / poprzedniego (-1) zdjęcia z listy "do pracy". */
    fun stepPhoto(delta: Int) {
        val s = _state.value
        WorkList.step(s.workList, s.selectedId, delta)?.let { id -> _state.update { it.copy(selectedId = id) } }
    }

    /** Wysyła do druku wszystkie zaznaczone zdjęcia (pomija już wydrukowane). */
    fun printMarked() {
        val s = _state.value
        val (todo, skipped) = WorkList.toPrint(s.photos)
        if (s.markedCount == 0) { _state.update { it.copy(message = "Zaznacz zdjęcia w kolejce (kółko w rogu miniatury)") }; return }
        if (todo.isEmpty()) {
            _state.update { it.copy(message = "Wszystkie zaznaczone są już wydrukowane – użyj „DRUKUJ TERAZ”, aby wydrukować ponownie") }
            return
        }
        if (s.paper.level == PaperLevel.EMPTY) {
            _state.update { it.copy(message = "Kaseta pusta – wymień kasetę i naciśnij „Nowa kaseta” w Ustawieniach") }
            return
        }
        todo.forEach { enqueuePrint(it.id, save = false, auto = false) }
        _state.update { it.copy(message = "Do druku: ${todo.size} zdjęć x ${it.copies}" + if (skipped > 0) " (pominięto $skipped już wydrukowanych)" else "") }
    }

    fun toggleChecked(id: String) = _state.update {
        val c = if (id in it.checked) it.checked - id else it.checked + id
        it.copy(checked = c)
    }
    fun checkAll() = _state.update { s -> s.copy(checked = s.visiblePhotos.map { it.id }.toSet()) } // tylko widoczne (po filtrach)
    /** Przełącza tryb Prosta / Zaawansowana (zapamiętywany). Ukrywa, ale niczego nie kasuje. */
    fun setAdvanced(on: Boolean) {
        prefs.edit().putBoolean("advancedMode", on).apply()
        _state.update { it.copy(advanced = on, selecting = if (on) it.selecting else false, checked = if (on) it.checked else emptySet()) }
    }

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
                        val text = ctx.contentResolver.openInputStream(u)!!.use { ins ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var left = 2_000_000 // limit rozmiaru: nie wczytujemy dowolnie dużych plików
                            while (left > 0) { val n = ins.read(buf, 0, minOf(buf.size, left)); if (n < 0) break; out.write(buf, 0, n); left -= n }
                            out.toString("UTF-8")
                        }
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
        enqueuePrint(id, save, auto = false)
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
            if (msg.startsWith("Zapisano")) { mutateStats { it.onExport() }; if (_state.value.ops.autoBackup) backupKick.trySend(Unit) }
            _state.update { it.copy(exporting = false, message = msg) }
        }
    }

    private fun enqueuePrint(photoId: String, save: Boolean, auto: Boolean) {
        val s = _state.value
        val photo = s.photos.firstOrNull { it.id == photoId } ?: return
        if (auto && photo.rejected) return // odrzucone zdjęcia nie są auto-drukowane
        if (s.paper.level == PaperLevel.EMPTY) {
            _state.update { it.copy(message = "Kaseta pusta – wymień kasetę i naciśnij „Nowa kaseta” w Ustawieniach") }
            return
        }
        val job = PrintJobItem(
            id = UUID.randomUUID().toString(), photoId = photoId, photoName = photo.name,
            copies = s.copies, state = PrintState.QUEUED, progress = 0f, saveToDisk = save
        )
        // styl zdjęcia zamrażamy w chwili dodania do kolejki – późniejsza edycja innego zdjęcia (styl domyślny) nie zmieni wydruku
        _state.update { it.copy(queue = listOf(job) + it.queue, step = 2, styles = if (photoId in it.styles) it.styles else it.styles + (photoId to it.defaultStyle)) }
        printChannel.trySend(PrintRequest(job.id, photoId))
    }

    fun cancelJob(id: String) = updateJob(id) {
        if (it.state == PrintState.QUEUED) it.copy(state = PrintState.CANCELED, note = "Anulowano") else it
    }

    fun clearFinished() = _state.update {
        it.copy(queue = it.queue.filter { j -> j.state in setOf(PrintState.QUEUED, PrintState.PREPARING, PrintState.DIALOG, PrintState.SENDING, PrintState.INTERRUPTED) })
    }

    /** "Ponów" dla zadań przerwanych restartem lub zakończonych błędem. */
    fun retryJob(id: String) {
        val job = _state.value.queue.firstOrNull { it.id == id } ?: return
        if (job.state != PrintState.INTERRUPTED && job.state != PrintState.FAILED) return
        if (_state.value.paper.level == PaperLevel.EMPTY) {
            _state.update { it.copy(message = "Kaseta pusta – wymień kasetę i naciśnij „Nowa kaseta” w Ustawieniach") }
            return
        }
        updateJob(id) { it.copy(state = PrintState.QUEUED, progress = 0f, note = "Ponowiono") }
        printChannel.trySend(PrintRequest(id, job.photoId))
    }

    private fun updateJob(id: String, f: (PrintJobItem) -> PrintJobItem) = _state.update { s ->
        s.copy(queue = s.queue.map { if (it.id == id) f(it) else it })
    }

    /** Przetwarza zadania pojedynczo: render 300 DPI -> (zapis) -> druk (IPP lub okno systemowe) -> śledzenie stanu. */
    private suspend fun printWorker() {
        for (req in printChannel) {
            val job = _state.value.queue.firstOrNull { it.id == req.jobId } ?: continue
            if (job.state != PrintState.QUEUED) continue // anulowane / już obsłużone
            val photo = _state.value.photos.firstOrNull { it.id == req.photoId }
            if (photo == null) {
                updateJob(job.id) { it.copy(state = PrintState.FAILED, note = "Brak zdjęcia") }
                continue
            }
            if (_state.value.paper.level == PaperLevel.EMPTY) { // kaseta skończyła się, gdy zadanie czekało w kolejce
                updateJob(job.id) { it.copy(state = PrintState.INTERRUPTED, note = "Kaseta pusta – wymień kasetę i ponów") }
                continue
            }
            val file = File(printDir, "print_${job.id}.jpg")
            try {
                updateJob(job.id) { it.copy(state = PrintState.PREPARING, progress = 0.1f) }
                val st = _state.value
                val geo = st.geometries[photo.id] ?: Geometry()
                val ippEp = if (st.ops.printMode == PrintMode.IPP) IppEndpoint.parse(st.ops.ippAddress) else null
                var savedNote = ""
                withContext(Dispatchers.Default) {
                    // 1200x1800 px = 10x15 cm @ 300 DPI
                    val src = ImageIO.decode(photo.path, ImageIO.PRINT_LONG) ?: error("Nie można odczytać zdjęcia")
                    var out = ImageIO.render(src, geo, st.styleFor(photo.id), st.frame, st.signature, ImageIO.PRINT_LONG)
                    if (ippEp != null && out.width > out.height) { // drukarka dostaje zawsze pion (nośnik 4x6 w pionie)
                        val rotated = Bitmap.createBitmap(out, 0, 0, out.width, out.height, android.graphics.Matrix().apply { postRotate(90f) }, true)
                        out.recycle(); out = rotated
                    }
                    ImageIO.saveJpeg(out, file, 96)
                    out.recycle(); src.recycle()
                    if (job.saveToDisk) savedNote = saveFullRes(photo, geo, st)
                }
                setStatus(photo.id) { if (it == PhotoStatus.WYDRUKOWANO) it else PhotoStatus.GOTOWE }
                if (savedNote.startsWith("Zapisano")) mutateStats { it.onExport() }

                var final: PrintState? = null
                var note = savedNote
                if (ippEp != null) {
                    updateJob(job.id) { it.copy(state = PrintState.SENDING, progress = 0.3f, note = joinNote(savedNote, "IPP (eksperymentalne)")) }
                    try {
                        val r = ipp.print(ippEp, file, photo.name, job.copies) { p, n ->
                            updateJob(job.id) { it.copy(state = PrintState.SENDING, progress = maxOf(it.progress, p), note = joinNote(savedNote, n)) }
                        }
                        final = r.state; note = joinNote(savedNote, r.note)
                    } catch (e: IppBlocked) {
                        final = PrintState.FAILED; note = joinNote(savedNote, e.message ?: "Drukarka niegotowa")
                    } catch (e: IppUnavailable) {
                        note = joinNote(savedNote, "IPP nieudane (${e.message}) – okno systemowe")
                        _state.update { it.copy(message = "IPP zawiodło: ${e.message}. Przechodzę do okna systemowego.") }
                    }
                }
                if (final == null) {
                    updateJob(job.id) { it.copy(state = PrintState.DIALOG, progress = 0.3f, note = note) }
                    final = printViaDialog(job, photo, file)
                }
                val fin: PrintState = final
                updateJob(job.id) { it.copy(state = fin, progress = if (fin == PrintState.DONE) 1f else it.progress, note = note) }
                if (fin == PrintState.DONE) {
                    setStatus(photo.id) { PhotoStatus.WYDRUKOWANO }
                    addPrinted(job.copies)
                } else if (fin == PrintState.FAILED) mutateStats { it.onFailed() }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                updateJob(job.id) { it.copy(state = PrintState.FAILED, note = t.message ?: "Błąd") }
                mutateStats { it.onFailed() }
            } finally {
                file.delete()
            }
        }
    }

    private fun joinNote(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString(" • ")

    /** Okno systemowe (PrintManager) – śledzenie PrintJob do 15 min. */
    private suspend fun printViaDialog(job: PrintJobItem, photo: PhotoItem, file: File): PrintState {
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
        return result ?: PrintState.FAILED
    }

    private fun addPrinted(n: Int) {
        val total = (if (prefs.getString("printedDay", "") == today()) prefs.getInt("printed", 0) else 0) + n
        prefs.edit().putString("printedDay", today()).putInt("printed", total).apply()
        _state.update { it.copy(printedToday = total) }
        mutateStats { it.onPrinted(n, System.currentTimeMillis()) }
        val before = _state.value.paper
        setPaper(before.consume(n))
        _state.value.paper.warningAfter(before)?.let { w -> _state.update { it.copy(message = w) } }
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

    // ───────────── ocena, odrzucanie, tagi, filtry ─────────────

    private fun updatePhoto(id: String, f: (PhotoItem) -> PhotoItem) = _state.update { s ->
        s.copy(photos = s.photos.map { if (it.id == id) f(it) else it })
    }

    /** Ponowne dotknięcie tej samej gwiazdki zeruje ocenę. */
    fun setRating(id: String, rating: Int) = updatePhoto(id) { it.copy(rating = if (it.rating == rating) 0 else rating.coerceIn(0, 5)) }

    fun toggleRejected(id: String) {
        val rejected = !(_state.value.photos.firstOrNull { it.id == id }?.rejected ?: return)
        updatePhoto(id) { it.copy(rejected = rejected) }
        if (rejected) _state.value.queue.filter { it.photoId == id }.forEach { cancelJob(it.id) } // oczekujące zadania nie pójdą do druku
    }

    fun setTag(id: String, tag: String) = updatePhoto(id) { it.copy(tag = tag.take(40)) }
    fun setFilter(f: PhotoFilter) = _state.update { it.copy(filter = f) }

    // ───────────── ustawienia, kiosk, ekran ─────────────

    fun showSettings(show: Boolean) = _state.update { it.copy(showSettings = show && !it.ops.kiosk) }

    private fun updateOps(f: OpsSettings.() -> OpsSettings) {
        val n = _state.value.ops.f()
        n.save(prefs)
        _state.update { it.copy(ops = n) }
    }

    fun setKeepScreenOn(on: Boolean) = updateOps { copy(keepScreenOn = on) }

    fun setKiosk(on: Boolean) {
        updateOps { copy(kiosk = on) }
        if (on) _state.update { it.copy(showSettings = false) }
    }

    /** Wyjście z trybu kiosk (po przytrzymaniu ikony kłódki): bez PIN-u od razu, z PIN-em po weryfikacji. */
    fun exitKiosk(pin: String?): Boolean {
        val o = _state.value.ops
        if (o.hasPin && !PinLock.verify(pin.orEmpty(), o.pinSalt, o.pinHash)) {
            _state.update { it.copy(message = "Błędny PIN") }
            return false
        }
        setKiosk(false)
        return true
    }

    fun setPin(pin: String) {
        if (!PinLock.isValid(pin)) { _state.update { it.copy(message = "PIN musi mieć dokładnie 4 cyfry") }; return }
        val salt = PinLock.newSalt()
        updateOps { copy(pinSalt = salt, pinHash = PinLock.hash(pin, salt)) }
        _state.update { it.copy(message = "PIN ustawiony") }
    }

    fun clearPin() = updateOps { copy(pinSalt = null, pinHash = null) }

    // ───────────── baterie i ostrzeżenia ─────────────

    private fun onTabletBattery(b: BatteryInfo) {
        _state.update { it.copy(tabletBattery = b) }
        checkBattery("tablet", "tabletu", b.level, b.charging)
        pruneDismissed()
    }

    /** Komunikat (snackbar) tylko przy pogorszeniu poziomu: ≤20% i ≤10%; histereza chroni przed spamem. */
    private fun checkBattery(source: String, label: String, level: Int?, charging: Boolean) {
        val prev = batteryTiers[source] ?: BatteryTier.OK
        val now = BatteryPolicy.settle(prev, level, charging)
        batteryTiers[source] = now
        if (BatteryPolicy.shouldNotify(prev, now)) {
            val text = if (now == BatteryTier.CRITICAL) "Bateria $label $level% – krytycznie niski poziom!" else "Bateria $label $level% – niski poziom"
            _state.update { it.copy(message = text) }
        }
        if (source == "camera") pruneDismissed()
    }

    fun dismissAlert(key: String) = _state.update { it.copy(dismissedAlerts = it.dismissedAlerts + key) }

    /** Zamknięcie baneru wygasa, gdy problem ustąpi – kolejne wystąpienie znów się pokaże. */
    private fun pruneDismissed() = _state.update { s ->
        val active = AlertBuilder.build(s.tabletBattery, s.camera.battery, s.paper).map { it.key }.toSet()
        s.copy(dismissedAlerts = s.dismissedAlerts.intersect(active))
    }

    // ───────────── papier i statystyki ─────────────

    private fun setPaper(p: PaperState) {
        prefs.edit().putInt("paperCapacity", p.capacity).putInt("paperRemaining", p.remaining).apply()
        _state.update { it.copy(paper = p) }
        pruneDismissed()
    }

    fun setPaperCapacity(c: Int) = setPaper(_state.value.paper.withCapacity(c))
    fun newCassette() { setPaper(_state.value.paper.newCassette()); _state.update { it.copy(message = "Nowa kaseta: ${it.paper.capacity} odbitek") } }

    private fun mutateStats(f: (EventStats) -> EventStats) {
        val key = eventKey(_state.value.settings)
        val n = f(statsMap[key] ?: EventStats())
        statsMap[key] = n
        _state.update { it.copy(stats = n) }
    }

    /** Zeruje statystyki bieżącego wydarzenia. */
    fun resetStats() = mutateStats { EventStats() }

    /** Nowe wydarzenie: ustawia nazwę (osobne statystyki i folder zapisu). */
    fun startNewEvent(name: String) = applySettings(_state.value.settings.copy(eventName = name.trim()))

    // ───────────── kopia zapasowa ─────────────

    fun setBackupFolder(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Throwable) {
            _state.update { it.copy(message = "Ten folder nie pozwala na trwały zapis – wybierz inny") }
            return
        }
        updateOps { copy(backupUri = uri.toString()) }
    }

    fun setAutoBackup(on: Boolean) {
        if (on && _state.value.ops.backupUri == null) { _state.update { it.copy(message = "Najpierw wybierz folder kopii zapasowej") }; return }
        updateOps { copy(autoBackup = on) }
        if (on) backupKick.trySend(Unit)
    }

    fun backupNow() {
        if (_state.value.ops.backupUri == null) { _state.update { it.copy(message = "Najpierw wybierz folder kopii zapasowej") }; return }
        viewModelScope.launch { runBackup() }
    }

    private suspend fun runBackup() {
        val uri = _state.value.ops.backupUri?.let(Uri::parse) ?: return
        backupMutex.withLock {
            val event = _state.value.settings.eventName.ifBlank { "Event_" + today() }
            val result = withContext(Dispatchers.IO) { backupMgr.run(uri, event) { st -> _state.update { it.copy(backup = st) } } }
            _state.update { it.copy(backup = result) }
        }
    }

    // ───────────── drukarka IPP ─────────────

    fun setPrintMode(mode: PrintMode) { updateOps { copy(printMode = mode) }; restartPrinterMonitor() }
    fun setIppAddress(text: String) { updateOps { copy(ippAddress = text) }; restartPrinterMonitor() }

    /** Odświeżanie stanu drukarki co 5 s, gdy aktywny jest tryb IPP z poprawnym adresem. */
    private fun restartPrinterMonitor() {
        printerMonitor?.cancel()
        val o = _state.value.ops
        val ep = if (o.printMode == PrintMode.IPP) IppEndpoint.parse(o.ippAddress) else null
        if (ep == null) { _state.update { it.copy(printer = null) }; return }
        printerMonitor = viewModelScope.launch {
            while (true) {
                val snap = ipp.status(ep)
                _state.update { it.copy(printer = snap) }
                delay(5000)
            }
        }
    }

    fun discoverPrinters() {
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            _state.update { it.copy(discovering = true, discoveredPrinters = emptyList()) }
            try {
                withTimeoutOrNull(8000) {
                    IppDiscovery.discover(getApplication()).collect { p ->
                        _state.update { s -> if (s.discoveredPrinters.any { it.address == p.address }) s else s.copy(discoveredPrinters = s.discoveredPrinters + p) }
                    }
                }
            } finally {
                _state.update { it.copy(discovering = false) }
            }
        }
    }

    override fun onCleared() {
        runCatching { flush() }
        batteryMonitor.stop()
        manager.stop()
        printChannel.close()
    }
}
