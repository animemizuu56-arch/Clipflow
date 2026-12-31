package com.affm.clipflow

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    /** Benar selama pemilih video, setelan izin, atau menu bagikan terbuka di atas ClipFlow. */
    private var away = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClipFlowApp(model) }
    }

    @Deprecated("Dipakai juga oleh ActivityResultRegistry dan startActivity.")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        away = true
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onResume() {
        super.onResume()
        away = false
        model.updater.resumed()
    }

    override fun onStop() {
        super.onStop()
        visible = false
        if (!away && !isChangingConfigurations) model.left()
    }

    companion object {
        var visible = false
            private set
    }
}
