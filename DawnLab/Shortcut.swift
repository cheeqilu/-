import AppIntents
import Foundation

@available(iOS 17.0, *)
struct StartDawnIntent: AudioPlaybackIntent {
    static var title: LocalizedStringResource = "播放已预约的晨光音频"
    static var description = IntentDescription("仅在本机已预约的单次时间窗口内播放短片原声，并按设备支持情况提交封面。")
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }
    static var authenticationPolicy: IntentAuthenticationPolicy { .alwaysAllowed }
    @MainActor
    func perform() async throws -> some IntentResult {
        DawnEngine.shared.trigger()
        return .result()
    }
}

@available(iOS 17.0, *)
struct DawnShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: StartDawnIntent(),
            phrases: ["用\(.applicationName)播放预约音频"],
            shortTitle: "播放已预约的晨光音频",
            systemImageName: "sunrise.fill")
    }
}
