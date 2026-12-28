@file:OptIn(ExperimentalMaterial3Api::class)

package pl.msphotodesign.studio.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.ops.PrintMode
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Wybór folderu z flagami zapisu i trwałego uprawnienia (pendrive OTG, dostawcy chmury). */
private class OpenBackupTree : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent = super.createIntent(context, input).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
    )
}

@Composable
fun SettingsSheet(s: UiState, vm: StudioViewModel) {
    ModalBottomSheet(
        onDismissRequest = { vm.showSettings(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Studio.Card
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("USTAWIENIA", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 2.sp)
            ScreenSection(s, vm)
            KioskSection(s, vm)
            PrintSection(s, vm)
            StatsSection(s, vm)
            BackupSection(s, vm)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Studio.Bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.4.sp)
        content()
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Studio.TextHi, fontSize = 13.sp)
            Text(sub, color = Studio.TextLo, fontSize = 10.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Studio.GreenDark, checkedThumbColor = Color.White))
    }
}

@Composable
private fun ScreenSection(s: UiState, vm: StudioViewModel) = Section("EKRAN") {
    SwitchRow("Nie wygaszaj ekranu", "ekran pozostaje włączony, gdy aplikacja jest na wierzchu", s.ops.keepScreenOn, vm::setKeepScreenOn)
}

@Composable
private fun KioskSection(s: UiState, vm: StudioViewModel) = Section("TRYB KIOSK") {
    Text(
        "Przypina ekran (blokuje przyciski systemowe i Wstecz). Wyjście: przytrzymaj ikonę kłódki w nagłówku" +
            if (s.ops.hasPin) " i podaj PIN." else ".", color = Studio.TextLo, fontSize = 11.sp
    )
    var pin by remember { mutableStateOf("") }
    if (s.ops.hasPin) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PIN ustawiony", color = Studio.Green, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton({ vm.clearPin() }) { Text("Usuń PIN", color = Studio.TextMid) }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text("PIN (4 cyfry, opcjonalnie)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.weight(1f)
            )
            OutlinedButton({ vm.setPin(pin); pin = "" }, enabled = pin.length == 4) { Text("Ustaw") }
        }
    }
    Button(
        { vm.setKiosk(true) }, Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
    ) { Text("WŁĄCZ TRYB KIOSK", fontWeight = FontWeight.Bold) }
}

@Composable
private fun PrintSection(s: UiState, vm: StudioViewModel) = Section("TRYB DRUKU") {
    PrintMode.values().forEach { m ->
        Row(Modifier.fillMaxWidth().clickable { vm.setPrintMode(m) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(s.ops.printMode == m, { vm.setPrintMode(m) })
            Text(m.label, color = Studio.TextHi, fontSize = 13.sp)
        }
    }
    if (s.ops.printMode == PrintMode.IPP) {
        Text(
            "Eksperymentalne: druk IPP wprost do SELPHY CP1500 (AirPrint/Mopria) bez okna systemowego. " +
                "Gdy IPP zawiedzie, aplikacja automatycznie użyje okna systemowego.", color = Studio.Orange, fontSize = 11.sp
        )
        var addr by remember(s.ops.ippAddress) { mutableStateOf(s.ops.ippAddress) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                addr, { addr = it }, label = { Text("Adres drukarki (np. 192.168.1.50)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.weight(1f)
            )
            OutlinedButton({ vm.setIppAddress(addr.trim()) }, enabled = addr.trim() != s.ops.ippAddress) { Text("Zapisz") }
        }
        OutlinedButton({ vm.discoverPrinters() }, Modifier.fillMaxWidth(), enabled = !s.discovering) {
            Text(if (s.discovering) "Szukam drukarek w sieci…" else "Szukaj drukarek (mDNS)")
        }
        s.discoveredPrinters.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { vm.setIppAddress(p.address) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Studio.TextHi, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.address, color = Studio.TextLo, fontSize = 10.sp)
                }
                Text("WYBIERZ", color = Studio.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        s.printer?.let { Text("Stan: ${it.detail}" + (it.model?.let { m -> " • $m" } ?: ""), color = if (it.health.ok) Studio.Green else Studio.Red, fontSize = 12.sp) }
    }
}

@Composable
private fun StatsSection(s: UiState, vm: StudioViewModel) = Section("WYDARZENIE, STATYSTYKI I PAPIER") {
    Text("Wydarzenie: " + s.settings.eventName.ifBlank { "(bez nazwy)" }, color = Studio.TextHi, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    StatsPanel(s)
    var name by remember { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("Nazwa nowego wydarzenia") }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedButton({ vm.startNewEvent(name); name = "" }, enabled = name.isNotBlank()) { Text("Nowe") }
    }
    TextButton({ confirmReset = true }) { Text("Zeruj statystyki tego wydarzenia", color = Studio.Red) }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false }, containerColor = Studio.Card,
        title = { Text("Zerować statystyki?", color = Color.White) },
        text = { Text("Liczniki bieżącego wydarzenia zostaną wyzerowane. Zdjęcia i kopie pozostają.", color = Studio.TextMid) },
        confirmButton = { TextButton({ vm.resetStats(); confirmReset = false }) { Text("ZERUJ", color = Studio.Red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Anuluj", color = Studio.TextMid) } }
    )

    Spacer(Modifier.height(4.dp))
    Text("Kaseta papieru SELPHY: ${s.paper.remaining} / ${s.paper.capacity} odbitek", color = Studio.TextHi, fontSize = 13.sp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pojemność kasety (RP-108 = 108)", color = Studio.TextLo, fontSize = 11.sp, modifier = Modifier.weight(1f))
        OutlinedButton({ vm.setPaperCapacity(s.paper.capacity - 10) }) { Text("−10") }
        Text("${s.paper.capacity}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
        OutlinedButton({ vm.setPaperCapacity(s.paper.capacity + 10) }) { Text("+10") }
    }
    Button({ vm.newCassette() }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Studio.GreenDark, contentColor = Color.White)) {
        Text("NOWA KASETA", fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BackupSection(s: UiState, vm: StudioViewModel) = Section("KOPIA ZAPASOWA") {
    val picker = rememberLauncherForActivityResult(OpenBackupTree()) { uri -> if (uri != null) vm.setBackupFolder(uri) }
    val b = s.backup
    OutlinedButton({ picker.launch(null) }, Modifier.fillMaxWidth()) {
        Text(
            s.ops.backupUri?.let { "Folder: " + Uri.decode(Uri.parse(it).lastPathSegment ?: it) } ?: "Wybierz folder (pendrive / dokumenty)…",
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
    SwitchRow("Auto-kopia", "każde nowe zdjęcie jest kopiowane w tle po imporcie", s.ops.autoBackup, vm::setAutoBackup)
    Button(
        { vm.backupNow() }, Modifier.fillMaxWidth(), enabled = s.ops.backupUri != null && !b.running,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
    ) { Text(if (b.running) "KOPIOWANIE…" else "KOPIA ZAPASOWA TERAZ", fontWeight = FontWeight.Bold) }
    if (b.running || b.total > 0) {
        LinearProgressIndicator({ b.progress }, Modifier.fillMaxWidth().height(4.dp), color = Studio.Green, trackColor = Studio.Border)
        Text(
            "Skopiowano ${b.copied}, pominięto ${b.skipped}, błędy ${b.failed} (z ${b.total})",
            color = Studio.TextMid, fontSize = 11.sp
        )
    }
    b.finishedAt?.let { Text("Ostatnia kopia: " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it)), color = Studio.TextLo, fontSize = 11.sp) }
    b.lastError?.let { Text(it, color = Studio.Red, fontSize = 11.sp) }
}
