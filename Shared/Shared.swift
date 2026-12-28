import Foundation

/// Shared between the app (setup, history) and the keyboard extension (records, recognizes, types).
/// Nothing here touches the network: audio stays in the keyboard's memory, text in this device's containers.
enum TK {
    static let appGroup = "group.com.saturnstudio.tinykey"
    /// The keyboard's PrimaryLanguage ("multiple languages"): also how the app recognizes it among the active ones.
    static let keyboardLanguage = "mul"
    static let sourceURL = URL(string: "https://github.com/shaircast/tinykey")!
    static let privacyURL = URL(string: "https://github.com/shaircast/tinykey/blob/main/PRIVACY.md")!
    static let maxSeconds = 180.0

    /// Our files live under Library/ (devicectl can read it when debugging; the group root it cannot).
    static let dir: URL = {
        let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroup)
            ?? FileManager.default.temporaryDirectory
        let d = container.appendingPathComponent("Library/tinykey", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    /// Signals (no payload) from the keyboard to the app.
    enum Note: String {
        case kbdFull, kbdLimited     // the keyboard appeared, with or without Full Access
        case dictated                // it typed something
        var name: String { "com.saturnstudio.tinykey." + rawValue }
    }

    enum Lang: String, Codable, CaseIterable {
        case auto, ko, en
        var label: String { self == .auto ? "자동" : self == .ko ? "한국어" : "English" }
        var short: String { self == .auto ? "자동" : self == .ko ? "한" : "EN" }
        var next: Lang { self == .auto ? .ko : self == .ko ? .en : .auto }
    }

    /// Written by either side.
    struct Prefs: Codable {
        var lang: Lang = .auto
        var saveHistory = true
        var letters = false          // the keyboard shows the letter keys instead of the big button
        var hangul = true            // ... for Korean
        var fitKeys = true           // the letter keys follow the hand
        var keepMic = false          // the microphone stays open (muted) while the keyboard is there

        init() {}

        /// Files written by earlier versions lack the newer settings.
        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self), d = Prefs()
            lang = try c.decodeIfPresent(Lang.self, forKey: .lang) ?? d.lang
            saveHistory = try c.decodeIfPresent(Bool.self, forKey: .saveHistory) ?? d.saveHistory
            letters = try c.decodeIfPresent(Bool.self, forKey: .letters) ?? d.letters
            hangul = try c.decodeIfPresent(Bool.self, forKey: .hangul) ?? d.hangul
            fitKeys = try c.decodeIfPresent(Bool.self, forKey: .fitKeys) ?? d.fitKeys
            keepMic = try c.decodeIfPresent(Bool.self, forKey: .keepMic) ?? d.keepMic
        }
    }

    static var prefs: Prefs {
        get { read("prefs.json", Prefs()) }
        set { write("prefs.json", newValue) }
    }

    static var touchFit: TouchFit {
        get { read("touch.json", TouchFit()) }
        set { write("touch.json", newValue) }
    }

    /// When the keyboard last appeared with Full Access (without it, it cannot write here at all).
    static var keyboardSeen: Date? {
        get { read("keyboard.json", [Date]()).first }
        set { write("keyboard.json", newValue.map { [$0] } ?? []) }
    }

    static func read<T: Codable>(_ name: String, _ fallback: T) -> T {
        guard let d = try? Data(contentsOf: dir.appendingPathComponent(name)),
              let v = try? JSONDecoder().decode(T.self, from: d) else { return fallback }
        return v
    }

    static func write<T: Codable>(_ name: String, _ v: T) {
        do {
            try JSONEncoder().encode(v).write(to: dir.appendingPathComponent(name), options: .atomic)
        } catch {
            print("[tinykey] write \(name) failed: \(error)")
        }
    }

    /// Loudness of a piece of audio in dBFS (RMS).
    static func decibels(_ pcm: some Collection<Float>) -> Double {
        guard !pcm.isEmpty else { return -120 }
        let rms = (pcm.reduce(0) { $0 + $1 * $1 } / Float(pcm.count)).squareRoot()
        return Double(20 * log10(max(rms, 1e-6)))
    }

    /// Small rolling log, never with recognized text (`devicectl device copy from ... --source Library/tinykey/log.txt`).
    static func log(_ who: String, _ msg: String) {
        let url = dir.appendingPathComponent("log.txt")
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss.SSS"
        let line = "\(f.string(from: Date())) [\(who)] \(msg)\n"
        print("[tinykey] " + line, terminator: "")
        append(line.data(using: .utf8)!, to: url, limit: 512_000)
    }

    /// Appends, starting over when the file has grown past `limit`.
    static func append(_ data: Data, to url: URL, limit: UInt64 = .max) {
        guard let h = try? FileHandle(forWritingTo: url) else { try? data.write(to: url); return }
        h.seekToEndOfFile()
        if h.offsetInFile > limit { h.truncateFile(atOffset: 0) }
        h.write(data)
        try? h.close()
    }
}

/// Audio -> how high the waveform stands (0...1). It is there to show "I hear you", so it exaggerates: it measures
/// against the loudest this voice has been, which makes a quiet speaker fill the button as much as a loud one.
struct Loudness {
    private(set) var level = 0.0
    private var top = -34.0                 // the loudest so far, dBFS; ordinary speech at arm's length to begin with
    private static let range = 24.0         // from there down to nothing: pauses between words fall flat

    /// A new piece of audio. Jumps up at once and sinks slowly, so that every syllable shows.
    mutating func hear(_ pcm: some Collection<Float>) {
        let db = TK.decibels(pcm)
        top = max(-34, max(db, top - 0.02))
        let now = pow(min(1, max(0, (db - top + Self.range) / Self.range)), 0.75)
        level = now > level ? level * 0.15 + now * 0.85 : level * 0.8 + now * 0.2
    }
}

/// Darwin notifications with closures. One handler per name; handlers run on the main queue.
final class Notifier {
    static let shared = Notifier()
    private var handlers: [String: () -> Void] = [:]
    private let lock = NSLock()

    func post(_ note: TK.Note) {
        CFNotificationCenterPostNotification(CFNotificationCenterGetDarwinNotifyCenter(),
                                             CFNotificationName(note.name as CFString), nil, nil, true)
    }

    /// Replaces any earlier handler for this note.
    func on(_ note: TK.Note, _ handler: @escaping () -> Void) {
        lock.lock(); defer { lock.unlock() }
        if handlers[note.name] == nil {
            CFNotificationCenterAddObserver(
                CFNotificationCenterGetDarwinNotifyCenter(), Unmanaged.passUnretained(self).toOpaque(),
                { _, observer, name, _, _ in
                    guard let observer, let name else { return }
                    Unmanaged<Notifier>.fromOpaque(observer).takeUnretainedValue().fire(name.rawValue as String)
                },
                note.name as CFString, nil, .deliverImmediately)
        }
        handlers[note.name] = handler
    }

    private func fire(_ name: String) {
        lock.lock(); let h = handlers[name]; lock.unlock()
        DispatchQueue.main.async { h?() }
    }
}
