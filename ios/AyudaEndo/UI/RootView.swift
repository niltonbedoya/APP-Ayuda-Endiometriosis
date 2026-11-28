import SwiftUI

// The app's navigation, mirroring Android `MareaApp`/`MareaNavHost`: the gate first (storage, then consent v4, then
// the profile), then five tabs. The guide, the reports, the check-in, the profile editor and the consent review are
// pushed screens; the emergency screen (SAF-1) covers everything.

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
    case guide
    case guideSheet(String)
    case guideArticle(String)
    case reports
    case reportScan
    case gynecologistReport
}

struct EmergencyPresentation: Identifiable {
    let id = UUID()
    let reasons: [EmergencyReasonValue]
}

/// Tab selection, one navigation path per tab and the emergency cover.
@MainActor
@Observable
final class AppRouter {
    var tab: AppTab = .home
    var homePath: [AppRoute] = []
    var settingsPath: [AppRoute] = []
    var emergency: EmergencyPresentation?

    /// SAF-1: the emergency screen comes before everything else.
    func showEmergency(_ reasons: [EmergencyReasonValue]) {
        emergency = EmergencyPresentation(reasons: reasons)
    }

    /// "Ya estoy recibiendo atención": back to Home, every stack at its root.
    func leaveEmergency() {
        emergency = nil
        homePath = []
        settingsPath = []
        tab = .home
    }
}

private struct MainTabView: View {
    let app: AppModel
    let dependencies: AppDependencies
    @State private var router = AppRouter()
    @State private var home: HomeModel
    @State private var calendar: CalendarModel
    @State private var nutrition: NutritionModel
    @State private var movement: MovementModel
    @State private var settings: SettingsModel

    init(app: AppModel, dependencies: AppDependencies) {
        self.app = app
        self.dependencies = dependencies
        _home = State(initialValue: HomeModel(profiles: dependencies.profiles, checkIns: dependencies.checkIns, clock: dependencies.clock))
        _calendar = State(initialValue: CalendarModel(checkIns: dependencies.checkIns, clock: dependencies.clock))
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
                    onCheckIn: { router.homePath.append(.checkIn) },
                    onOpenGuide: { router.homePath.append(.guide) },
                    onOpenReports: { router.homePath.append(.reports) }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    destination(route, pop: { if !router.homePath.isEmpty { router.homePath.removeLast() } }, push: { router.homePath.append($0) })
                }
            }
            .tabItem { Label(L10n.string(.nav_home), systemImage: "sun.horizon") }
            .tag(AppTab.home)

            NavigationStack {
                CalendarScreen(model: calendar)
                    .toolbar(.hidden, for: .navigationBar)
            }
            .tabItem { Label(L10n.string(.nav_calendar), systemImage: "calendar") }
            .tag(AppTab.calendar)

            NavigationStack {
                NutritionScreen(model: nutrition)
                    .toolbar(.hidden, for: .navigationBar)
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
                    onOpenGuide: { router.settingsPath.append(.guide) },
                    onOpenReports: { router.settingsPath.append(.reports) }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    destination(route, pop: { if !router.settingsPath.isEmpty { router.settingsPath.removeLast() } }, push: { router.settingsPath.append($0) })
                }
            }
            .tabItem { Label(L10n.string(.nav_settings), systemImage: "gearshape") }
            .tag(AppTab.settings)
        }
        .tint(Color.mPrimary)
        .onAppear {
            let router = self.router
            nutrition.onEmergency = { router.showEmergency($0) }
            movement.onEmergency = { router.showEmergency($0) }
        }
        .fullScreenCover(item: $bindable.emergency) { emergency in
            EmergencyScreen(reasons: emergency.reasons) { router.leaveEmergency() }
                .interactiveDismissDisabled()
        }
    }

    /// Pushed screens hide the tab bar, like Android's full-screen destinations.
    @ViewBuilder private func destination(_ route: AppRoute, pop: @escaping () -> Void, push: @escaping (AppRoute) -> Void) -> some View {
        Group {
            switch route {
            case .checkIn:
                CheckInScreen(model: checkInModel(pop: pop), onClose: pop)
            case .editProfile:
                ProfileScreen(model: profileModel(pop: pop), onBack: pop)
            case .consentReview:
                ConsentScreen(model: ConsentModel(consents: dependencies.consents, clock: dependencies.clock), mode: .review(onBack: pop))
            case .guide:
                GuideScreen(
                    model: GuideModel(library: dependencies.guide),
                    onBack: pop,
                    onOpenArticle: { push(.guideArticle($0)) },
                    onOpenSheet: { push(.guideSheet($0)) }
                )
            case let .guideSheet(id):
                GuideSheetScreen(model: GuideSheetModel(library: dependencies.guide, profiles: dependencies.profiles, id: id), onBack: pop)
            case let .guideArticle(id):
                GuideArticleScreen(model: GuideArticleModel(library: dependencies.guide, id: id), onBack: pop)
            case .reports:
                ReportsScreen(
                    model: ReportsModel(reports: dependencies.medicalReports),
                    onBack: pop,
                    onScan: { push(.reportScan) },
                    onGynecologistReport: { push(.gynecologistReport) }
                )
            case .reportScan:
                ReportScanScreen(model: reportScanModel(pop: pop), onBack: pop)
            case .gynecologistReport:
                GynecologistReportScreen(
                    model: GynecologistReportModel(
                        checkIns: dependencies.checkIns,
                        profiles: dependencies.profiles,
                        reports: dependencies.medicalReports,
                        clock: dependencies.clock
                    ),
                    onBack: pop
                )
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    /// SAF-1: a red flag opens the emergency screen before anything is saved; a saved check-in closes the screen.
    private func checkInModel(pop: @escaping () -> Void) -> CheckInModel {
        let model = CheckInModel(checkIns: dependencies.checkIns, profiles: dependencies.profiles, clock: dependencies.clock)
        let router = self.router
        model.onEmergency = { router.showEmergency($0) }
        model.onSaved = { pop() }
        return model
    }

    /// A saved report closes the scan screen, back to the list.
    private func reportScanModel(pop: @escaping () -> Void) -> ReportScanModel {
        let model = ReportScanModel(reports: dependencies.medicalReports, recognizer: dependencies.textRecognizer, clock: dependencies.clock)
        model.onSaved = { pop() }
        return model
    }

    private func profileModel(pop: @escaping () -> Void) -> ProfileModel {
        let model = ProfileModel(profiles: dependencies.profiles, clock: dependencies.clock)
        model.onSaved = { pop() }
        return model
    }
}
