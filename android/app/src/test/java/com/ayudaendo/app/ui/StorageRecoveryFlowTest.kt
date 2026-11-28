package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Keystore key behind the database passphrase is gone: the app offers a calm way to start over. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class StorageRecoveryFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded().apply { storageLocked = true }

    @After
    fun closeDatabase() = container.database.close()

    @Test
    fun lockedStorageShowsRecoveryInsteadOfCrashing() {
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.SCREEN)

        rule.onNodeWithText("No podemos abrir tus datos").assertIsDisplayed()
        assertTrue(rule.onAllNodes(hasTestTag(NavTags.BAR)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasTestTag(ConsentTags.ACCEPT)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun startingOverErasesThenRestartsTheApp() {
        var restarts = 0
        rule.setMareaApp(container, onDataErased = { restarts++ })
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        rule.onNodeWithTag(StorageRecoveryTags.START_OVER).performScrollTo().performClick()
        rule.waitUntil(WAIT_MS) { restarts == 1 }

        assertEquals(1, container.dataEraser.calls)
    }

    @Test
    fun recoveryFitsWithLargeText() {
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        rule.onNodeWithText("No podemos abrir tus datos", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(StorageRecoveryTags.START_OVER).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithText("Empezar de nuevo", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
