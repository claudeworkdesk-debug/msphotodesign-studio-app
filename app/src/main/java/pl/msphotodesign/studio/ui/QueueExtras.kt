@file:OptIn(ExperimentalLayoutApi::class)

package pl.msphotodesign.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

/** Dodatki kolumny importu: przełącznik "Miniatury ze stylem" i pasek akcji zaznaczania zbiorczego. */
@Composable
fun QueueExtras(s: UiState, vm: StudioViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().clickable { vm.setThumbStyled(!s.thumbStyled) }, verticalAlignment = Alignment.CenterVertically) {
            Switch(
                s.thumbStyled, { vm.setThumbStyled(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = Studio.GreenDark, checkedThumbColor = Color.White)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Miniatury ze stylem", color = Studio.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("własny styl każdego zdjęcia, liczony w tle", color = Studio.TextLo, fontSize = 10.sp)
            }
        }
        if (s.selecting) SelectionBar(s, vm)
        else Text("Przytrzymaj miniaturę, aby zaznaczyć wiele zdjęć", color = Studio.TextLo, fontSize = 10.sp)
    }
}

@Composable
private fun SelectionBar(s: UiState, vm: StudioViewModel) {
    StudioCard(pad = 8.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Zaznaczono ${s.checked.size} • styl ze zdjęcia „TERAZ”", color = Studio.TextHi,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BarButton("Zaznacz wszystkie", true) { vm.checkAll() }
                BarButton("Zastosuj styl do zaznaczonych", s.checked.isNotEmpty()) { vm.applyStyleToChecked() }
                BarButton("Wklej do zaznaczonych", s.checked.isNotEmpty() && s.clipboard != null) { vm.pasteToChecked() }
                BarButton("Anuluj", true) { vm.cancelSelecting() }
            }
        }
    }
}

@Composable
private fun BarButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick, enabled = enabled, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 10.dp),
        border = BorderStroke(1.dp, if (enabled) Studio.TextMid else Studio.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
    ) { Text(label, fontSize = 11.sp) }
}

/** Znacznik zaznaczenia w rogu miniatury w trybie zaznaczania zbiorczego. */
@Composable
fun SelectionMark(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(22.dp).clip(CircleShape).background(if (checked) Studio.Green else Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(15.dp))
    }
}
