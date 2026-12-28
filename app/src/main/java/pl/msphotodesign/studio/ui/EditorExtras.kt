@file:OptIn(ExperimentalLayoutApi::class)

package pl.msphotodesign.studio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.imaging.XmpExport
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState
import kotlin.math.min
import kotlin.math.roundToInt

/** Panele edycji pod stylami: retusz portretu i prostowanie, schowek ustawień, edycja zbiorcza. */
@Composable
fun EditorExtras(s: UiState, vm: StudioViewModel) {
    val g = s.geometry
    val has = s.selected != null
    StudioCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("RETUSZ I KADR")
            ValueSlider("Wygładzanie skóry", "${(g.smooth * 100).roundToInt()}%", g.smooth, 0f..1f, has) { vm.setSmooth(it) }
            ValueSlider("Prostowanie horyzontu", "%+.1f°".format(g.straighten), g.straighten, -10f..10f, has) { vm.setStraighten(Math.round(it * 10f) / 10f) }
            Text(
                "Wygładzanie działa tylko na skórze (maska barwy, ograniczona do twarzy, jeśli system je wykryje) i zachowuje krawędzie. " +
                    "Prostowanie automatycznie kadruje, by nie było pustych rogów.",
                color = Studio.TextLo, fontSize = 10.sp, lineHeight = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    s.showGrid, { vm.setGrid(!s.showGrid) }, label = { Text("Siatka trzecich", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Studio.GreenDark, selectedLabelColor = Color.White)
                )
                if (g.straighten != 0f) TextButton({ vm.setStraighten(0f) }) { Text("Zeruj kąt", color = Studio.Green, fontSize = 12.sp) }
                if (g.smooth != 0f) TextButton({ vm.setSmooth(0f) }) { Text("Zeruj skórę", color = Studio.Green, fontSize = 12.sp) }
            }
        }
    }
    StudioCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("USTAWIENIA ZDJĘCIA")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ToolButton("Kopiuj ustawienia", has) { vm.copySettings() }
                ToolButton("Wklej ustawienia", has && s.clipboard != null) { vm.pasteSettings() }
                ToolButton("Zastosuj do wszystkich", has) { vm.applyToAll() }
            }
            Text(
                "Kopiowany jest styl i retusz (wygładzanie, prostowanie); obrót i przesunięcie kadru zostają własne dla każdego zdjęcia. " +
                    "Kilka zdjęć naraz: przytrzymaj miniaturę w kolejce.",
                color = Studio.TextLo, fontSize = 10.sp, lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun ToolButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick, enabled = enabled, modifier = Modifier.height(34.dp), shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        border = BorderStroke(1.dp, if (enabled) Studio.TextMid else Studio.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
    ) { Text(label, fontSize = 12.sp) }
}

@Composable
private fun ValueSlider(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, onChange: (Float) -> Unit) {
    Column {
        Row {
            Text(label, color = if (enabled) Studio.TextHi else Studio.TextLo, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = if (enabled) Studio.Green else Studio.TextLo, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value, onChange, valueRange = range, enabled = enabled, modifier = Modifier.height(30.dp),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Studio.Green, inactiveTrackColor = Studio.Border)
        )
    }
}

/** Sekcja "Moje presety" w panelu stylów: chipy, zapis aktualnego stylu, usuwanie i eksport .xmp. */
@Composable
fun UserPresetsSection(s: UiState, vm: StudioViewModel) {
    var dialog by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportXmp(uri)
    }
    val active = s.userPresets.firstOrNull { it.style == s.style }
    SectionTitle("MOJE PRESETY")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        s.userPresets.forEach { p -> PresetChip(p.name, p.id == active?.id) { vm.selectUserPreset(p) } }
        ToolButton("Zapisz jako preset", s.selected != null) { dialog = true }
        ToolButton("Eksportuj do .xmp", s.selected != null) { export.launch(XmpExport.fileName(vm.currentStyleName())) }
    }
    if (active != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Preset użytkownika: ${active.name}", color = Studio.TextMid, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("USUŃ", color = Studio.Red, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.deleteUserPreset(active) }.padding(6.dp))
        }
    }
    Text(XmpExport.LIMITS, color = Studio.TextLo, fontSize = 10.sp, lineHeight = 13.sp)
    if (dialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Zapisz jako preset") },
            text = {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nazwa presetu") }, singleLine = true)
            },
            confirmButton = {
                TextButton({ vm.saveUserPreset(name); dialog = false }, enabled = name.isNotBlank()) {
                    Text("ZAPISZ", color = Studio.Green, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton({ dialog = false }) { Text("Anuluj", color = Studio.TextMid) } }
        )
    }
}

/** Siatka "trzecich" nałożona na obraz [bmpW]x[bmpH] dopasowany (Fit) do własnych wymiarów. Nie wchodzi do eksportu. */
@Composable
fun ThirdsOverlay(bmpW: Int, bmpH: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val k = min(size.width / bmpW, size.height / bmpH)
        val w = bmpW * k
        val h = bmpH * k
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val color = Color.White.copy(alpha = 0.6f)
        val stroke = 1.dp.toPx()
        for (i in 1..2) {
            val x = left + w * i / 3f
            val y = top + h * i / 3f
            drawLine(color, Offset(x, top), Offset(x, top + h), stroke)
            drawLine(color, Offset(left, y), Offset(left + w, y), stroke)
        }
    }
}
