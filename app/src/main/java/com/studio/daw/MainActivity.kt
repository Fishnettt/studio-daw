package com.studio.daw

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.studio.audio.AudioEngine
import com.studio.design.StudioTheme

class MainActivity : ComponentActivity() {

    // P0 screen state is tiny, so it lives in the Activity instead of a
    // ViewModel. onStop() clears it together with the engine, which keeps the
    // button label and the real stream state in sync without extra plumbing.
    private val running = mutableStateOf(false)
    private val failed = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            StudioTheme {
                StudioScreen(
                    running = running.value,
                    failed = failed.value,
                    onToggle = ::toggleEngine,
                )
            }
        }
    }

    private fun toggleEngine() {
        if (running.value) {
            AudioEngine.stop()
            running.value = false
            failed.value = false
        } else {
            val started = AudioEngine.start()
            running.value = started
            failed.value = !started
        }
    }

    override fun onStop() {
        super.onStop()
        // Never leave the output stream open while the app is not visible.
        AudioEngine.stop()
        running.value = false
    }

    override fun onDestroy() {
        AudioEngine.stop()
        super.onDestroy()
    }
}
