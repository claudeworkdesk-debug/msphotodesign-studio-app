package pl.msphotodesign.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import pl.msphotodesign.studio.ops.EventStats
import pl.msphotodesign.studio.ops.PaperLevel
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Panel statystyk bieżącego wydarzenia: liczniki + wykres słupkowy wydruków na godzinę. */
@Composable
fun StatsPanel(s: UiState) {
    val now = System.currentTimeMillis()
    val st = s.stats
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Zaimportowane", st.imported.toString(), Modifier.weight(1f))
            StatTile("Ocenione", s.ratedCount.toString(), Modifier.weight(1f))
            StatTile("Odbitki", st.printed.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Eksporty JPG", st.exports.toString(), Modifier.weight(1f))
            StatTile("Błędy druku", st.failed.toString(), Modifier.weight(1f), if (st.failed > 0) Studio.Red else Studio.TextHi)
            StatTile("Odbitek / godz.", "%.1f".format(Locale.US, st.perHourAverage(now)), Modifier.weight(1f))
        }
        Text("WYDRUKI NA GODZINĘ (ostatnie 12 h)", color = Studio.TextLo, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        HourlyChart(st, now)
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier, valueColor: Color = Studio.TextHi) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Studio.Bg).padding(8.dp)) {
        Text(value, color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Studio.TextLo, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun HourlyChart(st: EventStats, now: Long) {
    val bars = remember(st, now / 60_000) { st.hourly(now, 12) }
    val max = (bars.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val fmt = remember { SimpleDateFormat("HH", Locale.US) }
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val labelH = 16.dp.toPx()
        val chartH = size.height - labelH - 12.dp.toPx()
        val slot = size.width / bars.size
        val barW = slot * 0.6f
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.GRAY; textSize = 10.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        val valPaint = android.graphics.Paint(paint).apply { color = android.graphics.Color.WHITE }
        bars.forEachIndexed { i, (hour, n) ->
            val h = chartH * n / max
            val x = i * slot + (slot - barW) / 2
            val top = 12.dp.toPx() + chartH - h
            drawRoundRect(if (n > 0) Studio.Green else Studio.Border, Offset(x, if (n > 0) top else top - 2.dp.toPx()), Size(barW, if (n > 0) h else 2.dp.toPx()), CornerRadius(3.dp.toPx()))
            if (n > 0) drawContext.canvas.nativeCanvas.drawText(n.toString(), x + barW / 2, top - 3.dp.toPx(), valPaint)
            drawContext.canvas.nativeCanvas.drawText(fmt.format(Date(hour * EventStats.HOUR_MS)), x + barW / 2, size.height - 3.dp.toPx(), paint)
        }
    }
}

/** Licznik kasety SELPHY w kolumnie wydruku. */
@Composable
fun PaperCard(s: UiState, vm: StudioViewModel) {
    val p = s.paper
    val color = when (p.level) { PaperLevel.OK -> Studio.Green; PaperLevel.LOW -> Studio.Orange; PaperLevel.EMPTY -> Studio.Red }
    StudioCard(pad = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Kaseta: ${p.remaining} / ${p.capacity} odbitek", color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("NOWA KASETA", color = Studio.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { vm.newCassette() }.padding(4.dp))
            }
            LinearProgressIndicator({ p.remaining.toFloat() / p.capacity }, Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = color, trackColor = Studio.Border)
            if (p.level == PaperLevel.EMPTY) Text("Wydruk zablokowany – wymień kasetę", color = Studio.Red, fontSize = 11.sp)
        }
    }
}
