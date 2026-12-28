import SwiftUI

@main
struct TinykeyApp: App {
    @StateObject private var model = AppModel.shared

    init() {
        #if DEBUG
        DebugLaunch.apply()
        #endif
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(.dark)
                .tint(Theme.mint)
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage("onboarded") private var onboarded = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            Theme.ink.ignoresSafeArea()
            if onboarded {
                HomeView().transition(.opacity)
            } else {
                OnboardingView {
                    withAnimation(.easeInOut(duration: 0.45)) { onboarded = true }
                }
                .transition(.opacity)
            }
            #if DEBUG
            if let page = DebugLaunch.int("-gallery") {
                if page < 4 { KeyboardGallery(page: page).zIndex(2) } else { LettersGallery(dark: page == 5).zIndex(2) }
            }
            if DebugLaunch.has("-typing") { TypingBench().zIndex(2) }
            if let taps = DebugLaunch.int("-practice") { FitPractice(demoTaps: taps).zIndex(2) }
            if let page = DebugLaunch.int("-store") { StoreShot(page: page).zIndex(3) }
            #endif
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { model.refresh() } else { model.cancelRecording() }
        }
        #if DEBUG
        .onAppear {
            if DebugLaunch.has("-demo") { model.loadDemoData() }
        }
        #endif
    }
}
