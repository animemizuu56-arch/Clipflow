package com.affm.clipflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Pembuka hanya saat aplikasi benar-benar baru dibuka, bukan saat layar dibuat ulang.
        val fresh = savedInstanceState == null && SplashGate.enabled
        setContent {
            var splash by remember { mutableStateOf(fresh) }
            Box {
                ClipFlowApp(model)
                if (splash) Splash { splash = false }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onResume() {
        super.onResume()
        model.updater.resumed()
    }

    override fun onStop() {
        super.onStop()
        visible = false
    }

    companion object {
        var visible = false
            private set
    }
}
