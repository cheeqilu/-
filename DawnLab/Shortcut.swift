import AppIntents
import Foundation

struct StartDawnIntent: AudioPlaybackIntent {
    static var title: LocalizedStringResource = "播放已预约的晨光音频"
    static var description = IntentDescription("仅在本机已预约的单次时间窗口内播放短片原声，并提交动态封面。")
    static var supportedModes: IntentModes { .background }
    static var authenticationPolicy: IntentAuthenticationPolicy { .alwaysAllowed }
    @MainActor
    func perform() async throws -> some IntentResult {
        DawnEngine.shared.trigger()
        return .result()
    }
}

struct DawnShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: StartDawnIntent(),
            phrases: ["用\(.applicationName)播放预约音频"],
            shortTitle: "播放已预约的晨光音频",
            systemImageName: "sunrise.fill")
    }
}
