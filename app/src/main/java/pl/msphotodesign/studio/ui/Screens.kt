@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package pl.msphotodesign.studio.ui

import android.net.Uri
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.data.Geometry
import pl.msphotodesign.studio.data.ImportSettings
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.data.PhotoStatus
import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState
import pl.msphotodesign.studio.data.SourceType
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

// ═══════════════════════ KOLUMNA 1: IMPORT ═══════════════════════

@Composable
fun ImportColumn(s: UiState, vm: StudioViewModel, onPhotoOpened: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("KOLEJKA Z APARATU")
        StudioCard(pad = 10.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        s.autoImport, { vm.setAutoImport(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Studio.GreenDark, checkedThumbColor = Color.White)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (s.autoImport) "Auto-import WŁĄCZONY" else "Auto-import WYŁĄCZONY",
                        color = if (s.autoImport) Studio.Green else Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${s.photos.size} zdjęć", color = Studio.TextHi, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.showSourceDialog(true) }
                        .background(Studio.Bg).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Tune, null, tint = Studio.TextMid, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Źródło: ${s.settings.source.label}", color = Studio.TextHi, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("ZMIEŃ", color = Studio.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Text(s.camera.label, color = Studio.TextLo, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.advanced) QueueExtras(s, vm)
            }
        }

        if (s.advanced) FilterBar(s, vm)
        val shown = s.shownPhotos
        if (shown.isNotEmpty()) WorkListBar(s, vm)

        if (shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (s.photos.isEmpty()) "Brak zdjęć w kolejce.\nWybierz źródło (np. Demo) lub podłącz aparat."
                    else "Żadne zdjęcie nie pasuje do filtrów.",
                    color = Studio.TextLo, textAlign = TextAlign.Center, fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                GridCells.Fixed(2), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { p ->
                    Box {
                        PhotoThumb(
                            p, p.id == s.selectedId, s.printing?.photoId == p.id,
                            onClick = { if (s.selecting) vm.toggleChecked(p.id) else { vm.select(p.id, goToEdit = true); onPhotoOpened() } },
                            look = if (s.advanced && s.thumbStyled) ThumbLook(s.styleFor(p.id), s.geometries[p.id] ?: Geometry()) else null,
                            checked = if (s.selecting) p.id in s.checked else null,
                            onLongClick = { if (s.advanced) vm.startSelecting(p.id) },
                            marked = p.marked, onToggleMark = { vm.toggleMarked(p.id) }
                        )
                        if (s.advanced && !s.selecting) ThumbMetaOverlay(p, vm, Modifier.matchParentSize())
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { vm.manualImport() },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            border = BorderStroke(1.dp, Color.White), shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Odśwież / Importuj ręcznie", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun PhotoThumb(
    p: PhotoItem, selected: Boolean, printingNow: Boolean, onClick: () -> Unit,
    look: ThumbLook? = null, checked: Boolean? = null, onLongClick: (() -> Unit)? = null,
    marked: Boolean = false, onToggleMark: (() -> Unit)? = null
) {
    val now = selected || printingNow
    Box(
        Modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Studio.Card)
            .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Studio.Border, RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        PhotoThumbImage(p, look)
        if (checked != null) SelectionMark(checked, Modifier.align(Alignment.TopEnd).padding(6.dp))
        else if (onToggleMark != null) MarkBox(marked, onToggleMark, Modifier.align(Alignment.TopEnd))
        if (p.isRaw) Text("RAW", Modifier.align(Alignment.Center), color = Studio.TextLo, fontWeight = FontWeight.Bold)
        Box(Modifier.padding(6.dp).align(Alignment.TopStart)) {
            when {
                now -> Badge("TERAZ", Color(0xFF0B0B0B), Color.White, border = Color.White)
                p.status == PhotoStatus.WYDRUKOWANO -> Badge("WYDRUKOWANO", Studio.GreenDark)
                p.status == PhotoStatus.GOTOWE -> Badge("GOTOWE", Studio.Green, Color.Black)
                else -> Badge("OCZEKUJE", Studio.Orange, Color.Black)
            }
        }
    }
}

// ═══════════════════════ KOLUMNA 2: EDYCJA ═══════════════════════

@Composable
fun EditorColumn(s: UiState, vm: StudioViewModel, modifier: Modifier = Modifier, scrollable: Boolean = false) {
    var compare by remember { mutableStateOf(false) }
    val body: @Composable (Modifier) -> Unit = { mod ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("PODGLĄD • FORMAT 10x15 cm", color = Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.4.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    s.selected?.exif?.summary().orEmpty(), color = Studio.TextLo, fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(3f), textAlign = TextAlign.End
                )
            }
            PhotoNavBar(s, vm)
            if (s.advanced) PhotoMetaBar(s, vm)
            PreviewArea(s, vm, compare, Modifier.then(if (scrollable) Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.40f).coerceIn(220f, 380f).dp) else Modifier.weight(1.4f).fillMaxWidth()))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ vm.rotate90() }, border = BorderStroke(1.dp, Studio.Border), shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                    Icon(Icons.Filled.RotateRight, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Obróć 90°", fontSize = 12.sp)
                }
                FilterChip(
                    s.frame, { vm.setFrame(!s.frame) }, label = { Text("Biała ramka", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Studio.GreenDark, selectedLabelColor = Color.White)
                )
                Spacer(Modifier.weight(1f))
                // przytrzymaj = oryginał, puść = obróbka
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (compare) Studio.GreenDark else Color.White)
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = { compare = true; tryAwaitRelease(); compare = false })
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Compare, null, tint = if (compare) Color.White else Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Podgląd przed/po", color = if (compare) Color.White else Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            // na tablecie panele stylów i retuszu przewijają się w ograniczonej wysokości, by nie zjadać podglądu
            Column(
                if (scrollable) Modifier else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (s.advanced) {
                    StylePanel(s, vm)
                    EditorExtras(s, vm)
                } else SimpleStylePanel(s, vm)
            }
        }
    }
    if (scrollable) body(modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
    else body(modifier.fillMaxSize())
}

@Composable
private fun PreviewArea(s: UiState, vm: StudioViewModel, compare: Boolean, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0A0A)).border(1.dp, Studio.Border, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = if (compare) s.previewBefore else s.preview
        if (bmp == null) {
            Text(if (s.selected == null) "Wybierz zdjęcie z kolejki" else "Wczytywanie…", color = Studio.TextLo)
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
                val w = maxWidth
                Image(
                    bmp.asImageBitmap(), "Podgląd",
                    Modifier.fillMaxSize().pointerInput(s.selectedId) {
                        // przytrzymaj i przeciągnij, aby przesunąć kadr 10x15 (zwykłe przeciągnięcie przewija stronę)
                        detectDragGesturesAfterLongPress(onDrag = { change, drag ->
                            change.consume()
                            val k = 2f / size.width.coerceAtLeast(1)
                            vm.pan(-drag.x * k, -drag.y * k * 0.7f)
                        })
                    },
                    contentScale = ContentScale.Fit
                )
                if (s.showGrid && s.advanced) ThirdsOverlay(bmp.width, bmp.height, Modifier.fillMaxSize())
            }
        }
        if (s.previewBusy) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = Studio.Green, trackColor = Color.Transparent)
        if (compare) Badge("ORYGINAŁ", Color.Black.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.TopStart).padding(10.dp))
    }
}

@Composable
internal fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected, onClick,
        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Studio.GreenDark, selectedLabelColor = Color.White,
            containerColor = Studio.Bg, labelColor = Studio.TextMid
        ),
        border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = Studio.Border, selectedBorderColor = Studio.Green)
    )
}

@Composable
private fun StylePanel(s: UiState, vm: StudioViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importLooks(uris)
    }
    StudioCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("STYLE B&W")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BwPreset.values().filter { it.mono || it == BwPreset.ORIGINAL }.forEach { p ->
                    PresetChip(p.label, s.style.preset == p) { vm.setPreset(p) }
                }
            }
            SectionTitle("STYLE KOLOROWE")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BwPreset.values().filter { it.color }.forEach { p ->
                    PresetChip(p.label, s.style.preset == p) { vm.setPreset(p) }
                }
            }
            SectionTitle("PRESETY LIGHTROOM")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                s.looks.forEach { l -> PresetChip(l.name, s.style.look?.id == l.id) { vm.selectLook(l) } }
                OutlinedButton(
                    { picker.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Studio.TextMid), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                    Text("Importuj preset (.xmp / .lrtemplate)", fontSize = 11.sp)
                }
            }
            val look = s.style.look
            if (look != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Preset: ${look.name}" + if (look.curve != null) " • krzywa tonalna" else "",
                        color = Studio.TextMid, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (look.builtIn) Text("WBUDOWANY", color = Studio.TextLo, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    else Text("USUŃ", color = Studio.Red, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.deleteLook(look) }.padding(6.dp))
                }
            } else if (s.looks.all { it.builtIn }) {
                Text(
                    "Wskaż pliki presetów z Lightroom Classic / Camera Raw. Obsługiwane: ekspozycja, kontrast, światła, cienie, biele, czernie, nasycenie, vibrance, balans bieli, krzywa tonalna, B&W.",
                    color = Studio.TextLo, fontSize = 10.sp, lineHeight = 13.sp
                )
            }
            UserPresetsSection(s, vm)
            BoxWithConstraints {
                val two = maxWidth > 520.dp
                val p = s.style.preset
                val sliders: List<@Composable (Modifier) -> Unit> = when {
                    look != null -> listOf(
                        { m -> SliderRow("Siła presetu", s.style.strength, 0f..1f, true, m) { vm.setStrength(it) } }
                    )
                    p == BwPreset.LIGHTROOM || p == BwPreset.ORIGINAL -> emptyList()
                    else -> buildList {
                        add { m -> SliderRow("Efekt GLOW", s.style.glow, 0f..1f, true, m) { vm.setGlow(it) } }
                        add { m -> SliderRow("Kontrast", s.style.contrast, -0.5f..1f, true, m) { vm.setContrast(it) } }
                        add { m -> SliderRow("Biele / Rozświetlenie", s.style.whites, -0.5f..1f, true, m) { vm.setWhites(it) } }
                        add { m -> SliderRow("Cienie (Czerń)", s.style.shadows, -0.5f..0.5f, true, m) { vm.setShadows(it) } }
                        if (p.color) {
                            add { m -> SliderRow("Nasycenie", s.style.saturation, -1f..1f, true, m) { vm.setSaturation(it) } }
                            add { m -> SliderRow("Temperatura (chłodno ↔ ciepło)", s.style.temperature, -1f..1f, true, m) { vm.setTemperature(it) } }
                        }
                    }
                }
                if (two) {
                    Column {
                        sliders.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                pair.forEach { it(Modifier.weight(1f)) }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else Column { sliders.forEach { it(Modifier.fillMaxWidth()) } }
            }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, modifier: Modifier, onChange: (Float) -> Unit) {
    Column(modifier) {
        Row {
            Text(label, color = if (enabled) Studio.TextHi else Studio.TextLo, fontSize = 12.sp, modifier = Modifier.weight(1f))
            val pct = Math.round(value * 100f)
            Text((if (pct > 0 && range.start < 0f) "+" else "") + "$pct%", color = if (enabled) Studio.Green else Studio.TextLo, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value, onChange, valueRange = range, enabled = enabled, modifier = Modifier.height(30.dp),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Studio.Green, inactiveTrackColor = Studio.Border)
        )
    }
}

// ═══════════════════════ KOLUMNA 3: DRUK ═══════════════════════

@Composable
fun PrintColumn(s: UiState, vm: StudioViewModel, modifier: Modifier = Modifier, scrollable: Boolean = false) {
    Column(
        modifier.fillMaxSize().then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle("EKSPORT I WYDRUK • CANON SELPHY CP1500")
        StudioCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.width(120.dp).aspectRatio(if ((s.preview?.let { it.width > it.height }) == true) 1.5f else 2f / 3f)
                            .clip(RoundedCornerShape(6.dp)).background(Color(0xFF0A0A0A)).border(1.dp, Studio.Border, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        val b = s.preview
                        if (b != null) Image(b.asImageBitmap(), "Miniatura wydruku", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else Text("—", color = Studio.TextLo)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        Text("Nośnik", color = Studio.TextLo, fontSize = 10.sp)
                        Text("10x15 cm (4x6\" Postcard)", color = Studio.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Rozdzielczość", color = Studio.TextLo, fontSize = 10.sp)
                        val land = (s.preview?.let { it.width > it.height }) == true
                        Text(if (land) "300 DPI • 1800x1200 px" else "300 DPI • 1200x1800 px", color = Studio.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Ramka / podpis", color = Studio.TextLo, fontSize = 10.sp)
                        Text((if (s.frame) "ramka" else "bez ramki") + " • " + (if (s.signature) "podpis" else "bez podpisu"), color = Studio.TextHi, fontSize = 12.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Liczba kopii", color = Studio.TextHi, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton({ vm.setCopies(s.copies - 1) }, Modifier.size(36.dp).background(Studio.Bg, RoundedCornerShape(8.dp))) { Icon(Icons.Filled.Remove, "Mniej", tint = Color.White) }
                    Text("${s.copies}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(48.dp))
                    IconButton({ vm.setCopies(s.copies + 1) }, Modifier.size(36.dp).background(Studio.Bg, RoundedCornerShape(8.dp))) { Icon(Icons.Filled.Add, "Więcej", tint = Color.White) }
                }
                if (!s.advanced && s.autoPrint) Text("Auto-wydruk jest włączony (zmiana w trybie zaawansowanym)", color = Studio.Orange, fontSize = 11.sp)
                if (s.advanced) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-wydruk po imporcie", color = Studio.TextHi, fontSize = 13.sp)
                        Text("nakłada wybrany styl B&W i wysyła nowe zdjęcia do druku", color = Studio.TextLo, fontSize = 10.sp)
                    }
                    Switch(s.autoPrint, { vm.setAutoPrint(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Studio.GreenDark, checkedThumbColor = Color.White))
                }
                if (s.advanced) Row(Modifier.fillMaxWidth().clickable { vm.setSignature(!s.signature) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(s.signature, { vm.setSignature(it) }, colors = CheckboxDefaults.colors(checkedColor = Studio.Green, checkmarkColor = Color.Black))
                    Text("Dodaj podpis msphotodesign.pl", color = Studio.TextHi, fontSize = 13.sp)
                }
                Button(
                    { vm.printSelected(false) }, Modifier.fillMaxWidth().height(56.dp), enabled = s.selected != null,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Studio.Border, disabledContentColor = Studio.TextLo)
                ) {
                    Icon(Icons.Filled.Print, null); Spacer(Modifier.width(10.dp))
                    Text("DRUKUJ TERAZ (10x15 cm)", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                if (s.markedCount > 0) OutlinedButton(
                    { vm.printMarked() }, Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(2.dp, Studio.Green),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Studio.Green)
                ) {
                    Icon(Icons.Filled.Print, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("DRUKUJ ZAZNACZONE (${s.markedCount})", fontWeight = FontWeight.ExtraBold)
                }
                if (s.advanced) OutlinedButton(
                    { vm.printSelected(true) }, Modifier.fillMaxWidth().height(46.dp), enabled = s.selected != null,
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Studio.TextMid),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("Drukuj + Zapisz na dysku", fontWeight = FontWeight.SemiBold)
                }
                if (s.advanced) OutlinedButton(
                    { vm.exportSelected() }, Modifier.fillMaxWidth().height(46.dp), enabled = s.selected != null && !s.exporting,
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Studio.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(if (s.exporting) "Eksportowanie…" else "Eksportuj do JPG (bez druku)", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("KOLEJKA DRUKOWANIA", Modifier.weight(1f))
            if (s.queue.any { it.state in setOf(PrintState.DONE, PrintState.FAILED, PrintState.CANCELED) })
                Text("WYCZYŚĆ", color = Studio.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.clearFinished() }.padding(4.dp))
        }
        val listMod = if (scrollable) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxWidth()
        if (s.queue.isEmpty()) {
            Box(if (scrollable) Modifier.fillMaxWidth().height(70.dp) else listMod, contentAlignment = Alignment.Center) {
                Text("Brak wydruków w kolejce", color = Studio.TextLo, fontSize = 12.sp)
            }
        } else if (scrollable) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { s.queue.take(12).forEach { JobRow(it, vm) } }
        } else {
            LazyColumn(listMod, verticalArrangement = Arrangement.spacedBy(8.dp)) { items(s.queue.size) { JobRow(s.queue[it], vm) } }
        }
        StudioCard(pad = 10.dp) {
            Text("Wydrukowano dziś: ${s.printedToday} odbitek", color = Studio.TextHi, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        PaperCard(s, vm)
    }
}

@Composable
private fun JobRow(j: PrintJobItem, vm: StudioViewModel) {
    val color = when (j.state) {
        PrintState.DONE -> Studio.Green
        PrintState.FAILED -> Studio.Red
        PrintState.CANCELED -> Studio.TextLo
        else -> Studio.Orange
    }
    StudioCard(pad = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(j.photoName, color = Studio.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${j.copies}x", color = Studio.TextMid, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                Badge(j.state.label.uppercase(), color.copy(alpha = 0.22f), color, border = color)
                if (j.state == PrintState.QUEUED) Text("✕", color = Studio.TextMid, modifier = Modifier.clickable { vm.cancelJob(j.id) }.padding(start = 10.dp))
                RetryButton(j, vm)
            }
            LinearProgressIndicator(
                { if (j.state == PrintState.DONE) 1f else j.progress }, Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = color, trackColor = Studio.Border
            )
            if (j.note.isNotBlank()) Text(j.note, color = Studio.TextLo, fontSize = 10.sp, maxLines = 2)
        }
    }
}

// ═══════════════════════ DIALOG ŹRÓDŁA ═══════════════════════

@Composable
fun SourceDialog(s: UiState, vm: StudioViewModel) {
    val ctx = LocalContext.current
    var source by remember { mutableStateOf(s.settings.source) }
    var folder by remember { mutableStateOf<Uri?>(s.settings.folderUri) }
    var host by remember { mutableStateOf(s.settings.wifiHost) }
    var event by remember { mutableStateOf(s.settings.eventName) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {}
            folder = uri
        }
    }
    AlertDialog(
        onDismissRequest = { vm.showSourceDialog(false) },
        containerColor = Studio.Card,
        title = { Text("Źródło importu z aparatu", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SourceType.values().forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { source = t }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(source == t, { source = t })
                        Column {
                            Text(t.label, color = Studio.TextHi, fontSize = 14.sp)
                            Text(
                                when (t) {
                                    SourceType.DEMO -> "Przykładowe portrety studyjne – test bez aparatu"
                                    SourceType.FOLDER -> "Auto-import z folderu (Canon Camera Connect / czytnik kart)"
                                    SourceType.USB -> "Canon R6 Mark III kablem USB-C, tryb importu zdjęć (PTP)"
                                    SourceType.WIFI -> "PTP/IP, port 15740 – eksperymentalny"
                                }, color = Studio.TextLo, fontSize = 10.sp
                            )
                        }
                    }
                }
                if (source == SourceType.FOLDER) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton({ picker.launch(null) }, Modifier.fillMaxWidth()) {
                        Text(folder?.let { Uri.decode(it.lastPathSegment ?: it.toString()) } ?: "Wybierz folder…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (source == SourceType.WIFI) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(host, { host = it }, label = { Text("Adres IP aparatu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(event, { event = it }, label = { Text("Nazwa wydarzenia (folder zapisu)") }, placeholder = { Text("np. Wesele Ania i Tomek") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton({ vm.applySettings(ImportSettings(source, folder, host, event)) }) { Text("ZASTOSUJ", color = Studio.Green, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton({ vm.showSourceDialog(false) }) { Text("Anuluj", color = Studio.TextMid) } }
    )
}
