package pl.msphotodesign.studio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.data.PrintJobItem
import pl.msphotodesign.studio.data.PrintState
import pl.msphotodesign.studio.ops.PaperLevel
import pl.msphotodesign.studio.ops.PrintMode
import pl.msphotodesign.studio.print.ipp.IppEndpoint
import pl.msphotodesign.studio.print.ipp.PrinterHealth
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

/** Baner ostrzeżeń (baterie, kaseta) pod nagłówkiem; krytyczne czerwone, pozostałe pomarańczowe. */
@Composable
fun AlertBanners(s: UiState, vm: StudioViewModel) {
    val alerts = s.alerts
    if (alerts.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        alerts.forEach { a ->
            val c = if (a.critical) Studio.Red else Studio.Orange
            Row(
                Modifier.fillMaxWidth().background(c.copy(alpha = 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("⚠ ${a.text}", color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("✕", color = Studio.TextMid, modifier = Modifier.clickable { vm.dismissAlert(a.key) }.padding(start = 12.dp))
            }
        }
    }
}

/** Koło zębate (Ustawienia); w trybie kiosk zastąpione kłódką wymagającą przytrzymania i ewentualnie PIN-u. */
@Composable
fun SettingsButton(s: UiState, vm: StudioViewModel) {
    var askExit by remember { mutableStateOf(false) }
    if (s.ops.kiosk) {
        Icon(
            Icons.Filled.Lock, "Przytrzymaj, aby wyjść z trybu kiosk", tint = Studio.Orange,
            modifier = Modifier.size(36.dp).padding(6.dp).pointerInput(s.ops.hasPin) {
                detectTapGestures(onLongPress = { if (s.ops.hasPin) askExit = true else vm.exitKiosk(null) })
            }
        )
        if (askExit) KioskExitDialog(vm) { askExit = false }
    } else {
        Icon(Icons.Filled.Settings, "Ustawienia", tint = Color.White, modifier = Modifier.size(40.dp).clickable { vm.showSettings(true) }.padding(8.dp))
    }
}

@Composable
private fun KioskExitDialog(vm: StudioViewModel, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Studio.Card,
        title = { Text("Wyjście z trybu kiosk", color = Color.White) },
        text = {
            OutlinedTextField(
                pin, { pin = it.filter(Char::isDigit).take(4) }, label = { Text("PIN") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = { TextButton({ if (vm.exitKiosk(pin)) onDismiss() }) { Text("WYJDŹ", color = Studio.Green, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onDismiss) { Text("Anuluj", color = Studio.TextMid) } }
    )
}

/** Kolor kropki i tekst pigułki DRUKARKA: realny stan z IPP albo (w trybie okna systemowego) stan zadań. */
fun printerPill(s: UiState): Pair<Color, String> {
    val paperNote = " • kaseta ${s.paper.remaining}/${s.paper.capacity}"
    val active = s.queue.firstOrNull { it.state == PrintState.SENDING || it.state == PrintState.DIALOG || it.state == PrintState.PREPARING }
    val failed = s.queue.firstOrNull()?.state == PrintState.FAILED
    if (s.ops.printMode == PrintMode.IPP) {
        if (IppEndpoint.parse(s.ops.ippAddress) == null) return Studio.Red to "IPP: podaj adres drukarki"
        val p = s.printer ?: return Studio.Orange to "IPP: łączenie…"
        val dot = when {
            !p.health.ok -> Studio.Red
            p.health == PrinterHealth.PRINTING -> Studio.Orange
            s.paper.level == PaperLevel.EMPTY -> Studio.Red
            s.paper.level == PaperLevel.LOW -> Studio.Orange
            else -> Studio.Green
        }
        return dot to (p.detail + paperNote)
    }
    return when {
        failed -> Studio.Red to "Błąd ostatniego wydruku"
        active != null -> Studio.Orange to "Drukowanie • ${active.photoName}"
        s.paper.level == PaperLevel.EMPTY -> Studio.Red to "Kaseta pusta" + paperNote
        s.paper.level == PaperLevel.LOW -> Studio.Orange to "Gotowa" + paperNote
        else -> Studio.Green to "Gotowa" + paperNote
    }
}

/** Przycisk "Ponów" w wierszu kolejki dla zadań przerwanych lub zakończonych błędem. */
@Composable
fun RetryButton(j: PrintJobItem, vm: StudioViewModel) {
    if (j.state == PrintState.INTERRUPTED || j.state == PrintState.FAILED) {
        Text("PONÓW", color = Studio.Green, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.clickable { vm.retryJob(j.id) }.padding(start = 10.dp))
    }
}
