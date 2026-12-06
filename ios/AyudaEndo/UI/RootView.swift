import SwiftUI

// The app's navigation, mirroring Android `MareaApp`/`MareaNavHost`: the gate first (storage, then consent v5, then
// the profile), then five tabs. The export, the check-in, the profile editor and the consent review are pushed
// screens, and so is "Cuándo consultar" (WEL-1).

/// The root of the window. Keyed on [AppModel.generation], so after an erase every model is rebuilt on the fresh
/// data stack and the gate starts over (the consent shows again).
struct RootView: View {
    let app: AppModel

    var body: some View {
        GateView(app: app, dependencies: app.dependencies)
            .id(app.generation)
    }
}

private struct GateView: View {
    let app: AppModel
    let dependencies: AppDependencies
    @State private var gate: AppGateModel

    init(app: AppModel, dependencies: AppDependencies) {
        self.app = app
        self.dependencies = dependencies
        _gate = State(initialValue: AppGateModel(consents: dependencies.consents, profiles: dependencies.profiles))
    }

    var body: some View {
        ZStack {
            Color.mBackground.ignoresSafeArea()
            content
        }
        .task(id: gate.attempt) { await gate.run() }
    }

    @ViewBuilder private var content: some View {
        switch gate.gate {
        case nil:
            // The gate is being checked: a calm, empty background (no flash of the wrong screen).
            Color.clear
        case .storageLocked?:
            StorageRecoveryScreen(model: recoveryModel(), problem: .locked) { gate.retry() }
        case .storageUnavailable?:
            StorageRecoveryScreen(model: recoveryModel(), problem: .temporary) { gate.retry() }
        case .consentRequired?:
            ConsentScreen(model: ConsentModel(consents: dependencies.consents, clock: dependencies.clock), mode: .gate)
        case .profileRequired?:
            ProfileScreen(model: ProfileModel(profiles: dependencies.profiles, clock: dependencies.clock), onBack: nil)
        case .ready?:
            MainTabView(app: app, dependencies: dependencies)
        }
    }

    private func recoveryModel() -> StorageRecoveryModel {
        let app = self.app
        return StorageRecoveryModel(eraser: dependencies.eraser) { app.dataErased() }
    }
}

// MARK: - Tabs

enum AppTab: Hashable {
    case home, calendar, nutrition, movement, settings
}

enum AppRoute: Hashable {
    case checkIn
    case editProfile
    case consentReview
    case export
    case help
    case reminders
    case reminderExport
    /// "Infusiones" (S10): a static, offline section reached from the Menús tab, never a tab itself.
    case infusions
}

/// Tab selection and one navigation path per tab.
@MainActor
@Observable
final class AppRouter {
    var tab: AppTab = .home
    var homePath: [AppRoute] = []
    var nutritionPath: [AppRoute] = []
    var settingsPath: [AppRoute] = []

    /// "Infusiones" (S10): from the card at the top of the Menús tab.
    func openInfusions() { nutritionPath.append(.infusions) }

    /// "Cuándo consultar" (WEL-1): a secondary entry on Home.
    func openHelpFromHome() { homePath.append(.help) }

    /// "Cuándo consultar" (WEL-1) from Settings.
    func openHelpFromSettings() { settingsPath.append(.help) }

    /// "Recordatorios" from a tap on a reminder notification: Settings, with the reminders screen on top.
    func openRemindersFromNotification() {
        tab = .settings
        settingsPath = [.reminders]
    }
}

private struct MainTabView: View {
    let app: AppModel
    let dependencies: AppDependencies
    @State private var router = AppRouter()
    @State private var home: HomeModel
    @State private var calendar: CalendarModel
    @State private var homeNotes: DayNoteModel
    @State private var calendarNotes: DayNoteModel
    @State private var nutrition: NutritionModel
    @State private var movement: MovementModel
    @State private var settings: SettingsModel

    init(app: AppModel, dependencies: AppDependencies) {
        self.app = app
        self.dependencies = dependencies
        _home = State(initialValue: HomeModel(profiles: dependencies.profiles, checkIns: dependencies.checkIns, clock: dependencies.clock))
        _calendar = State(initialValue: CalendarModel(checkIns: dependencies.checkIns, dayNotes: dependencies.dayNotes, clock: dependencies.clock))
        _homeNotes = State(initialValue: DayNoteModel(notes: dependencies.dayNotes))
        _calendarNotes = State(initialValue: DayNoteModel(notes: dependencies.dayNotes))
        _nutrition = State(initialValue: NutritionModel(dependencies: dependencies))
        _movement = State(initialValue: MovementModel(dependencies: dependencies))
        _settings = State(initialValue: SettingsModel(dependencies: dependencies) { app.dataErased() })
    }

    var body: some View {
        @Bindable var bindable = router
        TabView(selection: $bindable.tab) {
            NavigationStack(path: $bindable.homePath) {
                HomeScreen(
                    model: home,
                    notes: homeNotes,
                    onCheckIn: { router.homePath.append(.checkIn) },
                    onOpenExport: { router.homePath.append(.export) },
                    onOpenHelp: { router.openHelpFromHome() }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    destination(route, pop: { if !router.homePath.isEmpty { router.homePath.removeLast() } })
                }
            }
            .tabItem { Label(L10n.string(.nav_home), systemImage: "sun.horizon") }
            .tag(AppTab.home)

            NavigationStack {
                CalendarScreen(model: calendar, notes: calendarNotes)
                    .toolbar(.hidden, for: .navigationBar)
            }
            .tabItem { Label(L10n.string(.nav_calendar), systemImage: "calendar") }
            .tag(AppTab.calendar)

            NavigationStack(path: $bindable.nutritionPath) {
                NutritionScreen(model: nutrition, onOpenInfusions: { router.openInfusions() })
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { route in
                        destination(route, pop: { if !router.nutritionPath.isEmpty { router.nutritionPath.removeLast() } })
                    }
            }
            .tabItem { Label(L10n.string(.nav_nutrition), systemImage: "fork.knife") }
            .tag(AppTab.nutrition)

            NavigationStack {
                MovementScreen(model: movement) {
                    router.tab = .home
                    router.homePath = [.checkIn]
                }
                .toolbar(.hidden, for: .navigationBar)
            }
            .tabItem { Label(L10n.string(.nav_movement), systemImage: "figure.mind.and.body") }
            .tag(AppTab.movement)

            NavigationStack(path: $bindable.settingsPath) {
                SettingsScreen(
                    model: settings,
                    onEditProfile: { router.settingsPath.append(.editProfile) },
                    onReadConsent: { router.settingsPath.append(.consentReview) },
                    onOpenExport: { router.settingsPath.append(.export) },
                    onOpenReminders: { router.settingsPath.append(.reminders) },
                    onOpenHelp: { router.openHelpFromSettings() }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    destination(route, pop: { if !router.settingsPath.isEmpty { router.settingsPath.removeLast() } })
                }
            }
            .tabItem { Label(L10n.string(.nav_settings), systemImage: "gearshape") }
            .tag(AppTab.settings)
        }
        .tint(Color.mPrimary)
        .onChange(of: app.remindersRequested, initial: true) { _, requested in
            guard requested else { return }
            router.openRemindersFromNotification()
            app.remindersOpened()
        }
    }

    /// Pushed screens hide the tab bar, like Android's full-screen destinations.
    @ViewBuilder private func destination(_ route: AppRoute, pop: @escaping () -> Void) -> some View {
        Group {
            switch route {
            case .checkIn:
                CheckInScreen(model: checkInModel(pop: pop), onClose: pop)
            case .editProfile:
                ProfileScreen(model: profileModel(pop: pop), onBack: pop)
            case .consentReview:
                ConsentScreen(model: ConsentModel(consents: dependencies.consents, clock: dependencies.clock), mode: .review(onBack: pop))
            case .export:
                ExportScreen(
                    model: ExportModel(checkIns: dependencies.checkIns, clock: dependencies.clock, files: dependencies.exportFiles),
                    onBack: pop
                )
            case .help:
                HelpScreen(onBack: pop)
            case .infusions:
                InfusionsScreen(onBack: pop)
            case .reminders:
                RemindersScreen(model: RemindersModel(dependencies: dependencies), onBack: pop) {
                    router.settingsPath.append(.reminderExport)
                }
            case .reminderExport:
                ReminderExportScreen(
                    model: ReminderExportModel(log: dependencies.reminderLog, clock: dependencies.clock, files: dependencies.exportFiles),
                    onBack: pop
                )
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    /// A saved check-in closes the screen.
    private func checkInModel(pop: @escaping () -> Void) -> CheckInModel {
        let model = CheckInModel(checkIns: dependencies.checkIns, clock: dependencies.clock)
        model.onSaved = { pop() }
        return model
    }

    private func profileModel(pop: @escaping () -> Void) -> ProfileModel {
        let model = ProfileModel(profiles: dependencies.profiles, clock: dependencies.clock)
        model.onSaved = { pop() }
        return model
    }
}
