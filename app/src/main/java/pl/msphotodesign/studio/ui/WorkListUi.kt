package pl.msphotodesign.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.ops.WorkList
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

/** Kółko "zaznacz do pracy" w rogu miniatury (cel dotyku 40 dp). */
@Composable
fun MarkBox(marked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).clip(CircleShape).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(26.dp).clip(CircleShape)
                .background(if (marked) Studio.Green else Color(0x99000000))
                .border(2.dp, if (marked) Studio.Green else Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) { if (marked) Text("✓", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) }
    }
}

/** Pasek nad siatką miniatur: licznik zaznaczonych i szybkie akcje. */
@Composable
fun WorkListBar(s: UiState, vm: StudioViewModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (s.markedCount > 0) "Do pracy: ${s.markedCount}" else "Do pracy: wszystkie",
            color = if (s.markedCount > 0) Studio.Green else Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        Text("ZAZNACZ WSZYSTKIE", color = Studio.TextHi, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.markAll() })
        if (s.markedCount > 0) Text("WYCZYŚĆ", color = Studio.Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.clearMarks() })
    }
}

/** Nawigacja w edycji: Poprzednie / pozycja / Następne po liście "do pracy" + zaznaczenie bieżącego zdjęcia. */
@Composable
fun PhotoNavBar(s: UiState, vm: StudioViewModel) {
    val list = s.workList
    val pos = WorkList.position(list, s.selectedId)
    val hasPrev = WorkList.step(list, s.selectedId, -1) != null
    val hasNext = WorkList.step(list, s.selectedId, 1) != null
    val cur = s.selected
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NavButton("Poprzednie", true, hasPrev) { vm.stepPhoto(-1) }
        Text(
            (pos?.let { "${it.first} / ${it.second}" } ?: "– / ${list.size}") + if (s.markedCount > 0) "  zaznaczone" else "  wszystkie",
            color = Studio.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
        )
        if (cur != null) MarkBox(cur.marked, { vm.toggleMarked(cur.id) })
        NavButton("Następne", false, hasNext) { vm.stepPhoto(1) }
    }
}

@Composable
private fun NavButton(label: String, left: Boolean, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick, enabled = enabled, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (enabled) Color.White else Studio.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Studio.TextLo),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
    ) {
        if (left) Icon(Icons.Filled.ChevronLeft, null, Modifier.size(20.dp))
        Text(label, fontSize = 12.sp)
        if (!left) Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp))
    }
}
