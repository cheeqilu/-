var cal = Calendar(identifier: .gregorian)
cal.timeZone = TimeZone(secondsFromGMT: 0)!
let date = Date(timeIntervalSince1970: 86400)
var t = Trial(id: UUID(), date: date, offset: 2, clip: "demo", zone: cal.timeZone.identifier)
for (delta, expected) in [(-6, Trial.Gate.early), (-5, .ready), (0, .ready), (90, .ready), (91, .late)] {
    precondition(t.gate(at: date.addingTimeInterval(Double(delta)), in: cal.timeZone) == expected)
}
precondition(t.gate(at: date, in: TimeZone(secondsFromGMT: 3600)!) == .changedZone)
precondition(t.notificationDate == date.addingTimeInterval(2))
precondition(Trial.next(date, now: date.addingTimeInterval(-1), calendar: cal) == date)
precondition(Trial.next(date, now: date, calendar: cal) == date.addingTimeInterval(86400))
precondition(Trial.proposed(date.addingTimeInterval(30), calendar: cal) == date.addingTimeInterval(240))
t.started = date
let recovered = try JSONDecoder().decode(Trial.self, from: JSONEncoder().encode(t))
precondition(recovered == t && recovered.gate(at: date, in: cal.timeZone) == .consumed)
let silent = Trial(id: UUID(), date: date, offset: nil, clip: "demo", zone: cal.timeZone.identifier)
precondition(silent.notificationDate == nil && silent.notificationID != t.notificationID)
print("PASS timing boundaries, midnight rollover, notification offsets, timezone and duplicate protection")
