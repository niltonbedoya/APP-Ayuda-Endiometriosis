package com.ayudaendo.app.data

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.AppContainerOwner
import com.ayudaendo.app.data.reminder.ReminderDoneReceiver
import com.ayudaendo.app.data.reminder.ReminderIntents
import com.ayudaendo.app.data.reminder.ReminderRescheduleReceiver
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.TestAppContainer
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An application that hands receivers the test graph, as [com.ayudaendo.app.MareaApplication] hands its own. */
class ContainerTestApplication : Application(), AppContainerOwner {
    override val container: TestAppContainer by lazy { TestAppContainer() }
}

/** S3 end to end: the declared receivers reach the app's container and do their work off the main thread. */
@RunWith(AndroidJUnit4::class)
@Config(application = ContainerTestApplication::class)
class ReminderBroadcastTest {
    private val app = ApplicationProvider.getApplicationContext<ContainerTestApplication>()
    private val container get() = app.container
    private val today = Math.toIntExact(TODAY.toEpochDay())

    @After
    fun closeDatabase() = container.database.close()

    private fun deliver(intent: Intent, until: () -> Boolean) {
        app.sendBroadcast(intent)
        val deadline = System.currentTimeMillis() + 5_000
        while (!until() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("the broadcast had no effect", until())
    }

    @Test
    fun aRebootReschedulesEveryStoredReminder() {
        val reminder = Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME)
        runBlocking { container.reminders.save(reminder) }

        deliver(Intent(Intent.ACTION_BOOT_COMPLETED).setClass(app, ReminderRescheduleReceiver::class.java)) {
            container.reminderAlarms.scheduled.isNotEmpty()
        }

        assertEquals(mapOf("r-1" to reminder), container.reminderAlarms.scheduled)
    }

    @Test
    fun hechoFromTheNotificationWritesTheEntry() {
        runBlocking { container.reminders.save(Reminder("r-1", "Paseo", listOf(510), (1..7).toList(), AlertOffset.AT_TIME)) }
        val target = ReminderIntents.Target("r-1", today, 510, today, 510)

        deliver(ReminderIntents.done(app, target)) { runBlocking { container.reminderLog.get(target.key) } != null }

        assertEquals("Paseo", runBlocking { container.reminderLog.get(target.key) }?.name)
        assertEquals(ReminderDoneReceiver::class.java.name, ReminderIntents.done(app, target).component?.className)
    }
}
