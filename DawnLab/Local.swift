import Foundation
import UserNotifications

enum Journal {
    private static let lock = NSLock()
    private static let key = "evidence"
    static func note(_ event: String) {
        lock.lock()
        defer { lock.unlock() }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "MM-dd HH:mm:ss.SSS"
        var list = UserDefaults.standard.stringArray(forKey: key) ?? []
        list.append(f.string(from: Date()) + "  " + event)
        UserDefaults.standard.set(Array(list.suffix(100)), forKey: key)
    }

    static func lines() -> [String] {
        lock.lock()
        defer { lock.unlock() }
        return UserDefaults.standard.stringArray(forKey: key) ?? []
    }

    static func clear() {
        lock.lock()
        defer { lock.unlock() }
        UserDefaults.standard.removeObject(forKey: key)
    }
}

enum LabError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self { case let .message(text): return text }
    }
}

enum Signal {
    static func content(for trial: Trial) async throws -> UNMutableNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = "晨光 · 起床提醒"
        content.interruptionLevel = .active
        guard trial.notificationOnly else {
            content.body = "到点了，请观察锁屏上的媒体画面。"
            return content
        }
        try await Task.detached(priority: .userInitiated) { try Media.prepareSound(trial) }.value
        let sound = Media.alertURL(trial)
        content.sound = UNNotificationSound(named: UNNotificationSoundName(rawValue: sound.lastPathComponent))
        content.body = "新的一天开始了。"
        // The notification service can move attachments. Never pass the original poster.
        let photo = FileManager.default.temporaryDirectory.appendingPathComponent(trial.notificationID + ".jpg")
        do {
            try FileManager.default.copyItem(at: Media.folder(trial.clip).appendingPathComponent("square.jpg"), to: photo)
            content.attachments = [try UNNotificationAttachment(identifier: "poster", url: photo)]
        } catch { Journal.note("封面附件不可用，保留原声通知") }
        return content
    }

    static func schedule(_ trial: Trial) async throws {
        guard let fire = trial.notificationDate else { return }
        let center = UNUserNotificationCenter.current()
        let allowed = try await center.requestAuthorization(options: trial.notificationOnly ? [.alert, .sound] : [.alert])
        let settings = await center.notificationSettings()
        guard allowed, settings.lockScreenSetting == .enabled else {
            throw LabError.message("请在设置 → 通知 → 晨光验证中允许通知及锁定屏幕提醒。")
        }
        if trial.notificationOnly && settings.soundSetting != .enabled {
            throw LabError.message("请在设置 → 通知 → 晨光验证中打开声音，然后重新预约。")
        }
        let content = try await content(for: trial)
        guard fire.timeIntervalSinceNow > 5 else {
            throw LabError.message("距离提醒太近，请重新设置。")
        }
        var parts = Calendar.current.dateComponents([.year,.month,.day,.hour,.minute,.second], from: fire)
        parts.timeZone = .current
        let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
        guard let actual = trigger.nextTriggerDate(), abs(actual.timeIntervalSince(fire)) < 1 else {
            throw LabError.message("系统日历时间不一致，请重新设定时间。")
        }
        try await center.add(UNNotificationRequest(identifier: trial.notificationID, content: content, trigger: trigger))
        let kind = trial.notificationOnly ? "原声通知" : "无声通知 +\(trial.offset ?? 0)s"
        Journal.note("[\(trial.label)] 已登记\(kind)，未确认亮屏")
    }

    static func remove(_ trial: Trial) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [trial.notificationID])
        center.removeDeliveredNotifications(withIdentifiers: [trial.notificationID])
        if trial.notificationOnly {
            try? FileManager.default.removeItem(at: Media.alertURL(trial))
            try? FileManager.default.removeItem(at: FileManager.default.temporaryDirectory.appendingPathComponent(trial.notificationID + ".jpg"))
        }
    }

    static func inspect(_ trial: Trial) async -> String {
        guard trial.notificationDate != nil else { return "对照组 · 未登记通知" }
        let center = UNUserNotificationCenter.current()
        let shown = await center.deliveredNotifications()
        if shown.contains(where: { $0.request.identifier == trial.notificationID }) {
            return "通知中心有记录，屏幕表现需人工核实"
        }
        let pending = await center.pendingNotificationRequests()
        return pending.contains(where: { $0.identifier == trial.notificationID })
            ? "提醒待投递" : "未查到通知，可能已清除"
    }
}
