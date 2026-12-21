import Foundation

struct Trial: Codable, Equatable {
    let id: UUID
    let date: Date
    let offset: Int?
    let clip: String
    let zone: String
    var started: Date?
    var localSound: Bool?
    var notificationOnly: Bool { localSound == true }

    enum Gate: Equatable {
        case ready, early, late, consumed, changedZone
    }

    func gate(at now: Date, in timeZone: TimeZone) -> Gate {
        if started != nil { return .consumed }
        if zone != timeZone.identifier { return .changedZone }
        let delta = now.timeIntervalSince(date)
        if delta < -5 { return .early }
        if delta > 90 { return .late }
        return .ready
    }

    static func next(_ clock: Date, now: Date, calendar: Calendar) -> Date? {
        var parts = calendar.dateComponents([.hour, .minute], from: clock)
        parts.second = 0
        return calendar.nextDate(after: now, matching: parts, matchingPolicy: .strict,
                                 repeatedTimePolicy: .first, direction: .forward)
    }

    static func proposed(_ now: Date = .now, calendar: Calendar = .current) -> Date {
        calendar.dateInterval(of: .minute, for: now)?.start.addingTimeInterval(240)
            ?? now.addingTimeInterval(240)
    }

    var notificationDate: Date? { notificationOnly ? date : offset.map { date.addingTimeInterval(TimeInterval($0)) } }
    var notificationID: String { "wake." + id.uuidString }
    var label: String { String(id.uuidString.prefix(5)) }
}


enum PlaybackRoute: Equatable {
    case notification, still, animated

    static func select(major: Int, supportsMotion: Bool, preferNotification: Bool) -> Self {
        if major < 17 || preferNotification { return .notification }
        if major >= 26 && supportsMotion { return .animated }
        return .still
    }
}
