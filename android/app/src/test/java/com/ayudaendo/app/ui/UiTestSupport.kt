package com.ayudaendo.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.ayudaendo.app.AppContainer
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomDayNoteRepository
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.fakes.FakeAgentGateway
import com.ayudaendo.app.fakes.FakeAvatarStore
import com.ayudaendo.app.fakes.FakeEraser
import com.ayudaendo.app.fakes.FakeRecordExporter
import com.ayudaendo.app.fakes.FakeReminderAlarms
import com.ayudaendo.app.fakes.FakeReminderLogExporter
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.MareaApp
import com.ayudaendo.app.ui.theme.MareaTheme
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.time.Clock
import java.time.Instant

/** Real Room repositories on an in-memory database, fakes for platform side effects. */
class TestAppContainer(override val clock: Clock = fixedClock()) : AppContainer {
    val database: AppDatabase = AppDatabase.create(ApplicationProvider.getApplicationContext<Context>(), name = null, openHelperFactory = null)
    override val checkIns = RoomCheckInRepository(database.checkInDao())
    private val roomProfiles = RoomProfileRepository(database.profileDao())
    private val roomConsents = RoomConsentRepository(database.consentDao())

    /**
     * Simulates a Keystore failure: opening the encrypted storage throws this, like production does
     * ([com.ayudaendo.app.domain.port.StorageLockedException] when the key is gone, or a temporary one).
     */
    var storageError: Exception? = null

    override val profiles: RoomProfileRepository
        get() = storageError?.let { throw it } ?: roomProfiles
    override val consents: RoomConsentRepository
        get() = storageError?.let { throw it } ?: roomConsents
    override val reminderSettings = FakeReminderSettings()
    override val reminderScheduler = FakeReminderScheduler()
    override val dataEraser = FakeEraser()
    override val nutritionPlans = RoomNutritionPlanRepository(database.nutritionPlanDao())
    override val nutritionPlanLock = Mutex()
    override val agentGateway = FakeAgentGateway()
    override val recordExporter = FakeRecordExporter()
    override val reminders = RoomPersonalReminderRepository(database.personalReminderDao())
    override val reminderLog = RoomReminderLogRepository(database.reminderLogDao())
    override val reminderAlarms = FakeReminderAlarms { reminders.getAll() }
    override val reminderExporter = FakeReminderLogExporter()
    override val dayNotes = RoomDayNoteRepository(database.dayNoteDao(), clock)
    override val avatarStore = FakeAvatarStore()

    /** Skips onboarding: current consent and a profile 22 days into the cycle. */
    fun onboarded(): TestAppContainer = apply {
        runBlocking {
            consents.save(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
            profiles.save(sampleProfile())
        }
    }
}

const val LARGE_FONT_SCALE = 2f

/** Renders [content] with the given font scale, independent of the device configuration. */
@Composable
fun WithFontScale(fontScale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), content = content)
}

fun ComposeContentTestRule.setMareaApp(
    container: AppContainer,
    fontScale: Float = 1f,
    darkTheme: Boolean = false,
    onDataErased: () -> Unit = {},
    openReminders: Boolean = false,
) {
    setContent {
        WithFontScale(fontScale) {
            MareaTheme(darkTheme = darkTheme) {
                MareaApp(container = container, versionName = "test", onDataErased = onDataErased, openReminders = openReminders)
            }
        }
    }
}

/** Room emits on its own executor, which Compose's idling does not track. */
fun ComposeContentTestRule.awaitTag(tag: String) {
    waitUntil(WAIT_MS) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
}

fun ComposeContentTestRule.awaitText(text: String) {
    waitUntil(WAIT_MS) { onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
}

private const val WAIT_MS = 5_000L

/** S7: the node lies horizontally inside the screen (nothing pushed off the edge). */
fun SemanticsNodeInteraction.assertHorizontallyInside(rule: ComposeContentTestRule): SemanticsNodeInteraction {
    val node = fetchSemanticsNode().boundsInRoot
    val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
    assertTrue("node $node exceeds root $root", node.left >= root.left - TOLERANCE && node.right <= root.right + TOLERANCE)
    return this
}

/** S7: the node is fully contained in [container] (e.g. a label inside its menu item). */
fun SemanticsNodeInteraction.assertInside(container: SemanticsNodeInteraction): SemanticsNodeInteraction {
    val inner = fetchSemanticsNode().boundsInRoot
    val outer = container.fetchSemanticsNode().boundsInRoot
    assertTrue(
        "node $inner is not inside $outer",
        inner.left >= outer.left - TOLERANCE && inner.right <= outer.right + TOLERANCE &&
            inner.top >= outer.top - TOLERANCE && inner.bottom <= outer.bottom + TOLERANCE,
    )
    return this
}

/**
 * S7: every laid-out line is inside the text's own box, nothing is ellipsized and no line was cut
 * off vertically. (`didOverflowWidth` is not used: it also flags shrink-wrapped text that fits.)
 */
fun SemanticsNodeInteraction.assertTextFits(): SemanticsNodeInteraction {
    val results = mutableListOf<TextLayoutResult>()
    fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    assertTrue("no text layout found", results.isNotEmpty())
    results.forEach { layout ->
        val text = layout.layoutInput.text
        assertFalse("text is cut off vertically: '$text'", layout.didOverflowHeight)
        (0 until layout.lineCount).forEach { line ->
            assertFalse("line $line is ellipsized: '$text'", layout.isLineEllipsized(line))
            // Line coordinates live in paragraph space (centered text is offset), so compare widths.
            val lineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue("line $line is wider than its box ($lineWidth > ${layout.size.width}): '$text'", lineWidth <= layout.size.width + TOLERANCE)
        }
    }
    return this
}

// One pixel absorbs sub-pixel rounding between glyph advances and the integer layout size.
private const val TOLERANCE = 1f
