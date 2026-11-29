package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * M3 (WEL-4, SAF-5 removed): onboarding and the profile ask only about the cycle. Nothing about pregnancy,
 * breastfeeding or medication is asked, in either place.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileQuestionsTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer()

    @After
    fun closeDatabase() = container.database.close()

    private fun assertNoRiskQuestion() {
        rule.onNodeWithTag(ProfileTags.LAST_PERIOD).performScrollTo()
        RETIRED_WORDS.forEach { word ->
            rule.onAllNodes(hasText(word, substring = true, ignoreCase = true), useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test
    fun onboardingAsksNothingAboutPregnancyBreastfeedingOrMedication() {
        runBlocking { container.consents.save(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH)) }
        rule.setMareaApp(container)
        rule.awaitTag(ProfileTags.SAVE)

        assertNoRiskQuestion()
    }

    @Test
    fun editingTheProfileAsksNothingAboutPregnancyBreastfeedingOrMedication() {
        container.onboarded()
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitText("Editar perfil")
        rule.onNodeWithText("Editar perfil").performScrollTo().performClick()
        rule.awaitTag(ProfileTags.SAVE)

        assertNoRiskQuestion()
    }

    private companion object {
        val RETIRED_WORDS = listOf(
            "situaciones es tu caso",
            "embaraz",
            "pecho",
            "lactancia",
            "anticoagul",
            "medicación",
            "medicamento",
            "fármaco",
        )
    }
}
