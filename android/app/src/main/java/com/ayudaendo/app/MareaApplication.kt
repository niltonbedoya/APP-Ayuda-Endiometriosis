package com.ayudaendo.app

import android.app.Application
import com.ayudaendo.app.data.reminder.ReminderNotifications

class MareaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        ReminderNotifications.createChannel(this)
    }

    /** Called after "Borrar todos mis datos": the old graph holds a closed database. */
    fun resetContainer() {
        container = DefaultAppContainer(this)
    }
}
