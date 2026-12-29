package pl.msphotodesign.studio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.ops.FilterMode
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

private val Gold = Color(0xFFFFC107)

@Composable
fun MiniChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Studio.GreenDark else Studio.Bg)
            .border(1.dp, if (selected) Studio.Green else Studio.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
        color = if (selected) Color.White else Studio.TextMid, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
    )
}

/** Zwarte pole tekstowe (zwykłe OutlinedTextField jest za wysokie na wąską kolumnę). */
@Composable
fun CompactField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    BasicTextField(
        value, onChange, modifier = modifier, singleLine = true,
        textStyle = TextStyle(color = Studio.TextHi, fontSize = 12.sp), cursorBrush = SolidColor(Color.White),
        decorationBox = { inner ->
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Studio.Bg).border(1.dp, Studio.Border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (value.isEmpty()) Text(placeholder, color = Studio.TextLo, fontSize = 12.sp, maxLines = 1)
                inner()
            }
        }
    )
}

/** Filtry kolumny importu: tryb, sortowanie, zakres godzin, wyszukiwanie po nazwie/tagu. */
@Composable
fun FilterBar(s: UiState, vm: StudioViewModel) {
    val f = s.filter
    StudioCard(pad = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterMode.values().forEach { m -> MiniChip(m.label, f.mode == m) { vm.setFilter(f.copy(mode = m)) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactField(f.query, { vm.setFilter(f.copy(query = it)) }, "Szukaj: nazwa lub tag", Modifier.weight(1f))
                MiniChip(if (f.newestFirst) "Nowe ↓" else "Stare ↑", false) { vm.setFilter(f.copy(newestFirst = !f.newestFirst)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Godziny", color = Studio.TextLo, fontSize = 11.sp)
                HourStepper(f.fromHour) { vm.setFilter(f.copy(fromHour = it)) }
                Text("–", color = Studio.TextLo, fontSize = 11.sp)
                HourStepper(f.toHour) { vm.setFilter(f.copy(toHour = it)) }
                Spacer(Modifier.weight(1f))
                if (f.active) Text(
                    "${s.visiblePhotos.size}/${s.photos.size}  WYCZYŚĆ", color = Studio.Green, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { vm.setFilter(f.copy(mode = FilterMode.ALL, fromHour = null, toHour = null, query = "")) }.padding(4.dp)
                )
            }
        }
    }
}

/** Godzina 0–23 lub brak (—); dotknięcie wartości zeruje, strzałki zmieniają o 1. */
@Composable
private fun HourStepper(value: Int?, onChange: (Int?) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(Studio.Bg).border(1.dp, Studio.Border, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹", Modifier.clickable { onChange(((value ?: 0) + 23) % 24) }.padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, fontSize = 14.sp)
        Text(
            value?.let { "%02d:00".format(it) } ?: "—", Modifier.width(42.dp).clickable { onChange(null) },
            color = if (value == null) Studio.TextLo else Studio.TextHi, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Text("›", Modifier.clickable { onChange(((value ?: 23) + 1) % 24) }.padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, fontSize = 14.sp)
    }
}

@Composable
fun StarRow(rating: Int, size: androidx.compose.ui.unit.Dp, onRate: (Int) -> Unit) {
    Row {
        for (i in 1..5) {
            Icon(
                if (i <= rating) Icons.Filled.Star else Icons.Filled.StarBorder, "Ocena $i",
                Modifier.size(size).clickable { onRate(i) }, tint = if (i <= rating) Gold else Studio.TextMid
            )
        }
    }
}

/** Nakładka na miniaturze: gwiazdki, przycisk odrzucenia i tag. Nie przechwytuje kliknięć poza swoimi kontrolkami. */
@Composable
fun ThumbMetaOverlay(p: PhotoItem, vm: StudioViewModel, modifier: Modifier = Modifier) {
    Box(modifier) {
        if (p.rejected) Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
            Badge("ODRZUCONE", Studio.Red.copy(alpha = 0.85f))
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 6.dp).size(24.dp).clip(CircleShape).background(Color(0xAA000000)).clickable { vm.toggleRejected(p.id) },
            contentAlignment = Alignment.Center
        ) { Text(if (p.rejected) "↺" else "✕", color = if (p.rejected) Studio.Green else Color.White, fontSize = 12.sp) }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x88000000)).padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (p.tag.isNotBlank()) Text(p.tag, color = Color.White, fontSize = 10.sp, maxLines = 1, fontWeight = FontWeight.SemiBold, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            StarRow(p.rating, 20.dp) { vm.setRating(p.id, it) }
        }
    }
}

private val TAG_SUGGESTIONS = listOf("Panna Młoda", "Pan Młody", "Rodzina", "Goście", "Para Młoda")

/** Ocena, odrzucenie i tag wybranego zdjęcia – w edytorze. */
@Composable
fun PhotoMetaBar(s: UiState, vm: StudioViewModel) {
    val p = s.selected ?: return
    StudioCard(pad = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StarRow(p.rating, 28.dp) { vm.setRating(p.id, it) }
                Spacer(Modifier.weight(1f))
                MiniChip(if (p.rejected) "Przywróć" else "Odrzuć", p.rejected) { vm.toggleRejected(p.id) }
            }
            var tag by remember(p.id) { mutableStateOf(p.tag) }
            CompactField(tag, { tag = it.take(40); vm.setTag(p.id, tag) }, "Tag (np. Panna Młoda)", Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TAG_SUGGESTIONS.forEach { t -> MiniChip(t, p.tag == t) { tag = if (p.tag == t) "" else t; vm.setTag(p.id, tag) } }
            }
        }
    }
}
