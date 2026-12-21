import AVFoundation
import UIKit

enum Media {
    static let demo = "demo"
    static func folder(_ id: String) -> URL {
        if id == demo { return Bundle.main.resourceURL!.appendingPathComponent("Demo") }
        return URL.applicationSupportDirectory.appendingPathComponent("DawnClips", isDirectory: true)
            .appendingPathComponent(id, isDirectory: true)
    }

    static func erase(_ id: String) {
        guard UUID(uuidString: id) != nil else { return }
        try? FileManager.default.removeItem(at: folder(id))
    }

    static func prepare(_ source: URL) async throws -> String {
        let access = source.startAccessingSecurityScopedResource()
        defer { if access { source.stopAccessingSecurityScopedResource() } }
        let asset = AVURLAsset(url: source)
        guard let video = try await asset.loadTracks(withMediaType: .video).first,
              let audio = try await asset.loadTracks(withMediaType: .audio).first else {
            throw LabError.message("请选择带原声的视频。")
        }
        let shared = CMTimeRangeGetIntersection(try await video.load(.timeRange), otherRange: try await audio.load(.timeRange))
        let seconds = min(12, shared.duration.seconds)
        guard shared.isValid, shared.duration.seconds.isFinite, seconds >= 2 else {
            throw LabError.message("音画重合部分至少需要 2 秒。")
        }
        let span = CMTimeRange(start: shared.start, duration: CMTime(seconds: seconds, preferredTimescale: 600))
        let id = UUID().uuidString
        var dir = folder(id)
        let fm = FileManager.default
        try fm.createDirectory(at: dir, withIntermediateDirectories: true)
        do {
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try dir.setResourceValues(values)
            let music = AVMutableComposition()
            let movie = AVMutableComposition()
            guard let a = music.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid),
                  let v = movie.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else {
                throw LabError.message("不能创建音视频轨道。")
            }
            try a.insertTimeRange(span, of: audio, at: .zero)
            try v.insertTimeRange(span, of: video, at: .zero)
            guard let session = AVAssetExportSession(asset: music, presetName: AVAssetExportPresetAppleM4A) else {
                throw LabError.message("音频格式不支持。")
            }
            try await export(session, to: dir.appendingPathComponent("tone.m4a"), as: .m4a)
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 960, height: 960)
            let frame = try await generator.image(at: span.start)
            let image = frame.image
            let side = min(image.width, image.height)
            let crop = CGRect(x: (image.width - side) / 2, y: (image.height - side) / 2, width: side, height: side)
            guard let poster = image.cropping(to: crop),
                  let jpg = UIImage(cgImage: poster).jpegData(compressionQuality: 0.87) else {
                throw LabError.message("无法提取预览图。")
            }
            try jpg.write(to: dir.appendingPathComponent("square.jpg"))
            if #available(iOS 26.0, *) {
                let makeMotion = await encodeMotion(video, v, movie, span, dir)
                if !makeMotion { Journal.note("动态封面未生成，使用静态图") }
            }
            for url in try fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) {
                try fm.setAttributes([.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                                     ofItemAtPath: url.path)
            }
            return id
        } catch {
            erase(id)
            throw error
        }
    }

    static func export(_ session: AVAssetExportSession, to url: URL, as type: AVFileType) async throws {
        if #available(iOS 18.0, *) {
            try await session.export(to: url, as: type)
        } else {
            session.outputURL = url
            session.outputFileType = type
            await session.export()
            guard session.status == .completed else {
                throw session.error ?? LabError.message("导出音频失败。")
            }
        }
    }

    @available(iOS 26.0, *)
    private static func encodeMotion(_ video: AVAssetTrack, _ v: AVMutableCompositionTrack,
                                     _ movie: AVMutableComposition, _ span: CMTimeRange, _ dir: URL) async -> Bool {
        do {
            let orientation = try await video.load(.preferredTransform)
            let natural = try await video.load(.naturalSize)
            let bounds = CGRect(origin: .zero, size: natural).applying(orientation).standardized
            guard bounds.width > 0, bounds.height > 0 else { throw LabError.message("无法读取尺寸。") }
            for name in ["square", "tall"] {
                let size = CGSize(width: 480, height: name == "square" ? 480 : 640)
                let ratio = max(size.width / bounds.width, size.height / bounds.height)
                let matrix = orientation
                    .concatenating(CGAffineTransform(translationX: -bounds.minX, y: -bounds.minY))
                    .concatenating(CGAffineTransform(scaleX: ratio, y: ratio))
                    .concatenating(CGAffineTransform(translationX: (size.width - bounds.width * ratio) / 2,
                                                    y: (size.height - bounds.height * ratio) / 2))
                var layer = AVVideoCompositionLayerInstruction.Configuration(assetTrack: v)
                layer.setTransform(matrix, at: .zero)
                let step = AVVideoCompositionInstruction.Configuration(
                    layerInstructions: [AVVideoCompositionLayerInstruction(configuration: layer)],
                    timeRange: CMTimeRange(start: .zero, duration: span.duration))
                var mix = try await AVVideoComposition.Configuration(for: movie)
                mix.renderSize = size
                mix.frameDuration = CMTime(value: 1, timescale: 30)
                mix.instructions = [AVVideoCompositionInstruction(configuration: step)]
                guard let encoder = AVAssetExportSession(asset: movie, presetName: AVAssetExportPresetHighestQuality) else {
                    throw LabError.message("视频格式不支持。")
                }
                encoder.videoComposition = AVVideoComposition(configuration: mix)
                let url = dir.appendingPathComponent(name + ".mp4")
                try await encoder.export(to: url, as: .mp4)
                let generator = AVAssetImageGenerator(asset: AVURLAsset(url: url))
                let frame = try await generator.image(at: .zero)
                guard let jpeg = UIImage(cgImage: frame.image).jpegData(compressionQuality: 0.9) else {
                    throw LabError.message("生成封面失败。")
                }
                try jpeg.write(to: dir.appendingPathComponent(name + ".jpg"))
            }
            return true
        } catch {
            for file in ["square.mp4", "tall.mp4", "tall.jpg"] {
                try? FileManager.default.removeItem(at: dir.appendingPathComponent(file))
            }
            return false
        }
    }

    static func alertURL(_ trial: Trial) -> URL {
        URL.libraryDirectory.appendingPathComponent("Sounds", isDirectory: true)
            .appendingPathComponent(trial.notificationID + ".wav")
    }

    // Only materialize the notification copy for an active local trial.
    static func prepareSound(_ trial: Trial) throws {
        let url = alertURL(trial)
        let fm = FileManager.default
        try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        let source = try AVAudioFile(forReading: folder(trial.clip).appendingPathComponent("tone.m4a"))
        let fmt = source.processingFormat
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: fmt.sampleRate,
            AVNumberOfChannelsKey: Int(fmt.channelCount), AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false
        ]
        guard let buffer = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: 8192) else {
            throw LabError.message("无法准备提醒声音。")
        }
        let output = try AVAudioFile(forWriting: url, settings: settings)
        var remaining = Int(fmt.sampleRate * 12)
        var count = 0
        while remaining > 0 {
            try source.read(into: buffer, frameCount: AVAudioFrameCount(min(remaining, 8192)))
            if buffer.frameLength == 0 { break }
            try output.write(from: buffer)
            count += Int(buffer.frameLength)
            remaining -= Int(buffer.frameLength)
        }
        guard count > 0 else { throw LabError.message("读取不到原声。") }
        try fm.setAttributes([.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication], ofItemAtPath: url.path)
        var options = URLResourceValues()
        options.isExcludedFromBackup = true
        var file = url
        try file.setResourceValues(options)
    }
}
