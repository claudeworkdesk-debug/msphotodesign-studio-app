@file:OptIn(ExperimentalLayoutApi::class)

package pl.msphotodesign.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.vm.StudioViewModel
import pl.msphotodesign.studio.vm.UiState

/** Presety widoczne w trybie prostym (bez suwaków): kolejność = kolejność chipów. */
val SIMPLE_PRESETS = listOf(
    BwPreset.WHITE_STUDIO, BwPreset.HIGH_CONTRAST, BwPreset.SOFT_GLOW,
    BwPreset.COLOR_NATURAL, BwPreset.COLOR_WEDDING, BwPreset.COLOR_CONTRAST, BwPreset.ORIGINAL
)

/** Wybór stylu jednym kliknięciem – bez suwaków, importu presetów i retuszu. */
@Composable
fun SimpleStylePanel(s: UiState, vm: StudioViewModel) {
    StudioCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("WYBIERZ STYL")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SIMPLE_PRESETS.forEach { p -> PresetChip(p.label, s.style.look == null && s.style.preset == p) { vm.setPreset(p) } }
                s.looks.forEach { l -> PresetChip(l.name, s.style.look?.id == l.id) { vm.selectLook(l) } }
                s.userPresets.forEach { u -> PresetChip(u.name, s.style == u.style) { vm.selectUserPreset(u) } }
            }
            Text("Dopracowanie stylu (suwaki, retusz, presety Lightroom) – w trybie ZAAWANSOWANYM.", color = Studio.TextLo, fontSize = 10.sp)
        }
    }
}
