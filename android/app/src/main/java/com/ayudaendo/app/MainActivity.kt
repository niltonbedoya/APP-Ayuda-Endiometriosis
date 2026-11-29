package com.ayudaendo.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ayudaendo.app.data.reminder.ReminderIntents
import com.ayudaendo.app.ui.navigation.MareaApp
import com.ayudaendo.app.ui.theme.MareaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // P10-S4 (PRIV-1): the app-switcher snapshot must not show health data. FLAG_SECURE is not used, so the
        // user can still take her own screenshots. Below API 33 there is no such switch.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        val app = application as MareaApplication
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        // A tapped reminder notification opens "Recordatorios"; a recreated activity keeps its own navigation.
        val openReminders = savedInstanceState == null && intent.getBooleanExtra(ReminderIntents.EXTRA_OPEN_REMINDERS, false)
        setContent {
            MareaTheme {
                MareaApp(container = app.container, versionName = versionName, onDataErased = ::restartAfterErase, openReminders = openReminders)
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
