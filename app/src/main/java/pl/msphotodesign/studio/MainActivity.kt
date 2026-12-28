@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package pl.msphotodesign.studio

import android.app.ActivityManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.msphotodesign.studio.print.PrintController
import pl.msphotodesign.studio.ui.StudioApp
import pl.msphotodesign.studio.ui.StudioTheme
import pl.msphotodesign.studio.vm.StudioViewModel

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    /** W trybie kiosk przycisk Wstecz jest pochłaniany. */
    private val blockBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PrintController.attach(this)
        onBackPressedDispatcher.addCallback(this, blockBack)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.state.map { it.ops.keepScreenOn to it.ops.kiosk }.distinctUntilChanged().collect { (keepOn, kiosk) -> applyOps(keepOn, kiosk) }
            }
        }
        setContent {
            StudioTheme {
                StudioApp(vm, calculateWindowSizeClass(this))
            }
        }
    }

    /** Ekran zawsze włączony (ustawienie) oraz przypinanie ekranu startLockTask()/stopLockTask() w trybie kiosk. */
    private fun applyOps(keepOn: Boolean, kiosk: Boolean) {
        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        blockBack.isEnabled = kiosk
        val locked = (getSystemService(ACTIVITY_SERVICE) as ActivityManager).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        runCatching { if (kiosk && !locked) startLockTask() else if (!kiosk && locked) stopLockTask() }
    }

    override fun onResume() {
        super.onResume()
        // po wznowieniu przywracamy przypięcie, jeśli system je zdjął, a kiosk nadal włączony
        vm.state.value.ops.let { applyOps(it.keepScreenOn, it.kiosk) }
    }

    override fun onStop() {
        vm.flush()
        super.onStop()
    }

    override fun onDestroy() {
        PrintController.detach(this)
        super.onDestroy()
    }
}
