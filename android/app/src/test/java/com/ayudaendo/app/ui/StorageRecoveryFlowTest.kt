package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryTags
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The encrypted storage cannot be opened. When the key is gone the app offers a calm way to start
 * over; when the failure may be temporary it offers retrying first. Erasing always asks first.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class StorageRecoveryFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()

    @After
    fun closeDatabase() = container.database.close()

    private fun isShown(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun tapStartOver() {
        rule.onNodeWithTag(StorageRecoveryTags.START_OVER).performScrollTo().performClick()
        rule.awaitTag(StorageRecoveryTags.CONFIRM)
    }

    @Test
    fun lockedStorageShowsRecoveryInsteadOfCrashing() {
        container.storageError = StorageLockedException()
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.SCREEN)

        rule.onNodeWithText("No podemos abrir tus datos").assertIsDisplayed()
        assertTrue(!isShown(NavTags.BAR))
        assertTrue(!isShown(ConsentTags.ACCEPT))
    }

    @Test
    fun startingOverAsksFirstThenErasesAndRestarts() {
        container.storageError = StorageLockedException()
        var restarts = 0
        rule.setMareaApp(container, onDataErased = { restarts++ })
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        tapStartOver()
        assertEquals("nothing is erased before confirming", 0, container.dataEraser.calls)

        rule.onNodeWithTag(StorageRecoveryTags.CONFIRM).performClick()
        rule.waitUntil(WAIT_MS) { restarts == 1 }
        assertEquals(1, container.dataEraser.calls)
    }

    @Test
    fun cancellingTheConfirmationKeepsEverything() {
        container.storageError = StorageLockedException()
        var restarts = 0
        rule.setMareaApp(container, onDataErased = { restarts++ })
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        tapStartOver()
        rule.onNodeWithTag(StorageRecoveryTags.CANCEL).performClick()
        rule.waitForIdle()

        assertTrue(!isShown(StorageRecoveryTags.CONFIRM))
        assertEquals(0, container.dataEraser.calls)
        assertEquals(0, restarts)
    }

    @Test
    fun aTemporaryFailureSaysSoAndRetryOpensTheAppWithoutErasing() {
        container.storageError = StorageTemporarilyUnavailableException()
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.RETRY)
        rule.onNodeWithText("Ahora mismo no podemos abrir tus datos").assertIsDisplayed()

        container.storageError = null
        rule.onNodeWithTag(StorageRecoveryTags.RETRY).performScrollTo().performClick()

        rule.awaitTag(HomeTags.CHECK_IN)
        assertEquals(0, container.dataEraser.calls)
    }

    private fun assertNoActionWhileErasing(problem: Exception) {
        val gate = CompletableDeferred<Unit>()
        container.dataEraser.gate = gate
        container.storageError = problem
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        tapStartOver()
        rule.onNodeWithTag(StorageRecoveryTags.CONFIRM).performClick()
        rule.waitUntil(WAIT_MS) { container.dataEraser.calls == 1 }

        rule.onNodeWithTag(StorageRecoveryTags.RETRY).assertIsNotEnabled()
        rule.onNodeWithTag(StorageRecoveryTags.START_OVER).assertIsNotEnabled()
        gate.complete(Unit)
    }

    @Test
    fun lockedStorageDisablesBothActionsWhileErasing() = assertNoActionWhileErasing(StorageLockedException())

    @Test
    fun temporaryProblemDisablesBothActionsWhileErasing() =
        assertNoActionWhileErasing(StorageTemporarilyUnavailableException())

    @Test
    fun lockedStorageAlsoOffersRetry() {
        container.storageError = StorageLockedException()
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.RETRY)

        container.storageError = null
        rule.onNodeWithTag(StorageRecoveryTags.RETRY).performScrollTo().performClick()

        rule.awaitTag(HomeTags.CHECK_IN)
    }

    @Test
    fun recoveryFitsWithLargeText() {
        container.storageError = StorageLockedException()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(StorageRecoveryTags.START_OVER)

        rule.onNodeWithText("No podemos abrir tus datos", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        listOf(StorageRecoveryTags.START_OVER, StorageRecoveryTags.RETRY).forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
        }
        rule.onNodeWithText("Empezar de nuevo", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithText("Reintentar", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
