package com.ayudaendo.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.ui.screens.movement.ExerciseCopy
import com.ayudaendo.shared.workout.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** P6-S1/S5: names and posture cues are es-ES resources keyed by catalog id; a new id without copy fails here. */
@RunWith(AndroidJUnit4::class)
class ExerciseCopyTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun everyCatalogIdHasANameAndTwoOrThreeCues() {
        val ids = ExerciseCatalog.DEFAULT.exercises.map { it.id }
        assertEquals(18, ids.size)
        ids.forEach { id ->
            val name = required("no name resource for $id", ExerciseCopy.name(id)).let(resources::getString)
            assertTrue("blank name for $id", name.isNotBlank())
            assertTrue("the name of $id is the raw id", name != id)
            val cues = required("no cues resource for $id", ExerciseCopy.cues(id)).let(resources::getStringArray)
            assertTrue("$id has ${cues.size} cues", cues.size in 2..3)
            cues.forEach { assertTrue("blank cue for $id", it.isNotBlank()) }
        }
        assertEquals("names are distinct", ids.size, ids.map { resources.getString(ExerciseCopy.name(it)!!) }.toSet().size)
    }

    @Test
    fun anUnknownIdHasNoCopy() {
        assertNull(ExerciseCopy.name("burpee_jump"))
        assertNull(ExerciseCopy.cues("burpee_jump"))
    }

    private fun <T : Any> required(message: String, value: T?): T {
        assertNotNull(message, value as Any?)
        return value!!
    }
}
