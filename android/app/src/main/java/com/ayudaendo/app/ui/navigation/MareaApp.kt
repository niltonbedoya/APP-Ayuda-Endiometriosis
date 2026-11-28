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
import androidx.compose.runtime.remember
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
import com.ayudaendo.app.domain.knowledge.FindKnowledgeItemUseCase
import com.ayudaendo.app.domain.knowledge.SearchKnowledgeUseCase
import com.ayudaendo.app.domain.nutrition.AcceptPlanUseCase
import com.ayudaendo.app.domain.nutrition.LoadNutritionContextUseCase
import com.ayudaendo.app.domain.nutrition.ObserveActivePlanUseCase
import com.ayudaendo.app.domain.nutrition.ObserveNutritionDisclaimersUseCase
import com.ayudaendo.app.domain.nutrition.ReplaceMealUseCase
import com.ayudaendo.app.domain.nutrition.RequestNutritionPlanUseCase
import com.ayudaendo.app.domain.nutrition.ToggleGroceryItemUseCase
import com.ayudaendo.app.domain.profile.SaveProfileUseCase
import com.ayudaendo.app.domain.report.ObserveReportSummaryUseCase
import com.ayudaendo.app.domain.report.SaveMedicalReportUseCase
import com.ayudaendo.app.domain.report.ScanReportUseCase
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.ui.screens.calendar.CalendarScreen
import com.ayudaendo.app.ui.screens.calendar.CalendarViewModel
import com.ayudaendo.app.ui.screens.checkin.CheckInEvent
import com.ayudaendo.app.ui.screens.checkin.CheckInScreen
import com.ayudaendo.app.ui.screens.checkin.CheckInViewModel
import com.ayudaendo.app.ui.screens.emergency.EmergencyRoute
import com.ayudaendo.app.ui.screens.guide.GuideActions
import com.ayudaendo.app.ui.screens.guide.GuideArticleScreen
import com.ayudaendo.app.ui.screens.guide.GuideArticleViewModel
import com.ayudaendo.app.ui.screens.guide.GuideScreen
import com.ayudaendo.app.ui.screens.guide.GuideSheetScreen
import com.ayudaendo.app.ui.screens.guide.GuideSheetViewModel
import com.ayudaendo.app.ui.screens.guide.GuideViewModel
import com.ayudaendo.app.ui.screens.home.DateChangeEffect
import com.ayudaendo.app.ui.screens.home.HomeScreen
import com.ayudaendo.app.ui.screens.home.HomeViewModel
import com.ayudaendo.app.ui.screens.movement.MovementEvent
import com.ayudaendo.app.ui.screens.movement.MovementScreen
import com.ayudaendo.app.ui.screens.movement.MovementViewModel
import com.ayudaendo.app.ui.screens.nutrition.NutritionEvent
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
import com.ayudaendo.app.ui.screens.reports.GynecologistReportRoute
import com.ayudaendo.app.ui.screens.reports.GynecologistReportViewModel
import com.ayudaendo.app.ui.screens.reports.ReportsActions
import com.ayudaendo.app.ui.screens.reports.ReportsScreen
import com.ayudaendo.app.ui.screens.reports.ReportsViewModel
import com.ayudaendo.app.ui.screens.reports.ScanEvent
import com.ayudaendo.app.ui.screens.reports.ScanReportRoute
import com.ayudaendo.app.ui.screens.reports.ScanReportViewModel
import com.ayudaendo.app.ui.screens.settings.SettingsEvent
import com.ayudaendo.app.ui.screens.settings.SettingsRoute
import com.ayudaendo.app.ui.screens.settings.SettingsViewModel
import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.model.EmergencyReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

@Serializable data object HomeDestination

@Serializable data object CalendarDestination

@Serializable data object NutritionDestination

@Serializable data object MovementDestination

@Serializable data object SettingsDestination

@Serializable data object CheckInDestination

/** Reasons travel as their stable wire names. */
@Serializable data class EmergencyDestination(val reasons: List<String>)

@Serializable data object EditProfileDestination

@Serializable data object ConsentReviewDestination

/** "Guía" (P7-S6): reached from Home and Settings, never a sixth tab (five is the bottom bar maximum, S7). */
@Serializable data object GuideDestination

/** Detail destinations, keyed by the stable content id. */
@Serializable data class GuideSheetDestination(val id: String)

@Serializable data class GuideArticleDestination(val id: String)

/** "Informes" (P9): reached from Home and Settings like the guide, never a tab. */
@Serializable data object ReportsDestination

@Serializable data object ScanReportDestination

@Serializable data object GynecologistReportDestination

private data class TopLevel(val route: Any, @StringRes val label: Int, @DrawableRes val icon: Int, val tag: String)

private val TOP_LEVEL = listOf(
    TopLevel(HomeDestination, R.string.nav_home, R.drawable.ic_home, NavTags.HOME),
    TopLevel(CalendarDestination, R.string.nav_calendar, R.drawable.ic_calendar, NavTags.CALENDAR),
    TopLevel(NutritionDestination, R.string.nav_nutrition, R.drawable.ic_food, NavTags.NUTRITION),
    TopLevel(MovementDestination, R.string.nav_movement, R.drawable.ic_movement, NavTags.MOVEMENT),
    TopLevel(SettingsDestination, R.string.nav_settings, R.drawable.ic_settings, NavTags.SETTINGS),
)

object NavTags {
    const val HOME = "nav_home"
    const val CALENDAR = "nav_calendar"
    const val NUTRITION = "nav_nutrition"
    const val MOVEMENT = "nav_movement"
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
fun MareaApp(container: AppContainer, versionName: String, onDataErased: () -> Unit) {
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
                val vm = viewModel { ConsentViewModel(container.consents, AcceptConsentUseCase(container.consents, container.clock)) }
                val record by vm.record.collectAsStateWithLifecycle()
                val acceptState by vm.acceptState.collectAsStateWithLifecycle()
                ConsentScreen(record, ConsentMode.Gate(onAccept = vm::accept, state = acceptState), insets)
            }
            AppGate.PROFILE_REQUIRED -> {
                val vm = profileViewModel(container, key = "onboarding")
                val state by vm.state.collectAsStateWithLifecycle()
                ProfileScreen(state, vm, onBack = null, contentPadding = insets)
            }
            AppGate.READY -> MainScaffold(container, versionName, onDataErased)
        }
    }
}

@Composable
private fun profileViewModel(container: AppContainer, key: String): ProfileViewModel = viewModel(key = key) {
    ProfileViewModel(container.profiles, SaveProfileUseCase(container.profiles, container.clock), container.clock)
}

@Composable
private fun MainScaffold(container: AppContainer, versionName: String, onDataErased: () -> Unit) {
    val nav = rememberNavController()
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
                state?.let {
                    HomeScreen(
                        it,
                        onCheckIn = { nav.navigate(CheckInDestination) },
                        onOpenGuide = { nav.navigate(GuideDestination) },
                        onOpenReports = { nav.navigate(ReportsDestination) },
                        contentPadding = padding,
                    )
                }
            }
            composable<CheckInDestination> {
                val vm = viewModel {
                    CheckInViewModel(SubmitCheckInUseCase(container.checkIns, container.profiles, container.clock), container.checkIns, container.clock)
                }
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.events.collect { event ->
                        when (event) {
                            is CheckInEvent.Emergency -> nav.navigate(EmergencyDestination(event.reasons.map { it.name })) {
                                popUpTo(HomeDestination)
                            }
                            CheckInEvent.Saved -> nav.popBackStack()
                        }
                    }
                }
                CheckInScreen(state, vm, onClose = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<EmergencyDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<EmergencyDestination>()
                EmergencyRoute(
                    reasons = route.reasons.map { EmergencyReason.valueOf(it) },
                    onInCare = { nav.popBackStack(HomeDestination, inclusive = false) },
                    contentPadding = padding,
                )
            }
            composable<CalendarDestination> {
                val vm = viewModel { CalendarViewModel(container.checkIns, container.clock) }
                val state by vm.state.collectAsStateWithLifecycle()
                CalendarScreen(state, vm, contentPadding = padding)
            }
            composable<NutritionDestination> {
                val vm = viewModel { nutritionViewModel(container) }
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.events.collect { event ->
                        when (event) {
                            // SAF-1: the same emergency screen as the check-in, whoever found the red flag.
                            is NutritionEvent.Emergency -> nav.navigate(EmergencyDestination(event.reasons.map { it.name })) {
                                popUpTo(HomeDestination)
                            }
                        }
                    }
                }
                NutritionScreen(state, vm, contentPadding = padding)
            }
            composable<MovementDestination> {
                val vm = viewModel { movementViewModel(container) }
                // "Today" follows the clock, like Home: a personalized session never carries into the next day.
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
                DateChangeEffect(onDateChanged = vm::refreshToday)
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.events.collect { event ->
                        when (event) {
                            // SAF-1: the same emergency screen as the check-in, whoever found the red flag.
                            is MovementEvent.Emergency -> nav.navigate(EmergencyDestination(event.reasons.map { it.name })) {
                                popUpTo(HomeDestination)
                            }
                        }
                    }
                }
                MovementScreen(state, vm, onCheckIn = { nav.navigate(CheckInDestination) }, contentPadding = padding)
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
                    onOpenGuide = { nav.navigate(GuideDestination) },
                    onOpenReports = { nav.navigate(ReportsDestination) },
                    contentPadding = padding,
                )
            }
            composable<EditProfileDestination> {
                val vm = profileViewModel(container, key = "edit")
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) { vm.saved.collect { nav.popBackStack() } }
                ProfileScreen(state, vm, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<ConsentReviewDestination> {
                val vm = viewModel { ConsentViewModel(container.consents, AcceptConsentUseCase(container.consents, container.clock)) }
                val record by vm.record.collectAsStateWithLifecycle()
                ConsentScreen(record, ConsentMode.Review(onBack = { nav.popBackStack() }), contentPadding = padding)
            }
            composable<GuideDestination> {
                val vm = viewModel { GuideViewModel(SearchKnowledgeUseCase(container.knowledge)) }
                val state by vm.state.collectAsStateWithLifecycle()
                val query by vm.query.collectAsStateWithLifecycle()
                val actions = remember(vm, nav) {
                    object : GuideActions {
                        override fun onQueryChange(query: String) = vm.onQueryChange(query)

                        override fun openSheet(id: String) = nav.navigate(GuideSheetDestination(id))

                        override fun openArticle(id: String) = nav.navigate(GuideArticleDestination(id))

                        override fun back() {
                            nav.popBackStack()
                        }
                    }
                }
                GuideScreen(state.copy(query = query), actions, contentPadding = padding)
            }
            composable<GuideSheetDestination> { backStackEntry ->
                val id = backStackEntry.toRoute<GuideSheetDestination>().id
                val vm = viewModel {
                    GuideSheetViewModel(FindKnowledgeItemUseCase(container.knowledge), ObserveProfileDisclaimersUseCase(container.profiles), id)
                }
                val state by vm.state.collectAsStateWithLifecycle()
                GuideSheetScreen(state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<GuideArticleDestination> { backStackEntry ->
                val id = backStackEntry.toRoute<GuideArticleDestination>().id
                val vm = viewModel { GuideArticleViewModel(FindKnowledgeItemUseCase(container.knowledge), id) }
                val state by vm.state.collectAsStateWithLifecycle()
                GuideArticleScreen(state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<ReportsDestination> {
                val vm = viewModel { ReportsViewModel(container.medicalReports) }
                val state by vm.state.collectAsStateWithLifecycle()
                val actions = remember(vm, nav) {
                    object : ReportsActions {
                        override fun scan() = nav.navigate(ScanReportDestination)

                        override fun openGynecologistReport() = nav.navigate(GynecologistReportDestination)

                        override fun delete(id: String) = vm.delete(id)

                        override fun back() {
                            nav.popBackStack()
                        }
                    }
                }
                ReportsScreen(state, actions, contentPadding = padding)
            }
            composable<ScanReportDestination> {
                val vm = viewModel {
                    ScanReportViewModel(
                        scan = ScanReportUseCase(container.textRecognizer, container.clock),
                        save = SaveMedicalReportUseCase(container.medicalReports, container.clock),
                        clock = container.clock,
                    )
                }
                val state by vm.state.collectAsStateWithLifecycle()
                LaunchedEffect(vm) { vm.events.collect { if (it == ScanEvent.Saved) nav.popBackStack() } }
                ScanReportRoute(vm, state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
            composable<GynecologistReportDestination> {
                val vm = viewModel {
                    GynecologistReportViewModel(
                        ObserveReportSummaryUseCase(container.checkIns, container.profiles),
                        container.medicalReports,
                        container.reportExporter,
                        container.clock,
                    )
                }
                val state by vm.state.collectAsStateWithLifecycle()
                GynecologistReportRoute(vm, state, onBack = { nav.popBackStack() }, contentPadding = padding)
            }
        }
    }
}

private fun nutritionViewModel(container: AppContainer): NutritionViewModel {
    val context = LoadNutritionContextUseCase(
        container.profiles,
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
        observeDisclaimers = ObserveNutritionDisclaimersUseCase(container.profiles),
    )
}

private fun movementViewModel(container: AppContainer): MovementViewModel = MovementViewModel(
    observeDay = ObserveMovementDayUseCase(container.checkIns, container.profiles, container.consents),
    defaultSession = DefaultSessionUseCase(),
    requestWorkout = RequestWorkoutUseCase(
        container.checkIns,
        container.profiles,
        container.consents,
        ObserveCycleForecastUseCase(container.profiles, container.checkIns),
        container.agentGateway,
        container.clock,
    ),
    observeDisclaimers = ObserveProfileDisclaimersUseCase(container.profiles),
    clock = container.clock,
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
