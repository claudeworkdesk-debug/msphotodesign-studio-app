@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package pl.msphotodesign.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import pl.msphotodesign.studio.print.PrintController
import pl.msphotodesign.studio.ui.StudioApp
import pl.msphotodesign.studio.ui.StudioTheme
import pl.msphotodesign.studio.vm.StudioViewModel

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PrintController.attach(this)
        setContent {
            StudioTheme {
                StudioApp(vm, calculateWindowSizeClass(this))
            }
        }
    }

    override fun onDestroy() {
        PrintController.detach(this)
        super.onDestroy()
    }
}
