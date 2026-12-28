package pl.msphotodesign.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Wektorowa ikona przysłony – fallback logo marki. */
@Composable
fun ApertureIcon(modifier: Modifier = Modifier, tint: Color = Color.White, accent: Color = Studio.Green) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val sw = r * 0.09f
        drawCircle(tint, r - sw, c, style = Stroke(sw))
        for (i in 0 until 6) {
            val a = Math.toRadians(i * 60.0 - 90.0)
            val b = Math.toRadians(i * 60.0 - 90.0 + 80.0)
            val p1 = Offset(c.x + (r - sw) * cos(a).toFloat(), c.y + (r - sw) * sin(a).toFloat())
            val p2 = Offset(c.x + r * 0.34f * cos(b).toFloat(), c.y + r * 0.34f * sin(b).toFloat())
            drawLine(accent, p1, p2, strokeWidth = sw * 0.9f)
        }
        val hex = Path().apply {
            for (i in 0 until 6) {
                val a = Math.toRadians(i * 60.0 - 90.0)
                val x = c.x + r * 0.30f * cos(a).toFloat()
                val y = c.y + r * 0.30f * sin(a).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(hex, tint)
    }
}

/**
 * Logo marki: ładuje res/drawable/logo_msphotodesign.png, a gdy pliku brak – rysuje przysłonę + typografię.
 * (Zasób wyszukiwany po nazwie, więc projekt kompiluje się także bez pliku PNG.)
 */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, compact: Boolean = false) {
    val ctx = LocalContext.current
    val resId = remember { ctx.resources.getIdentifier("logo_msphotodesign", "drawable", ctx.packageName) }
    val h = if (compact) 34.dp else 42.dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (resId != 0) {
            Image(painterResource(resId), "msphotodesign.pl", Modifier.height(h), contentScale = ContentScale.Fit)
            Spacer(Modifier.width(10.dp))
            Text(
                "MOBILNE STUDIO EVENTOWE\nWESELA & PORTRETY", color = Studio.TextMid, fontSize = 9.sp,
                letterSpacing = 1.2.sp, lineHeight = 12.sp, maxLines = 2
            )
        } else {
            ApertureIcon(Modifier.size(h))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("MSPHOTODESIGN.PL", color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 15.sp else 18.sp, letterSpacing = 2.sp, maxLines = 1)
                Text("MOBILNE STUDIO EVENTOWE • WESELA & PORTRETY", color = Studio.TextMid,
                    fontSize = if (compact) 7.sp else 8.5.sp, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun StatusPill(
    title: String, value: String, detail: String, dot: Color,
    modifier: Modifier = Modifier, onClick: () -> Unit = {}
) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Studio.Card)
            .border(1.dp, Studio.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Column {
            Row {
                Text("$title: ", color = Studio.TextLo, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                Text(value, color = Studio.TextHi, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(detail, color = Studio.TextMid, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WorkflowBar(active: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val items = listOf("1. IMPORT Z APARATU", "2. EDYCJA B&W GLOW", "3. WYDRUK (SELPHY CP1500)")
    Row(modifier.fillMaxWidth().background(Studio.Card).border(BorderStroke(1.dp, Studio.Border))) {
        items.forEachIndexed { i, t ->
            val on = i == active
            Column(
                Modifier.weight(1f).clickable { onSelect(i) }
                    .background(if (on) Studio.GreenDark.copy(alpha = 0.22f) else Color.Transparent)
                    .padding(vertical = 11.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(t, color = if (on) Studio.Green else Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp, maxLines = 1)
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth(0.5f).height(2.dp).background(if (on) Studio.Green else Color.Transparent))
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.6.sp)
}

@Composable
fun StudioCard(modifier: Modifier = Modifier, pad: Dp = 12.dp, content: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(Studio.Card)
            .border(1.dp, Studio.Border, RoundedCornerShape(14.dp)).padding(pad)
    ) { content() }
}

@Composable
fun Badge(text: String, bg: Color, fg: Color = Color.White, border: Color? = null, modifier: Modifier = Modifier) {
    Text(
        text, modifier
            .clip(RoundedCornerShape(6.dp)).background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, RoundedCornerShape(6.dp)) else Modifier)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = fg, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1
    )
}

/** Przełącznik trybu interfejsu: PROSTA | ZAAWANSOWANA. */
@Composable
fun ModeToggle(advanced: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Studio.Card).border(1.dp, Studio.Border, RoundedCornerShape(50)).padding(3.dp)
    ) {
        listOf(false to "PROSTA", true to "ZAAWANSOWANA").forEach { (adv, label) ->
            val on = advanced == adv
            Text(
                label,
                (if (fill) Modifier.weight(1f) else Modifier).clip(RoundedCornerShape(50))
                    .background(if (on) Studio.GreenDark else Color.Transparent)
                    .clickable { onChange(adv) }.padding(horizontal = 12.dp, vertical = 7.dp),
                color = if (on) Color.White else Studio.TextMid, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                letterSpacing = 0.8.sp, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
