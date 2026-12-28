import AVFoundation
import SwiftUI
import UIKit

/// The app: permissions and keyboard setup, a place to try dictation, and the history.
@MainActor
final class AppModel: ObservableObject {
    static let shared = AppModel()

    @Published var modelsReady = false
    @Published var loadError = ""
    @Published var micPermission = AVAudioApplication.shared.recordPermission
    @Published var keyboardAdded = false          // in the user's list of keyboards
    @Published var fullAccess: Bool? {            // as of the keyboard's last appearance; nil: never seen
        didSet { UserDefaults.standard.set(fullAccess, forKey: "keyboardFullAccess") }
    }
    @Published var keyboardDictations = 0         // typed by the keyboard since this launch
    @Published var usedElsewhere = UserDefaults.standard.bool(forKey: "usedElsewhere") {   // ... in another app, ever
        didSet { UserDefaults.standard.set(usedElsewhere, forKey: "usedElsewhere") }
    }

    @Published var touchFit = TK.touchFit {       // where the thumbs land on the letter keys
        didSet { if touchFit != oldValue { TK.touchFit = touchFit } }
    }

    @Published var recording = false              // the app's own "try it here" button
    @Published var processing = false
    @Published var cancelArmed = false
    @Published var level: Double = 0
    @Published var elapsed: Double = 0
    @Published var notice = ""

    @Published var history = HistoryStore.load()
    @Published var lastResult: Dictation?
    @Published var prefs = TK.prefs {
        didSet {
            TK.prefs = prefs
            if oldValue.saveHistory && !prefs.saveHistory { clearHistory() }
        }
    }

    /// One thing at a time, in the order the user has to do them.
    enum Setup { case microphone, keyboard, fullAccess, done }
    var setup: Setup {
        micPermission != .granted ? .microphone : !keyboardAdded ? .keyboard : fullAccess == false ? .fullAccess : .done
    }

    var micGranted: Bool { micPermission == .granted }
    var talkPhase: TalkPhase { recording ? .listening : processing ? .processing : .idle }

    private let asr = ASREngine()
    private let recorder = Recorder()
    private let asrQueue = DispatchQueue(label: "tinykey.asr", qos: .userInitiated)
    private var meter: Timer?
    private var startedAt = Date()

    private init() {
        fullAccess = UserDefaults.standard.object(forKey: "keyboardFullAccess") as? Bool
        Notifier.shared.on(.kbdFull) { [weak self] in self?.fullAccess = true }
        Notifier.shared.on(.kbdLimited) { [weak self] in self?.fullAccess = false }
        Notifier.shared.on(.dictated) { [weak self] in
            guard let self, UIApplication.shared.applicationState == .active else { return }
            self.collect()
            self.keyboardDictations += 1
        }
        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.cancelRecording() }
        }
        refresh()
        asrQueue.async { [asr] in
            let t = Date()
            do {
                try asr.load()
                TK.log("app", "keyboards: " + DispatchQueue.main.sync { UITextInputMode.activeInputModes.map { $0.primaryLanguage ?? "?" }.joined(separator: " ") })
                TK.log("app", "models loaded in \(Int(Date().timeIntervalSince(t) * 1000)) ms")
                DispatchQueue.main.async { self.modelsReady = true }
                #if DEBUG
                DebugLaunch.selfTest(asr)
                #endif
            } catch {
                TK.log("app", "model load failed: \(error.localizedDescription)")
                DispatchQueue.main.async { self.loadError = error.localizedDescription }
            }
        }
    }

    // MARK: setup

    /// Called whenever the app comes to the foreground.
    func refresh() {
        #if DEBUG
        if DebugLaunch.has("-demo") { return }
        #endif
        micPermission = AVAudioApplication.shared.recordPermission
        refreshKeyboard()
        prefs = TK.prefs                              // the keyboard changes some of them too
        touchFit = TK.touchFit
        // Whatever the keyboard typed while this app was away, it typed in another one.
        if collect() > 0 { usedElsewhere = true }
    }

    func refreshKeyboard() {
        keyboardAdded = UITextInputMode.activeInputModes.contains { $0.primaryLanguage == TK.keyboardLanguage }
    }

    func requestMic() async {
        _ = await AVAudioApplication.requestRecordPermission()
        micPermission = AVAudioApplication.shared.recordPermission
    }

    // MARK: history

    /// Moves what the keyboard typed into the history.
    @discardableResult private func collect() -> Int {
        let new = Inbox.drain()
        guard !new.isEmpty else { return 0 }
        lastResult = new.last
        if prefs.saveHistory { add(new.reversed()) }
        return new.count
    }

    private func add(_ items: [Dictation]) {
        history = Array((items + history).prefix(HistoryStore.limit))
        HistoryStore.save(history)
    }

    func delete(_ item: Dictation) {
        history.removeAll { $0.id == item.id }
        HistoryStore.save(history)
    }

    func clearHistory() {
        history.removeAll()
        lastResult = nil
        HistoryStore.save(history)
        Inbox.clear()
    }

    // MARK: trying it in the app

    func startRecording() {
        guard !recording, !processing, micGranted else { return }
        do {
            try recorder.start()
        } catch {
            notice = "마이크를 켜지 못했어요"
            TK.log("app", "mic start failed: \(error)")
            return
        }
        recording = true
        cancelArmed = false
        notice = ""
        startedAt = Date()
        startMeter()
    }

    func stopRecording() {
        guard recording else { return }
        let pcm = endRecording()
        let seconds = Double(pcm.count) / 16_000
        guard seconds >= 0.4 else {
            notice = "버튼을 누른 채로 말하고, 다 말하면 떼세요"
            return
        }
        processing = true
        let lang = prefs.lang
        asrQueue.async { [asr] in
            let t = Date()
            let result = Result { try asr.transcribe(pcm, lang: lang) }
            let ms = Int(Date().timeIntervalSince(t) * 1000)
            DispatchQueue.main.async { self.finish(result, seconds: seconds, ms: ms) }
        }
    }

    func cancelRecording() {
        guard recording else { return }
        _ = endRecording()
    }

    private func endRecording() -> [Float] {
        recording = false
        cancelArmed = false
        meter?.invalidate()
        level = 0
        return recorder.stop()
    }

    private func finish(_ result: Result<String, Error>, seconds: Double, ms: Int) {
        processing = false
        switch result {
        case .success(let text) where text.isEmpty:
            notice = "아무 말도 들리지 않았어요"
        case .success(let text):
            let item = Dictation(text: text, seconds: seconds, ms: ms)
            lastResult = item
            if prefs.saveHistory { add([item]) }
        case .failure(let e):
            notice = e.localizedDescription
        }
    }

    private func startMeter() {
        elapsed = 0
        meter?.invalidate()
        let t = Timer(timeInterval: 1.0 / 15, repeats: true) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.recording else { return }
                self.level = self.level * 0.4 + Double(self.recorder.level) * 0.6
                self.elapsed = Date().timeIntervalSince(self.startedAt)
            }
        }
        RunLoop.main.add(t, forMode: .common)
        meter = t
    }

    #if DEBUG
    /// Screenshot data (launch argument `-demo`).
    func loadDemoData() {
        let now = Date()
        history = [
            Dictation(text: "내일 오후 세 시에 팀 회의 잡아 줘", date: now.addingTimeInterval(-40), seconds: 2.1, ms: 94),
            Dictation(text: "이 브랜치에 커밋하고 머지해 줘", date: now.addingTimeInterval(-600), seconds: 2.6, ms: 118),
            Dictation(text: "Let's grab lunch at noon tomorrow.", date: now.addingTimeInterval(-3_900), seconds: 1.9, ms: 81),
            Dictation(text: "장 볼 거 메모해 줘. 우유, 계란, 사과, 그리고 커피 원두", date: now.addingTimeInterval(-90_000), seconds: 3.8, ms: 152),
        ]
        lastResult = history.first
        micPermission = .granted
        keyboardAdded = true
        modelsReady = true
    }
    #endif
}
