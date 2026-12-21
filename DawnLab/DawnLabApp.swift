import SwiftUI
import UniformTypeIdentifiers

@main
struct DawnLabApp: App {
    var body: some Scene {
        WindowGroup {
            Dashboard().preferredColorScheme(.dark)
                .task {
                    #if DEBUG && targetEnvironment(simulator)
                    await DawnEngine.shared.smoke()
                    #endif
                }
        }
    }
}

private let peach = Color(red: 1, green: 0.76, blue: 0.55)
private let night = Color(red: 0.06, green: 0.09, blue: 0.16)
private extension View {
    func panel() -> some View {
        self.padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.white.opacity(0.068), in: RoundedRectangle(cornerRadius: 25))
    }
}

struct Dashboard: View {
    @StateObject private var lab = DawnEngine.shared
    @Environment(\.scenePhase) private var phase
    @State private var clock = Trial.proposed()
    @State private var offset = 2
    @State private var preferNotification = false
    private var route: PlaybackRoute {
        lab.route(preferNotification: lab.trial?.notificationOnly ?? preferNotification)
    }
    private var headline: String {
        switch route {
        case .notification: return "原声通知 · 静态缩略图"
        case .still: return "快捷指令 · 原声与静态封面"
        case .animated: return "快捷指令 · 原声与动态封面"
        }
    }
    @State private var picker = false
    @State private var lines: [String] = []
    @State private var delivery = ""
    @State private var showClear = false
    @State private var planned: Date? = Trial.proposed()
    private var poster: UIImage? {
        UIImage(contentsOfFile: Media.folder(lab.clip).appendingPathComponent("square.jpg").path)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Label("晨光    /    锁屏实验    02", systemImage: "sunrise.fill")
                    .font(.subheadline.bold()).foregroundStyle(peach)
                Text("让清晨自己响起").font(.largeTitle.bold())
                Text("iOS \(UIDevice.current.systemVersion)  /  \(headline)")
                    .foregroundStyle(.secondary)
                media
                schedule
                instructions
                records
            }.padding(20)
        }
        .background(LinearGradient(colors: [Color(red: 0.19, green: 0.18, blue: 0.29), night],
                                   startPoint: .topLeading, endPoint: .center).ignoresSafeArea())
        .tint(peach)
        .fileImporter(isPresented: $picker, allowedContentTypes: [.movie, .video]) { result in
            switch result {
            case .success(let url): Task { await lab.changeClip(url) }
            case .failure: lab.status = "未导入文件"
            }
        }
        .task(id: phase) {
            guard phase == .active else { return }
            while !Task.isCancelled {
                lines = Journal.lines()
                if let t = lab.trial { delivery = await Signal.inspect(t) }
                else { delivery = "" }
                do { try await Task.sleep(for: .seconds(2)) } catch { return }
            }
        }
        .onAppear {
            planned = Trial.next(clock, now: .now, calendar: .current)
        }
        .onChange(of: clock) { choice in
            planned = Trial.next(choice, now: .now, calendar: .current)
        }
        .confirmationDialog("清空本机记录？", isPresented: $showClear) {
            Button("清空记录", role: .destructive) { Journal.clear(); lines = [] }
        }
    }

    private var media: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 14) {
                if let poster {
                    Image(uiImage: poster).resizable().scaledToFill().frame(width: 76, height: 76)
                        .clipShape(RoundedRectangle(cornerRadius: 18))
                }
                VStack(alignment: .leading, spacing: 6) {
                    Text(lab.clip == Media.demo ? "日出 · 内置样片" : "我的视频").font(.headline)
                    Text(route == .notification ? "原声响一次，最长 12 秒" : "原声循环，最多 30 秒").font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                if lab.busy { ProgressView() }
            }
            if lab.playing {
                Button { lab.stop("手动停止") } label: { Label("停止播放", systemImage: "stop.fill") }.buttonStyle(.bordered)
            } else if lab.trial == nil {
                HStack {
                    Button { lab.preview() } label: { Label("试听", systemImage: "play.fill") }
                    Button { picker = true } label: { Label("导入视频", systemImage: "folder") }
                }.buttonStyle(.bordered).disabled(lab.busy)
                if lab.clip != Media.demo {
                    Button("移除片段并恢复样片") { Task { await lab.changeClip(nil) } }.disabled(lab.busy)
                }
                Text("从「文件」选取带声音的视频，最多保留前 12 秒。封面可在锁屏上公开显示，请避开私密内容。")
                    .font(.caption).foregroundStyle(.secondary)
            }
        }.panel()
    }

    private var schedule: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let t = lab.trial {
                Text(t.started == nil ? "单次预约 · \(t.label)" : "本次已调用 · \(t.label)").font(.headline)
                Text(t.date.formatted(date: .abbreviated, time: .shortened)).font(.title2.bold())
                Text(delivery).font(.footnote)
                if !t.notificationOnly && t.started == nil && t.date.timeIntervalSinceNow < -90 {
                    Text("预约已过期，未收到有效调用。").foregroundStyle(peach)
                }
                Button("结束本轮并清除预约") {
                    lab.cancel()
                    clock = Trial.proposed()
                    planned = clock
                }.buttonStyle(.bordered)
            } else {
                if lab.canAutomate {
                    Picker("提醒方式", selection: $preferNotification) {
                        Text("快捷指令").tag(false)
                        Text("原声通知").tag(true)
                    }.pickerStyle(.segmented)
                }
                DatePicker("预约时间", selection: $clock, displayedComponents: .hourAndMinute)
                    .font(.headline)
                if let planned {
                    Text(planned.formatted(date: .abbreviated, time: .shortened))
                        .font(.subheadline).foregroundStyle(peach)
                }
                if route == .notification {
                    Text("到点由系统播放短原声。静音开关、专注模式或通知摘要可能让提醒静音或延迟。")
                        .font(.footnote).foregroundStyle(.secondary)
                } else {
                Text("无声通知相对播放时间").font(.subheadline)
                Picker("提醒", selection: $offset) {
                    Text("不通知").tag(-1)
                    Text("同时").tag(0)
                    Text("+2 秒").tag(2)
                    Text("+5 秒").tag(5)
                }.pickerStyle(.segmented)
                }
                Button {
                    if let planned { Task { await lab.arm(planned, offset: offset < 0 ? nil : offset, preferNotification: preferNotification) } }
                } label: {
                    Text("预约单次测试").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                }.buttonStyle(.borderedProminent).foregroundStyle(night)
                    .disabled(lab.playing || lab.busy || planned == nil)
            }
            if !lab.status.isEmpty { Text(lab.status).font(.footnote).foregroundStyle(peach) }
        }.panel()
    }

    private var instructions: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("首次设置", systemImage: "clock.badge.checkmark").font(.headline)
            if route == .notification {
                Text("1   允许锁定屏幕通知和声音，确认铃声音量合适。")
                Text("2   预约后提前锁屏，观察到点是否亮屏、响起原声并出现缩略图。")
                Text("本模式无需快捷指令。通知图片为静态，无法自动播放视频。").foregroundStyle(.secondary)
            } else {
            Text("1   在「快捷指令 → 自动化」新建「特定时间」，和预约时间一致，选「立即运行」。")
            Text("2   新建空白自动化，添加「播放已预约的晨光音频」。提前完成授权，不要加「打开 App」。")
            Text("3   提前锁屏，放下手机。到点后 30 秒内不要触屏、抬起手机或注视 Face ID。")
            Text("测试结束后关闭自动化。通知和封面均由系统决定如何显示。").foregroundStyle(.secondary)
            }
        }.font(.subheadline).panel()
    }

    private var outcomes: [String] {
        var items = ["亮屏、静态图和原声", "亮屏有声但无图片", "仅声音，未亮屏", "亮屏无声音", "需要操作后才播放", "完全无反应"]
        if route == .animated { items.insert("无操作亮屏、动画和原声", at: 0) }
        return items
    }

    private var records: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("本机观测").font(.headline)
            if let t = lab.trial, t.date <= Date() {
                Menu("记录亲眼看到的结果") {
                    ForEach(outcomes, id: \.self) { s in
                        Button(s) { Journal.note("[\(t.label)] 人工观察 · \(s)"); lines = Journal.lines() }
                    }
                }.buttonStyle(.bordered)
            }
            Text("最近 100 条。封面请求和通知记录都不能证明屏幕已亮。")
                .font(.footnote).foregroundStyle(.secondary)
            if !lines.isEmpty {
                HStack {
                    ShareLink(item: lines.joined(separator: "\n")) { Label("分享记录", systemImage: "square.and.arrow.up") }
                    Spacer()
                    Button("清空") { showClear = true }
                }
                Text(lines.reversed().joined(separator: "\n\n")).font(.caption.monospacedDigit()).textSelection(.enabled)
            }
        }.panel()
    }
}
