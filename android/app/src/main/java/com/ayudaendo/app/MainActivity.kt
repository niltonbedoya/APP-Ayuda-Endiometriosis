package com.ayudaendo.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ayudaendo.app.ui.navigation.MareaApp
import com.ayudaendo.app.ui.theme.MareaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MareaApplication
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            MareaTheme {
                MareaApp(container = app.container, versionName = versionName, onDataErased = ::restartAfterErase)
            }
        }
    }

    /** The old graph holds a closed database: build a new one and start over at the consent gate. */
    private fun restartAfterErase() {
        (application as MareaApplication).resetContainer()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }
}
