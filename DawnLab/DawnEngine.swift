import UIKit
import Combine
import AVFoundation
import MediaPlayer
import UserNotifications

@MainActor
final class DawnEngine: ObservableObject {
    static let shared = DawnEngine()
    @Published private(set) var trial: Trial?
    @Published private(set) var clip = UserDefaults.standard.string(forKey: "clip") ?? Media.demo
    @Published private(set) var playing = false
    @Published private(set) var busy = false
    @Published var status = ""
    private var player: AVAudioPlayer?
    private var timer: Task<Void, Never>?
    private var interruption: NSObjectProtocol?
    private var remoteTargets: [(MPRemoteCommand, Any)] = []

    var canAutomate: Bool {
        if #available(iOS 17.0, *) { return true }
        return false
    }

    func route(preferNotification: Bool) -> PlaybackRoute {
        var motion = false
        if #available(iOS 26.0, *) {
            let keys = MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys
            for (key, shape) in [(MPNowPlayingInfoProperty1x1AnimatedArtwork, "square"),
                                 (MPNowPlayingInfoProperty3x4AnimatedArtwork, "tall")] where keys.contains(key) {
                if FileManager.default.isReadableFile(atPath: Media.folder(clip).appendingPathComponent(shape + ".mp4").path) {
                    motion = true
                }
            }
        }
        return PlaybackRoute.select(major: ProcessInfo.processInfo.operatingSystemVersion.majorVersion,
                                    supportsMotion: motion, preferNotification: preferNotification)
    }

    private init() {
        if let data = UserDefaults.standard.data(forKey: "trial") {
            trial = try? JSONDecoder().decode(Trial.self, from: data)
        }
        interruption = NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification, object: nil, queue: .main
        ) { event in
            guard (event.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt) == AVAudioSession.InterruptionType.began.rawValue else { return }
            Task { @MainActor in DawnEngine.shared.stop("音频被系统中断") }
        }
    }

    private func save(_ value: Trial?) {
        trial = value
        if let value {
            UserDefaults.standard.set(try? JSONEncoder().encode(value), forKey: "trial")
        } else {
            UserDefaults.standard.removeObject(forKey: "trial")
        }
    }

    func changeClip(_ url: URL?) async {
        guard trial == nil, !busy, !playing else { return }
        busy = true
        defer { busy = false }
        do {
            let next: String
            if let url { next = try await Media.prepare(url) } else { next = Media.demo }
            let previous = clip
            UserDefaults.standard.set(next, forKey: "clip")
            clip = next
            Media.erase(previous)
            status = next == Media.demo ? "已恢复内置样片" : "已提取视频原声和封面"
        } catch { status = "导入失败，请选带原声的本地 MP4 或 MOV。" }
    }

    func arm(_ date: Date, offset: Int?, preferNotification: Bool) async {
        guard trial == nil, !busy, !playing else { return }
        guard date.timeIntervalSinceNow >= 30 else { status = "请至少提前 30 秒预约。"; return }
        busy = true
        defer { busy = false }
        let local = route(preferNotification: preferNotification) == .notification
        let value = Trial(id: UUID(), date: date, offset: local ? 0 : offset, clip: clip,
                          zone: TimeZone.current.identifier, localSound: local)
        do {
            try await Signal.schedule(value)
            guard date.timeIntervalSinceNow > 5 else {
                throw LabError.message("预约时间已过，请重新选择。")
            }
            save(value)
            status = local ? "已登记原声通知。请锁屏等待，无需配置快捷指令。" : "还需在快捷指令中设置同一时间的自动化。"
            Journal.note("[\(value.label)] 已预约 \(date.formatted())")
        } catch {
            Signal.remove(value)
            status = error.localizedDescription
        }
    }

    func cancel() {
        stop("用户停止")
        let local = trial?.notificationOnly == true
        if let t = trial {
            Signal.remove(t)
            save(nil)
            Journal.note("[\(t.label)] 已清除预约及通知")
        }
        status = local ? "已清除本轮通知和临时声音。" : "请在快捷指令中停用或调整原自动化。"
    }

    func trigger() {
        let now = Date()
        Journal.note("收到播放动作 · " + (UIApplication.shared.applicationState == .background ? "后台" : "前台或过渡状态"))
        guard var t = trial else { Journal.note("无预约，忽略"); return }
        guard !t.notificationOnly else { Journal.note("本轮为原声通知，忽略自动化以免双响"); return }
        let gate = t.gate(at: now, in: .current)
        guard gate == .ready else {
            Journal.note("[\(t.label)] 拒绝本次调用 \(gate)")
            return
        }
        t.started = now
        save(t)
        Journal.note("[\(t.label)] 到点偏差 \(Int(now.timeIntervalSince(t.date) * 1000)) ms")
        start(t.clip, seconds: 30)
    }

    func preview() {
        guard !busy, trial == nil, !playing else { return }
        Journal.note("前台试听")
        start(clip, seconds: 8)
    }

    private func start(_ id: String, seconds: Int) {
        let dir = Media.folder(id)
        let session = AVAudioSession.sharedInstance()
        do {
            let audio = try AVAudioPlayer(contentsOf: dir.appendingPathComponent("tone.m4a"))
            audio.numberOfLoops = -1
            try session.setCategory(.playback, mode: .default)
            try session.setActive(true)
            guard audio.play() else { throw LabError.message("无法启动音频") }
            player = audio
            playing = true
            let commands = MPRemoteCommandCenter.shared()
            for command in [commands.stopCommand, commands.pauseCommand, commands.togglePlayPauseCommand] {
                let target = command.addTarget { _ in
                    Task { @MainActor in DawnEngine.shared.stop("媒体控制停止") }
                    return .success
                }
                remoteTargets.append((command, target))
            }
            publish(dir, id: id, duration: seconds)
            status = "原声播放中 · 最多 \(seconds) 秒"
            Journal.note("已启动音频 · 媒体音量 \(Int(session.outputVolume * 100))%")
            timer = Task { @MainActor in
                for tick in 1...seconds {
                    do { try await Task.sleep(for: .seconds(1)) } catch { return }
                    guard !Task.isCancelled, self.player === audio else { return }
                    if !audio.isPlaying { self.stop("音频已中止"); return }
                    if tick == 1 || tick == 5 {
                        Journal.note("音频进度 \(Int(audio.currentTime * 1000)) ms")
                    }
                }
                self.stop("定时结束")
            }
        } catch {
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            status = "播放失败，请查看记录并重新预约。"
            Journal.note("音频失败 · \((error as NSError).domain) \((error as NSError).code)")
        }
    }

    private func publish(_ dir: URL, id: String, duration: Int) {
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: "晨光验证",
            MPMediaItemPropertyArtist: "锁屏实验",
            MPMediaItemPropertyPlaybackDuration: Double(duration),
            MPNowPlayingInfoPropertyElapsedPlaybackTime: 0.0,
            MPNowPlayingInfoPropertyPlaybackRate: 1.0
        ]
        if let poster = UIImage(contentsOfFile: dir.appendingPathComponent("square.jpg").path) {
            info[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: poster.size) { _ in poster }
        }
        var submitted = 0
        if #available(iOS 26.0, *) {
            let keys = MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys
            for (key, shape) in [(MPNowPlayingInfoProperty1x1AnimatedArtwork, "square"),
                                 (MPNowPlayingInfoProperty3x4AnimatedArtwork, "tall")] where keys.contains(key) {
                let picture = dir.appendingPathComponent(shape + ".jpg")
                let movie = dir.appendingPathComponent(shape + ".mp4")
                guard FileManager.default.isReadableFile(atPath: movie.path) else { continue }
                info[key] = MPMediaItemAnimatedArtwork(artworkID: id + "-" + shape,
                    previewImageRequestHandler: { _ in
                        Journal.note("系统请求预览 · \(shape)")
                        return UIImage(contentsOfFile: picture.path)
                    }, videoAssetFileURLRequestHandler: { _ in
                        Journal.note("系统请求动态封面 · \(shape)")
                        return FileManager.default.isReadableFile(atPath: movie.path) ? movie : nil
                    })
                submitted += 1
            }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        Journal.note("已提交 \(submitted) 种动态封面，实际显示待观察")
    }

    func stop(_ reason: String) {
        guard playing else { return }
        timer?.cancel()
        timer = nil
        player?.stop()
        player = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        for (command, token) in remoteTargets { command.removeTarget(token) }
        remoteTargets.removeAll()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        playing = false
        status = reason
        Journal.note(reason)
    }

    #if DEBUG && targetEnvironment(simulator)
    func smoke() async {
        guard ProcessInfo.processInfo.arguments.contains("-DawnLabSmoke"), trial == nil else { return }
        let marker = URL.documentsDirectory.appendingPathComponent("smoke.txt")
        try? FileManager.default.removeItem(at: marker)
        do {
            let local = Trial(id: UUID(), date: .now, offset: 0, clip: Media.demo,
                              zone: TimeZone.current.identifier, localSound: true)
            save(local)
            trigger()
            guard !playing, trial?.started == nil else { throw LabError.message("Duplicate audio") }
            let payload = try await Signal.content(for: local)
            let sound = try AVAudioFile(forReading: Media.alertURL(local))
            let duration = Double(sound.length) / sound.fileFormat.sampleRate
            guard duration > 7, duration < 9, payload.sound != nil, payload.attachments.count == 1 else {
                throw LabError.message("Local sound or poster failed")
            }
            cancel()
            guard !FileManager.default.fileExists(atPath: Media.alertURL(local).path) else {
                throw LabError.message("Local sound not removed")
            }
            Journal.note("PASS local notification PCM, poster, cleanup, no duplicate playback")
            guard #available(iOS 17.0, *) else { return }
            save(Trial(id: UUID(), date: .now, offset: nil, clip: Media.demo, zone: TimeZone.current.identifier))
            _ = try await StartDawnIntent().perform()
            guard let original = player else { throw LabError.message("AVAudioPlayer missing") }
            _ = try await StartDawnIntent().perform()
            try await Task.sleep(for: .seconds(2))
            let info = MPNowPlayingInfoCenter.default().nowPlayingInfo
            guard player === original, original.isPlaying, original.currentTime > 0.1,
                  info?[MPMediaItemPropertyArtwork] != nil, trial?.started != nil else {
                throw LabError.message("Audio, artwork or idempotence failed")
            }
            cancel()
            guard !original.isPlaying, trial == nil else { throw LabError.message("Stop failed") }
            let log = "PASS simulator direct intent, player progress, poster, duplicate and stop\n" + Journal.lines().joined(separator: "\n")
            try log.write(to: marker, atomically: true, encoding: .utf8)
        } catch {
            try? ("FAIL \(error)\n" + Journal.lines().joined(separator: "\n")).write(to: marker, atomically: true, encoding: .utf8)
        }
    }
    #endif
}
