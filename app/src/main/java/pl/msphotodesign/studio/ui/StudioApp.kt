@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3WindowSizeClassApi::class)

package pl.msphotodesign.studio.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.msphotodesign.studio.ops.PrintMode
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

@Composable
fun StudioApp(vm: StudioViewModel, windowSize: WindowSizeClass) {
    val s by vm.state.collectAsStateWithLifecycle()
    val tablet = windowSize.widthSizeClass == WindowWidthSizeClass.Expanded
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(s.message) {
        s.message?.let { snack.showSnackbar(it); vm.consumeMessage() }
    }
    if (s.showSourceDialog) SourceDialog(s, vm)
    if (s.showSettings) SettingsSheet(s, vm)

    Scaffold(
        containerColor = Studio.Bg,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (!tablet) PhoneBottomNav(s.step, vm::setStep) }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().statusBarsPadding()) {
            Header(s, vm, tablet)
            AlertBanners(s, vm)
            if (tablet) {
                WorkflowBar(s.step, vm::setStep)
                Row(Modifier.weight(1f).fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ImportColumn(s, vm, onPhotoOpened = {}, modifier = Modifier.width(300.dp))
                    EditorColumn(s, vm, Modifier.weight(1f))
                    PrintColumn(s, vm, Modifier.width(360.dp))
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    when (s.step) {
                        0 -> ImportColumn(s, vm, onPhotoOpened = {})
                        1 -> EditorColumn(s, vm, scrollable = true)
                        else -> PrintColumn(s, vm, scrollable = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneBottomNav(step: Int, onSelect: (Int) -> Unit) {
    NavigationBar(containerColor = Studio.Card) {
        val colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Color.Black, selectedTextColor = Studio.Green,
            indicatorColor = Studio.Green, unselectedIconColor = Studio.TextMid, unselectedTextColor = Studio.TextMid
        )
        NavigationBarItem(step == 0, { onSelect(0) }, { Icon(Icons.Filled.PhotoCamera, null) }, label = { Text("1. IMPORT", fontSize = 10.sp) }, colors = colors)
        NavigationBarItem(step == 1, { onSelect(1) }, { Icon(Icons.Filled.AutoFixHigh, null) }, label = { Text("2. EDYCJA", fontSize = 10.sp) }, colors = colors)
        NavigationBarItem(step == 2, { onSelect(2) }, { Icon(Icons.Filled.Print, null) }, label = { Text("3. WYDRUK", fontSize = 10.sp) }, colors = colors)
    }
}

@Composable
private fun Header(s: UiState, vm: StudioViewModel, tablet: Boolean) {
    val ctx = LocalContext.current

    val camDot = when {
        s.camera.connected -> Studio.Green
        s.camera.busy -> Studio.Orange
        else -> Studio.Red
    }
    val camDetail = buildString {
        append(s.camera.label)
        s.camera.battery?.let { append(" · 🔋 $it%") }
    }
    val cam: @Composable (Modifier) -> Unit = { m ->
        StatusPill("APARAT", "Canon EOS R6 Mark III", camDetail, camDot, m) { vm.showSourceDialog(true) }
    }

    val (pDot, pText) = printerPill(s)
    val prn: @Composable (Modifier) -> Unit = { m ->
        StatusPill("DRUKARKA", "Canon SELPHY CP1500", pText, pDot, m) {
            if (s.ops.kiosk) Unit // w trybie kiosk pigułka nie otwiera ustawień ani systemowych ustawień druku
            else if (s.ops.printMode == PrintMode.IPP) vm.showSettings(true) else runCatching { ctx.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    if (tablet) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandLogo(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1.4f)) {
                cam(Modifier); prn(Modifier)
            }
            Row(Modifier.weight(0.8f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (!s.ops.kiosk) ModeToggle(s.advanced, vm::setAdvanced)
                if (s.advanced || s.ops.kiosk) SettingsButton(s, vm)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(Modifier.weight(1f), compact = true)
                if (s.advanced || s.ops.kiosk) SettingsButton(s, vm)
            }
            if (!s.ops.kiosk) ModeToggle(s.advanced, vm::setAdvanced, Modifier.fillMaxWidth(), fill = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cam(Modifier.weight(1f)); prn(Modifier.weight(1f))
            }
        }
    }
}
