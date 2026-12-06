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

/// The five tabs. "Ajustes" is not one of them (S5, D1): it is a pushed route opened from the gear on each tab.
enum AppTab: Hashable {
    case home, calendar, nutrition, movement, motivation
}

enum AppRoute: Hashable {
    case settings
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
    var calendarPath: [AppRoute] = []
    var nutritionPath: [AppRoute] = []
    var movementPath: [AppRoute] = []
    var motivationPath: [AppRoute] = []

    func path(for tab: AppTab) -> [AppRoute] {
        switch tab {
        case .home: homePath
        case .calendar: calendarPath
        case .nutrition: nutritionPath
        case .movement: movementPath
        case .motivation: motivationPath
        }
    }

    func setPath(_ path: [AppRoute], for tab: AppTab) {
        switch tab {
        case .home: homePath = path
        case .calendar: calendarPath = path
        case .nutrition: nutritionPath = path
        case .movement: movementPath = path
        case .motivation: motivationPath = path
        }
    }

    func push(_ route: AppRoute, on tab: AppTab) {
        setPath(path(for: tab) + [route], for: tab)
    }

    func pop(on tab: AppTab) {
        var current = path(for: tab)
        if !current.isEmpty { current.removeLast() }
        setPath(current, for: tab)
    }

    /// "Ajustes" from the gear on the current tab: pushed on that tab's stack, back returns to the tab.
    func openSettings() { push(.settings, on: tab) }

    /// "Infusiones" (S10): from the card at the top of the Menús tab.
    func openInfusions() { nutritionPath.append(.infusions) }

    /// "Cuándo consultar" (WEL-1): a secondary entry on Home.
    func openHelpFromHome() { homePath.append(.help) }

    /// "Cuándo consultar" (WEL-1) from Settings, on the stack Settings was opened on.
    func openHelpFromSettings() { push(.help, on: tab) }

    /// "Recordatorios" from a tap on a reminder notification: Home, with Settings and then the reminders screen
    /// on top, so back walks Recordatorios, Ajustes, Hoy.
    func openRemindersFromNotification() {
        tab = .home
        homePath = [.settings, .reminders]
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
            NavigationStack(path: pathBinding(.home)) {
                HomeScreen(
                    model: home,
                    notes: homeNotes,
                    onCheckIn: { router.push(.checkIn, on: .home) },
                    onOpenExport: { router.push(.export, on: .home) },
                    onOpenHelp: { router.openHelpFromHome() },
                    onOpenSettings: { router.push(.settings, on: .home) }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in destination(route, on: .home) }
            }
            .tabItem { Label(L10n.string(.nav_home), systemImage: "sun.horizon") }
            .tag(AppTab.home)

            NavigationStack(path: pathBinding(.calendar)) {
                CalendarScreen(model: calendar, notes: calendarNotes, onOpenSettings: { router.push(.settings, on: .calendar) })
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { route in destination(route, on: .calendar) }
            }
            .tabItem { Label(L10n.string(.nav_calendar), systemImage: "calendar") }
            .tag(AppTab.calendar)

            NavigationStack(path: pathBinding(.nutrition)) {
                NutritionScreen(
                    model: nutrition,
                    onOpenInfusions: { router.openInfusions() },
                    onOpenSettings: { router.push(.settings, on: .nutrition) }
                )
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { route in destination(route, on: .nutrition) }
            }
            .tabItem { Label(L10n.string(.nav_nutrition), systemImage: "fork.knife") }
            .tag(AppTab.nutrition)

            NavigationStack(path: pathBinding(.movement)) {
                MovementScreen(
                    model: movement,
                    onCheckIn: {
                        router.tab = .home
                        router.homePath = [.checkIn]
                    },
                    onOpenSettings: { router.push(.settings, on: .movement) }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in destination(route, on: .movement) }
            }
            .tabItem { Label(L10n.string(.nav_movement), systemImage: "figure.mind.and.body") }
            .tag(AppTab.movement)

            NavigationStack(path: pathBinding(.motivation)) {
                MotivationScreen(onOpenSettings: { router.push(.settings, on: .motivation) })
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { route in destination(route, on: .motivation) }
            }
            .tabItem { Label(L10n.string(.nav_motivation), systemImage: "star") }
            .tag(AppTab.motivation)
        }
        .tint(Color.mPrimary)
        .onChange(of: app.remindersRequested, initial: true) { _, requested in
            guard requested else { return }
            router.openRemindersFromNotification()
            app.remindersOpened()
        }
    }

    /// The navigation path of one tab, read and written through the router.
    private func pathBinding(_ tab: AppTab) -> Binding<[AppRoute]> {
        Binding(get: { router.path(for: tab) }, set: { router.setPath($0, for: tab) })
    }

    /// Pushed screens hide the tab bar, like Android's full-screen destinations. They open on the stack of [tab].
    @ViewBuilder private func destination(_ route: AppRoute, on tab: AppTab) -> some View {
        let pop: () -> Void = { router.pop(on: tab) }
        Group {
            switch route {
            case .settings:
                SettingsScreen(
                    model: settings,
                    onEditProfile: { router.push(.editProfile, on: tab) },
                    onReadConsent: { router.push(.consentReview, on: tab) },
                    onOpenExport: { router.push(.export, on: tab) },
                    onOpenReminders: { router.push(.reminders, on: tab) },
                    onOpenHelp: { router.push(.help, on: tab) },
                    onBack: pop
                )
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
                    router.push(.reminderExport, on: tab)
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
