package com.ayudaendo.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.ayudaendo.app.AppContainer
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.consent.AcceptConsentUseCase
import com.ayudaendo.app.domain.consent.ObserveAppGateUseCase
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.export.ObserveExportRowsUseCase
import com.ayudaendo.app.domain.nutrition.AcceptPlanUseCase
import com.ayudaendo.app.domain.nutrition.LoadNutritionContextUseCase
import com.ayudaendo.app.domain.nutrition.ObserveActivePlanUseCase
import com.ayudaendo.app.domain.nutrition.ReplaceMealUseCase
import com.ayudaendo.app.domain.nutrition.RequestNutritionPlanUseCase
import com.ayudaendo.app.domain.nutrition.ToggleGroceryItemUseCase
import com.ayudaendo.app.domain.profile.SaveProfileUseCase
import com.ayudaendo.app.domain.reminder.DeleteReminderUseCase
import com.ayudaendo.app.domain.reminder.ObserveReminderExportRowsUseCase
import com.ayudaendo.app.domain.reminder.MarkReminderDoneUseCase
import com.ayudaendo.app.domain.reminder.ObserveReminderDayUseCase
import com.ayudaendo.app.domain.reminder.SaveReminderUseCase
import com.ayudaendo.app.domain.reminder.UndoReminderUseCase
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.ui.screens.calendar.CalendarScreen
import com.ayudaendo.app.ui.screens.calendar.CalendarViewModel
import com.ayudaendo.app.ui.screens.checkin.CheckInEvent
import com.ayudaendo.app.ui.screens.checkin.CheckInScreen
import com.ayudaendo.app.ui.screens.checkin.CheckInViewModel
import com.ayudaendo.app.ui.screens.export.ExportRoute
import com.ayudaendo.app.ui.screens.export.ExportViewModel
import com.ayudaendo.app.ui.screens.home.DateChangeEffect
import com.ayudaendo.app.ui.screens.help.HelpRoute
import com.ayudaendo.app.ui.screens.infusions.InfusionsScreen
import com.ayudaendo.app.ui.screens.home.HomeScreen
import com.ayudaendo.app.ui.screens.home.ringDayDate
import com.ayudaendo.app.ui.screens.notes.DayNoteSheet
import com.ayudaendo.app.ui.screens.notes.DayNoteViewModel
import com.ayudaendo.app.domain.note.SaveDayNoteUseCase
import com.ayudaendo.app.ui.screens.home.HomeViewModel
import com.ayudaendo.app.ui.screens.motivation.MotivationScreen
import com.ayudaendo.app.ui.screens.movement.MovementScreen
import com.ayudaendo.app.ui.screens.movement.MovementViewModel
import com.ayudaendo.app.ui.screens.nutrition.NutritionScreen
import com.ayudaendo.app.ui.screens.nutrition.NutritionViewModel
import com.ayudaendo.app.ui.screens.onboarding.ConsentMode
import com.ayudaendo.app.ui.screens.onboarding.ConsentScreen
import com.ayudaendo.app.ui.screens.onboarding.ConsentViewModel
import com.ayudaendo.app.ui.screens.onboarding.ProfileScreen
import com.ayudaendo.app.ui.screens.onboarding.ProfileViewModel
import com.ayudaendo.app.ui.screens.recovery.StorageProblem
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryRoute
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryViewModel
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorRoute
import com.ayudaendo.app.ui.screens.reminders.ReminderExportRoute
import com.ayudaendo.app.ui.screens.reminders.ReminderExportViewModel
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorViewModel
import com.ayudaendo.app.ui.screens.reminders.RemindersRoute
import com.ayudaendo.app.ui.screens.reminders.RemindersViewModel
import com.ayudaendo.app.ui.screens.settings.SettingsEvent
import com.ayudaendo.app.ui.screens.settings.SettingsRoute
import com.ayudaendo.app.ui.screens.settings.SettingsViewModel
import com.ayudaendo.shared.consent.AppGate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable data object HomeDestination

@Serializable data object CalendarDestination

@Serializable data object NutritionDestination

@Serializable data object MovementDestination

@Serializable data object MotivationDestination

/** "Ajustes" is no tab (S5, D1): every main screen opens it from the gear in its title row, and it has a back button. */
@Serializable data object SettingsDestination

@Serializable data object CheckInDestination

@Serializable data object EditProfileDestination

@Serializable data object ConsentReviewDestination

/** "Exportar mis registros" (R4): reached from Home and Settings, never a sixth tab (five is the bottom bar maximum, S7). */
@Serializable data object ExportDestination

/** "Recordatorios" (S2, S3): reached from Settings and from a reminder notification, never a tab. */
@Serializable data object RemindersDestination

/** Add ([reminderId] null) or edit a personal reminder (S2). */
@Serializable data class ReminderEditorDestination(val reminderId: String? = null)

/** "Exportar recordatorios" (S4), opened from "Recordatorios". */
@Serializable data object ReminderExportDestination

/** "Cuándo consultar" (WEL-1): static and offline, reached from Home and Settings, never a tab. */
@Serializable data object HelpDestination

/** "Infusiones" (S10): a static, offline section reached from the Menús tab, never a tab itself. */
@Serializable data object InfusionsDestination

private data class TopLevel(val route: Any, @StringRes val label: Int, @DrawableRes val icon: Int, val tag: String)

private val TOP_LEVEL = listOf(
    TopLevel(HomeDestination, R.string.nav_home, R.drawable.ic_home, NavTags.HOME),
    TopLevel(CalendarDestination, R.string.nav_calendar, R.drawable.ic_calendar, NavTags.CALENDAR),
    TopLevel(NutritionDestination, R.string.nav_nutrition, R.drawable.ic_food, NavTags.NUTRITION),
    TopLevel(MovementDestination, R.string.nav_movement, R.drawable.ic_movement, NavTags.MOVEMENT),
    TopLevel(MotivationDestination, R.string.nav_motivation, R.drawable.ic_motivation, NavTags.MOTIVATION),
)

object NavTags {
    const val HOME = "nav_home"
    const val CALENDAR = "nav_calendar"
    const val NUTRITION = "nav_nutrition"
    const val MOVEMENT = "nav_movement"
    const val MOTIVATION = "nav_motivation"

    /** The gear that opens "Ajustes" at the top of every main screen; it is not a bar item. */
    const val SETTINGS = "nav_settings"
    const val BAR = "nav_bar"
}

class AppGateViewModel(private val observeGate: ObserveAppGateUseCase) : ViewModel() {
    private val attempts = MutableStateFlow(0)

    /** `null` while the gate is being (re)checked. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val gate: StateFlow<AppGate?> = attempts
        .flatMapLatest { attempt -> observeGate().onStart<AppGate?> { if (attempt > 0) emit(null) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Opens the storage again, e.g. after a temporary Keystore failure. */
    fun retry() {
        attempts.update { it + 1 }
    }
}

/** Root: locked-storage recovery → consent gate → profile gate → main destinations. */
@Composable
fun MareaApp(container: AppContainer, versionName: String, onDataErased: () -> Unit, openReminders: Boolean = false) {
    // Repositories are resolved inside the gate flow: opening locked storage becomes STORAGE_LOCKED, not a crash.
    val gateViewModel = viewModel { AppGateViewModel(ObserveAppGateUseCase({ container.consents }, { container.profiles })) }
    val gate by gateViewModel.gate.collectAsStateWithLifecycle()
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        when (gate) {
            null -> Box(Modifier.fillMaxSize())
            AppGate.STORAGE_LOCKED, AppGate.STORAGE_UNAVAILABLE -> {
                val vm = viewModel { StorageRecoveryViewModel(container.dataEraser) }
                StorageRecoveryRoute(
                    viewModel = vm,
                    problem = if (gate == AppGate.STORAGE_LOCKED) StorageProblem.LOCKED else StorageProblem.TEMPORARY,
                    onRetry = gateViewModel::retry,
                    onRestart = onDataErased,
                    contentPadding = insets,
                )
            }
            AppGate.CONSENT_REQUIRED -> {
                val vm = viewModel { ConsentViewModel(container.consents, AcceptConsentUseCase(container.consents, container.clock), createSavedStateHandle()) }
                val record by vm.record.collectAsStateWithLifecycle()
                val acceptState by vm.acceptState.collectAsStateWithLifecycle()
                val checked by vm.checked.collectAsStateWithLifecycle()
                ConsentScreen(record, ConsentMode.Gate(checked, vm::setChecked, vm::accept, acceptState), insets)
            }
            AppGate.PROFILE_REQUIRED -> {
                val vm = profileViewModel(container, key = "onboarding")
                val state by vm.state.collectAsStateWithLifecycle()
                ProfileScreen(state, vm, onBack = null, contentPadding = insets)
            }
            AppGate.READY -> MainScaffold(container, versionName, onDataErased, openReminders)
        }
    }
}

@Composable
private fun dayNoteViewModel(container: AppContainer, key: String): DayNoteViewModel = viewModel(key = key) {
    DayNoteViewModel(container.dayNotes, SaveDayNoteUseCase(container.dayNotes))
}

@Composable
private fun profileViewModel(container: AppContainer, key: String): ProfileViewModel = viewModel(key = key) {
    ProfileViewModel(container.profiles, SaveProfileUseCase(container.profiles, container.clock), container.clock)
}

@Composable
private fun MainScaffold(container: AppContainer, versionName: String, onDataErased: () -> Unit, openReminders: Boolean) {
    val nav = rememberNavController()
    // A tapped reminder notification opens "Recordatorios" once, above Home, so back returns to the app.
    var openedReminders by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openReminders) {
        if (openReminders && !openedReminders) {
            openedReminders = true
            nav.navigate(RemindersDestination)
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val showBar = TOP_LEVEL.any { destination?.hasRoute(it.route::class) == true }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) {
                BottomBar(Modifier.testTag(NavTags.BAR)) {
                    TOP_LEVEL.forEach { item ->
                        NavigationBarItem(
                            selected = destination?.hierarchy?.any { it.hasRoute(item.route::class) } == true,
                            onClick = { nav.navigateTopLevel(item.route) },
                            icon = { Icon(painterResource(item.icon), contentDescription = null) },
                            label = { NavLabel(stringResource(item.label)) },
                            modifier = Modifier.testTag(item.tag),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = HomeDestination, modifier = Modifier.fillMaxSize()) {
            composable<HomeDestination> {
                val vm = viewModel { HomeViewModel(ObserveCycleForecastUseCase(container.profiles, container.checkIns), container.checkIns, container.clock) }
                // "Today" follows the clock: on every return to the screen and when the date changes while it is open.
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
                DateChangeEffect(onDateChanged = vm::refreshToday)
                val state by vm.state.collectAsStateWithLifecycle()
                val notes = dayNoteViewModel(container, key = "home_notes")
                val noteState by notes.state.collectAsStateWithLifecycle()
                state?.let {
                    HomeScreen(
                        it,
                        onCheckIn = { nav.navigate(CheckInDestination) },
                        onOpenExport = { nav.navigate(ExportDestination) },
                        onOpenHelp = { nav.navigate(HelpDestination) },
                        contentPadding = padding,
                        onOpenSettings = { nav.navigate(SettingsDestination) },
                        // A ring segment is a day of the cycle: its note is the one of that date (S4).
                        onOpenDayNote = { index -> notes.open(ringDayDate(LocalDate.now(container.clock), it.dayOfCycle, index)) },
                        onOpenTodayNote = { notes.open(LocalDate.now(container.clock)) },
                    )
                }
                DayNoteSheet(noteState, notes)
            }
            composable<InfusionsDestination> {
                InfusionsScreen(onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<HelpDestination> {
                HelpRoute(onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<CheckInDestination> {
                val vm = viewModel {
                    CheckInViewModel(SubmitCheckInUseCase(container.checkIns, container.clock), container.checkIns, container.clock)
                }
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.events.collect { event ->
                        when (event) {
                            CheckInEvent.Saved -> nav.popBackStack()
                        }
                    }
                }
                CheckInScreen(state, vm, onClose = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<CalendarDestination> {
                val vm = viewModel { CalendarViewModel(container.checkIns, container.dayNotes, container.clock) }
                val state by vm.state.collectAsStateWithLifecycle()
                val notes = dayNoteViewModel(container, key = "calendar_notes")
                val noteState by notes.state.collectAsStateWithLifecycle()
                CalendarScreen(state, vm, contentPadding = padding, onEditNote = notes::open, onOpenSettings = { nav.navigate(SettingsDestination) })
                DayNoteSheet(noteState, notes)
            }
            composable<NutritionDestination> {
                val vm = viewModel { nutritionViewModel(container) }
                val state by vm.state.collectAsStateWithLifecycle()
                NutritionScreen(state, vm, contentPadding = padding, onOpenSettings = { nav.navigate(SettingsDestination) }, onOpenInfusions = { nav.navigate(InfusionsDestination) })
            }
            composable<MovementDestination> {
                val vm = viewModel { movementViewModel(container) }
                // "Today" follows the clock, like Home: a personalized session never carries into the next day.
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
                DateChangeEffect(onDateChanged = vm::refreshToday)
                val state by vm.state.collectAsStateWithLifecycle()
                MovementScreen(
                    state,
                    vm,
                    onCheckIn = { nav.navigate(CheckInDestination) },
                    contentPadding = padding,
                    onOpenSettings = { nav.navigate(SettingsDestination) },
                )
            }
            composable<MotivationDestination> {
                MotivationScreen(contentPadding = padding, onOpenSettings = { nav.navigate(SettingsDestination) })
            }
            composable<SettingsDestination> {
                val vm = viewModel {
                    SettingsViewModel(container.profiles, container.reminderSettings, container.reminderScheduler, container.dataEraser)
                }
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) { vm.events.collect { if (it == SettingsEvent.Erased) onDataErased() } }
                SettingsRoute(
                    viewModel = vm,
                    state = state,
                    versionName = versionName,
                    onEditProfile = { nav.navigate(EditProfileDestination) },
                    onReadConsent = { nav.navigate(ConsentReviewDestination) },
                    onOpenExport = { nav.navigate(ExportDestination) },
                    onOpenHelp = { nav.navigate(HelpDestination) },
                    onOpenReminders = { nav.navigate(RemindersDestination) },
                    onBack = { nav.popBackStack() },
                    contentPadding = padding,
                )
            }
            composable<RemindersDestination> {
                val vm = viewModel {
                    RemindersViewModel(
                        ObserveReminderDayUseCase(container.reminders, container.reminderLog),
                        MarkReminderDoneUseCase(container.reminders, container.reminderLog, container.clock),
                        UndoReminderUseCase(container.reminderLog, container.clock),
                        container.reminderAlarms,
                        container.clock,
                    )
                }
                val state by vm.state.collectAsStateWithLifecycle()
                RemindersRoute(
                    viewModel = vm,
                    state = state,
                    onBack = { nav.popBackStack() },
                    onAdd = { nav.navigate(ReminderEditorDestination()) },
                    onEdit = { id -> nav.navigate(ReminderEditorDestination(id)) },
                    onExport = { nav.navigate(ReminderExportDestination) },
                    contentPadding = padding,
                )
            }
            composable<ReminderEditorDestination> { entry ->
                val reminderId = entry.toRoute<ReminderEditorDestination>().reminderId
                val vm = viewModel {
                    ReminderEditorViewModel(
                        reminderId,
                        container.reminders,
                        SaveReminderUseCase(container.reminders, container.reminderAlarms),
                        DeleteReminderUseCase(container.reminders, container.reminderAlarms),
                        createSavedStateHandle(),
                    )
                }
                val state by vm.state.collectAsStateWithLifecycle()
                ReminderEditorRoute(vm, state, onClose = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<EditProfileDestination> {
                val vm = profileViewModel(container, key = "edit")
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) { vm.saved.collect { nav.popBackStack() } }
                ProfileScreen(state, vm, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<ConsentReviewDestination> {
                val vm = viewModel { ConsentViewModel(container.consents, AcceptConsentUseCase(container.consents, container.clock), createSavedStateHandle()) }
                val record by vm.record.collectAsStateWithLifecycle()
                ConsentScreen(record, ConsentMode.Review(onBack = { nav.popBackStack() }), contentPadding = padding)
            }
            composable<ReminderExportDestination> {
                val vm = viewModel { ReminderExportViewModel(ObserveReminderExportRowsUseCase(container.reminderLog), container.reminderExporter, container.clock) }
                val state by vm.state.collectAsStateWithLifecycle()
                ReminderExportRoute(vm, state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<ExportDestination> {
                val vm = viewModel { ExportViewModel(ObserveExportRowsUseCase(container.checkIns), container.recordExporter, container.clock) }
                val state by vm.state.collectAsStateWithLifecycle()
                ExportRoute(vm, state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
        }
    }
}

private fun nutritionViewModel(container: AppContainer): NutritionViewModel {
    val context = LoadNutritionContextUseCase(
        container.checkIns,
        ObserveCycleForecastUseCase(container.profiles, container.checkIns),
        container.clock,
        container.consents,
    )
    return NutritionViewModel(
        observeActive = ObserveActivePlanUseCase(container.nutritionPlans),
        requestPlan = RequestNutritionPlanUseCase(context, container.agentGateway),
        replaceMeal = ReplaceMealUseCase(context, container.agentGateway, container.nutritionPlans),
        acceptPlan = AcceptPlanUseCase(container.nutritionPlans, container.nutritionPlanLock),
        toggleGrocery = ToggleGroceryItemUseCase(container.nutritionPlans, container.nutritionPlanLock),
    )
}

private fun movementViewModel(container: AppContainer): MovementViewModel = MovementViewModel(
    observeDay = ObserveMovementDayUseCase(container.checkIns, container.consents),
    defaultSession = DefaultSessionUseCase(),
    requestWorkout = RequestWorkoutUseCase(
        container.checkIns,
        container.consents,
        ObserveCycleForecastUseCase(container.profiles, container.checkIns),
        container.agentGateway,
        container.clock,
    ),
    clock = container.clock,
    avatarStore = container.avatarStore,
)

private fun NavHostController.navigateTopLevel(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/**
 * The Material navigation bar without its 8 dp gap between items: with five destinations on a 320 dp phone each
 * item gets 64 dp instead of about 58 dp, so "Movimiento" fits at the 11 dp label floor (S7). Same container,
 * height, insets and selectable group as `NavigationBar`.
 */
@Composable
private fun BottomBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = NavigationBarDefaults.Elevation, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .defaultMinSize(minHeight = BOTTOM_BAR_HEIGHT)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

// Mirrors the container height of Material 3 `NavigationBar` (80 dp). `UiFitTest` pins the bar: every item stays
// at least 48 dp and its label fits inside it.
private val BOTTOM_BAR_HEIGHT = 80.dp

/**
 * Bottom-bar label that always stays inside its item: one line, shrinking only as much as needed
 * when the user's font scale would otherwise overflow it (never below 11 dp). The destination
 * name is still announced in full by TalkBack.
 */
@Composable
private fun NavLabel(text: String) {
    val style = MaterialTheme.typography.labelMedium
    val minSize: TextUnit = with(LocalDensity.current) { 11.dp.toSp() }
    BasicText(
        text = text,
        style = style.copy(color = LocalContentColor.current, textAlign = TextAlign.Center, lineHeight = TextUnit.Unspecified),
        maxLines = 1,
        overflow = TextOverflow.Clip,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize),
        modifier = Modifier.fillMaxWidth(),
    )
}
