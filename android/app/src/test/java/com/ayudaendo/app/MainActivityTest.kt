package com.ayudaendo.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * P10-S4 (PRIV-1): the app-switcher snapshot never shows health data. On API 33+ the activity asks the system not to
 * take a recents screenshot; FLAG_SECURE is not used, so the user's own screenshots keep working.
 *
 * Robolectric has no shadow that records `setRecentsScreenshotEnabled`, so the framework's own test hook
 * (`ActivityClient.setActivityClientController`) swaps in a controller that records the call the activity really
 * makes and forwards every call to the controller in use. The test runs at the configured SDK (36), which is API 33+.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = MareaApplication::class)
class MainActivityTest {
    private val recentsScreenshotCalls = mutableListOf<Boolean>()
    private lateinit var setController: Method

    /** The injected instance before the test (usually none), restored afterwards. */
    private var previousKnown: Any? = null

    /** The controller the framework was really using; every call is forwarded to it. */
    private var delegate: Any? = null

    @Before
    fun recordActivityClientCalls() {
        val client = Class.forName("android.app.ActivityClient")
        val controllerType = Class.forName("android.app.IActivityClientController")
        setController = client.getMethod("setActivityClientController", controllerType)
        val singleton = client.getDeclaredField("INTERFACE_SINGLETON").apply { isAccessible = true }.get(null)
        previousKnown = singleton.javaClass.getDeclaredField("mKnownInstance").apply { isAccessible = true }.get(singleton)
        delegate = client.getDeclaredMethod("getActivityClientController").apply { isAccessible = true }.invoke(null)
        val recorder = Proxy.newProxyInstance(controllerType.classLoader, arrayOf(controllerType)) { _, method, args ->
            // Hidden signature: setRecentsScreenshotEnabled(IBinder activityToken, boolean enabled).
            if (method.name == "setRecentsScreenshotEnabled") recentsScreenshotCalls += args[1] as Boolean
            forward(method, args ?: emptyArray())
        }
        setController.invoke(null, recorder)
    }

    @After
    fun restoreActivityClient() {
        setController.invoke(null, previousKnown)
    }

    private fun forward(method: Method, args: Array<out Any?>): Any? {
        val target = delegate ?: return defaultValue(method.returnType)
        return try {
            method.invoke(target, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        else -> null
    }

    @Test
    fun theActivityDisablesTheRecentsScreenshotWhenCreated() {
        // Only created: the content is set but never composed, so no database is opened.
        Robolectric.buildActivity(MainActivity::class.java).create()

        assertEquals(listOf(false), recentsScreenshotCalls)
    }
}
