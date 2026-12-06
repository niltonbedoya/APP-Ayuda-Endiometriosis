package com.ayudaendo.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.screens.infusions.InfusionCopy
import com.ayudaendo.shared.infusion.InfusionCatalog
import com.ayudaendo.shared.infusion.InfusionGroup
import com.ayudaendo.shared.infusion.PlantUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * S10 (decision D4): names, taste descriptions and preparation steps are es-ES resources keyed by catalog id, every
 * id has its own plant illustration, and no infusion string makes a health claim.
 */
@RunWith(AndroidJUnit4::class)
class InfusionCopyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resources = context.resources
    private val ids = InfusionCatalog.DEFAULT.infusions.map { it.id }

    @Test
    fun everyCatalogIdHasANameATasteAndThreeToFiveSteps() {
        ids.forEach { id ->
            val name = resources.getString(required("no name for $id", InfusionCopy.name(id)))
            assertTrue("blank name for $id", name.isNotBlank())
            assertTrue("the name of $id is the raw id", name != id)
            assertTrue("blank taste for $id", resources.getString(required("no taste for $id", InfusionCopy.taste(id))).isNotBlank())
            val steps = resources.getStringArray(required("no steps for $id", InfusionCopy.steps(id)))
            assertTrue("$id has ${steps.size} steps", steps.size in 3..5)
            steps.forEach { assertTrue("blank step for $id", it.isNotBlank()) }
        }
        assertEquals("names are distinct", ids.size, ids.map { resources.getString(InfusionCopy.name(it)!!) }.toSet().size)
    }

    @Test
    fun everyCatalogIdHasItsOwnIllustration() {
        ids.forEach { id ->
            val drawable = required("no illustration for $id", InfusionCopy.illustration(id))
            assertEquals("drawable", resources.getResourceTypeName(drawable))
            assertEquals("infusion_$id", resources.getResourceEntryName(drawable))
            assertNotNull("the illustration of $id does not load", context.getDrawable(drawable))
        }
        assertEquals("illustrations are distinct", ids.size, ids.map { InfusionCopy.illustration(it) }.toSet().size)
    }

    @Test
    fun everyGroupAndUnitHasCopy() {
        InfusionGroup.entries.forEach { assertTrue(resources.getString(InfusionCopy.group(it)).isNotBlank()) }
        PlantUnit.entries.forEach { unit ->
            assertTrue(resources.getString(InfusionCopy.unit(unit, 1), 1).isNotBlank())
            assertTrue(resources.getString(InfusionCopy.unit(unit, 2), 2).isNotBlank())
        }
    }

    @Test
    fun anUnknownIdHasNoCopy() {
        assertNull(InfusionCopy.name("willow_bark"))
        assertNull(InfusionCopy.taste("willow_bark"))
        assertNull(InfusionCopy.steps("willow_bark"))
        assertNull(InfusionCopy.illustration("willow_bark"))
    }

    /** WEL-6 and D4: a cup is described by moment, taste and preparation, never by an effect on the body. */
    @Test
    fun noInfusionStringMakesAHealthClaim() {
        val banned = Regex(
            "digest|depur|detox|limpie|hígado|higado|hormon|antiinflam|inflamaci|sanar|curar|benefici|propiedad|medicinal|remedio|terap|" +
                "fitoterapia|suplemento|dosis|fármaco|farmaco|aliv|calmante|relajante|dormir|sueño|adelgaz|quemagrasa",
            RegexOption.IGNORE_CASE,
        )
        val texts = mutableListOf<Pair<String, String>>()
        R.string::class.java.fields.filter { it.name.startsWith("infusion") }.forEach { texts += it.name to resources.getString(it.getInt(null)) }
        R.array::class.java.fields.filter { it.name.startsWith("infusion") }.forEach { field ->
            resources.getStringArray(field.getInt(null)).forEach { texts += field.name to it }
        }
        assertTrue("found only ${texts.size} infusion strings", texts.size > 100)
        texts.forEach { (name, text) -> assertTrue("$name: \"$text\" matches ${banned.find(text)?.value}", !banned.containsMatchIn(text)) }
    }

    private fun <T : Any> required(message: String, value: T?): T {
        assertNotNull(message, value as Any?)
        return value!!
    }
}
