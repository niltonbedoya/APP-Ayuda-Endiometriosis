package com.ayudaendo.app

import android.app.Application
import com.ayudaendo.app.data.export.ExportFiles
import com.ayudaendo.app.data.reminder.ReminderNotifications
import com.ayudaendo.app.data.reminder.ReminderNotifier

class MareaApplication : Application(), AppContainerOwner {
    override lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        ReminderNotifications.createChannel(this)
        ReminderNotifier(this).createChannel()
        // R4: an export from an earlier session is temporary; the receiving app has had its chance to read it.
        runCatching { ExportFiles.deleteAll(this) }
    }

    /** Called after "Borrar todos mis datos": the old graph holds a closed database. */
    fun resetContainer() {
        container = DefaultAppContainer(this)
    }
}
