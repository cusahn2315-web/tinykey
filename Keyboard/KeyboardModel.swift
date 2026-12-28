import SwiftUI
import UIKit

/// Lives for the whole extension process (controllers come and go). Hold: record. Release: recognize and type.
/// Everything happens here, in the keyboard. The microphone is on only while the button is held, unless the user wants it
/// kept open (muted) for as long as the keyboard is there.
final class KeyboardModel: ObservableObject {
    static let shared = KeyboardModel()

    @Published var phase: TalkPhase = .idle
    @Published var cancelArmed = false
    @Published var level: Double = 0
    @Published var elapsed: Double = 0
    @Published var message = ""
    @Published var lang: TK.Lang = .auto
    @Published var needsGlobe = true
    @Published var fullAccess = true
    @Published var returnLabel: String?
    @Published var letters = false          // letter keys instead of the big button
    @Published var hangul = true
    @Published var shift = Typer.Shift.off
    @Published var offsets: [Character: CGPoint] = [:]

    private weak var controller: UIInputViewController?   // nil while the keyboard is not on screen
    private let field = Field()
    private let typer = Typer()
    private let mic = WebMic()
    private let asr = ASREngine()
    private let asrQueue = DispatchQueue(label: "tinykey.asr", qos: .userInitiated)
    private var pressing = false
    private var take = 0                    // one per press; a result of an earlier take is dropped
    private var talkedInto: UUID?           // the field it was spoken into
    private var samples: [Float] = []
    private var loudness = Loudness()
    private var pressedAt = Date()
    private var heardAt: Date?              // first audio of this take
    private var meter: Timer?
    private var messageReset: DispatchWorkItem?
    private let haptic = UIImpactFeedbackGenerator(style: .medium)
    private let tick = UIImpactFeedbackGenerator(style: .light)
    private static let accessHint = "설정에서 ‘전체 접근 허용’을 켜야 받아쓸 수 있어요"

    var uiState: KeyboardUIState {
        KeyboardUIState(phase: phase, cancelArmed: cancelArmed, level: level, elapsed: elapsed, lang: lang,
                        message: message, needsGlobe: needsGlobe, returnLabel: returnLabel,
                        letters: letters, hangul: hangul, shift: shift, offsets: offsets)
    }

    var actions: KeyboardActions {
        KeyboardActions(
            pressBegan: { [weak self] in self?.pressBegan() },
            cancelArmed: { [weak self] in self?.setCancelArmed($0) },
            pressEnded: { [weak self] in self?.pressEnded(cancelled: $0) },
            cycleLang: { [weak self] in self?.cycleLang() },
            globe: { [weak self] in self?.controller?.advanceToNextInputMode() },
            type: { [weak self] s in self?.typed { s == " " ? $0.space() : $0.symbol(s) } },
            backspace: { [weak self] in self?.typed { $0.backspace() } },
            newline: { [weak self] in self?.typed { $0.symbol("\n") } },
            showLetters: { [weak self] in self?.showLetters($0) },
            key: { [weak self] in self?.key($0, at: $1) },
            moveCursor: { [weak self] steps in
                self?.typer.finish()
                self?.controller?.textDocumentProxy.adjustTextPosition(byCharacterOffset: steps)
            })
    }

    private init() {
        typer.target = field
        mic.onAudio = { [weak self] in self?.heard($0) }
        mic.onEnded = { [weak self] in self?.micEnded($0) }
    }

    // MARK: lifecycle

    func appear(_ c: UIInputViewController) {
        controller = c
        field.proxy = c.textDocumentProxy
        needsGlobe = c.needsInputModeSwitchKey
        fullAccess = c.hasFullAccess
        fieldChanged()
        guard fullAccess else {
            letters = true                  // it cannot listen, but it can type
            // No microphone and no shared container; the keys still work.
            Notifier.shared.post(.kbdLimited)
            message = Self.accessHint
            return
        }
        if message == Self.accessHint { message = "" }
        TK.keyboardSeen = Date()
        Notifier.shared.post(.kbdFull)
        let prefs = TK.prefs
        lang = prefs.lang
        letters = prefs.letters
        typer.hangul = prefs.hangul
        typer.fit = TK.touchFit
        offsets = prefs.fitKeys ? typer.fit.offsets() : [:]     // the keys only move between two appearances
        typer.reset()
        showTyper()
        mic.attach(to: c.view)             // loads the capture page; the microphone stays off ...
        mic.hold(prefs.keepMic)            // ... unless the user wants it at hand
    }

    func disappear(_ c: UIInputViewController) {
        guard controller === c else { return }     // a newer controller already took over
        if pressing { pressEnded(cancelled: true) }
        mic.hold(false)
        controller = nil
        field.proxy = nil
        typer.reset()
        if let fit = typer.takeFit(), fullAccess, TK.prefs.fitKeys { TK.touchFit = fit }
        asrQueue.async { [asr] in asr.unload() }
    }

    func memoryWarning() {
        TK.log("kbd", "memory warning (\(phase))")
        if phase == .idle { asrQueue.async { [asr] in asr.unload() } }
    }

    // MARK: push-to-talk

    func pressBegan() {
        guard fullAccess else { flash(Self.accessHint); return }
        guard phase == .idle || phase == .done else { return }
        message = ""
        typer.finish()
        take += 1
        pressing = true
        talkedInto = controller?.textDocumentProxy.documentIdentifier
        cancelArmed = false
        samples.removeAll(keepingCapacity: true)
        loudness = Loudness()
        heardAt = nil
        pressedAt = Date()
        phase = .starting
        tick.impactOccurred()
        haptic.prepare()
        mic.start()
        asrQueue.async { [asr, lang] in asr.prepare(lang) }
        let started = take
        DispatchQueue.main.asyncAfter(deadline: .now() + 4) { [weak self] in
            guard let self, self.take == started, self.pressing, self.heardAt == nil else { return }
            TK.log("kbd", "no audio after 4 s")
            self.abandon("마이크가 켜지지 않았어요. 다시 눌러 주세요")
            self.mic.renew()
        }
    }

    private func heard(_ pcm: [Float]) {
        samples.append(contentsOf: pcm)
        loudness.hear(pcm)
        guard pressing else { return }              // the short tail after the release
        if heardAt == nil {
            heardAt = Date()
            phase = .listening
            haptic.impactOccurred()
            startMeter()
            TK.log("kbd", "listening after \(ms(since: pressedAt)) ms \(mic.opening)")
        }
        if Double(samples.count) / 16_000 >= TK.maxSeconds { pressEnded(cancelled: false) }
    }

    func setCancelArmed(_ armed: Bool) {
        guard pressing else { return }
        cancelArmed = armed
        tick.impactOccurred()
    }

    func pressEnded(cancelled: Bool) {
        guard pressing else { return }
        if cancelled { tick.impactOccurred(); abandon(nil); return }
        guard let heardAt, Date().timeIntervalSince(heardAt) >= 0.3 else {
            abandon("버튼을 누른 채로 말하고, 다 말하면 떼세요")
            return
        }
        release()
        // People let go on their last syllable, and the last buffers are still on their way.
        let ending = take
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in
            guard let self, self.take == ending, self.phase == .processing else { return }
            self.mic.stop()
            self.recognize()
        }
    }

    /// The button is up (or as good as): show "processing".
    private func release() {
        pressing = false
        cancelArmed = false
        stopMeter()
        phase = .processing
        tick.impactOccurred()
    }

    private func abandon(_ why: String?) {
        take += 1
        mic.stop()
        pressing = false
        cancelArmed = false
        samples.removeAll()
        stopMeter()
        phase = .idle
        if let why { flash(why) }
    }

    /// The microphone closed by itself (a call, no permission, ...). Keep what was said, if anything.
    private func micEnded(_ reason: String) {
        TK.log("kbd", "mic ended: \(reason)")
        guard pressing else { return }              // in the tail: recognition starts anyway
        if samples.count > 8_000 {
            release()
            recognize()
        } else {
            abandon(reason.hasPrefix("NotAllowed") ? "tinykey 앱에서 마이크를 허용해 주세요" : "마이크를 켜지 못했어요. 다시 눌러 주세요")
        }
    }

    private func recognize() {
        let pcm = samples, lang = lang, current = take
        samples.removeAll()
        asrQueue.async { [asr, weak self] in
            let t = Date()
            let result = Result { try asr.transcribe(pcm, lang: lang) }
            let took = Int(Date().timeIntervalSince(t) * 1000)
            DispatchQueue.main.async {
                guard let self, self.take == current else { return }
                self.finish(result, seconds: Double(pcm.count) / 16_000, ms: took)
            }
        }
    }

    private func finish(_ result: Result<String, Error>, seconds: Double, ms: Int) {
        phase = .idle
        guard case .success(let text) = result else {
            TK.log("kbd", "recognition failed: \(result)")
            flash("받아쓰지 못했어요. 다시 말해 주세요")
            return
        }
        TK.log("kbd", String(format: "%.1f s in %d ms, %d chars", seconds, ms, text.count))
        guard !text.isEmpty else { flash("아무 말도 들리지 않았어요"); return }
        // Another field, or none, by now: only the history gets it.
        if let proxy = controller?.textDocumentProxy, proxy.documentIdentifier == talkedInto {
            if let last = proxy.documentContextBeforeInput?.last, !last.isWhitespace { proxy.insertText(" ") }
            proxy.insertText(text)
        }
        if TK.prefs.saveHistory { Inbox.add(Dictation(text: text, seconds: seconds, ms: ms)) }
        Notifier.shared.post(.dictated)
        phase = .done
        let current = take
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.1) { [weak self] in
            if let self, self.take == current, self.phase == .done { self.phase = .idle }
        }
    }

    // MARK: typing

    private func key(_ key: KeyLayout.Key, at: CGPoint?) {
        UIDevice.current.playInputClick()
        switch key {
        case .char(let c) where c.isASCII && c.isLetter: typed { $0.letter(c, at: at) }
        case .char(let c): typed { $0.symbol(String(c)) }
        case .space: typed { $0.space() }
        case .enter: typed { $0.symbol("\n") }
        case .delete: typed { $0.backspace() }
        case .shift: typed { $0.tapShift() }
        case .hangul:
            typed { $0.switchLanguage() }
            if fullAccess { var p = TK.prefs; p.hangul = typer.hangul; TK.prefs = p }
        case .globe: controller?.advanceToNextInputMode()
        case .page: break
        }
    }

    private func typed(_ change: (Typer) -> Void) {
        change(typer)
        showTyper()
    }

    private func showTyper() {
        if hangul != typer.hangul { hangul = typer.hangul }
        if shift != typer.shift { shift = typer.shift }
    }

    private func showLetters(_ on: Bool) {
        letters = on
        if fullAccess { var p = TK.prefs; p.letters = on; TK.prefs = p }
    }

    /// The text, or the field itself, changed; possibly by our own typing.
    func fieldChanged() {
        updateReturnKey()
        typer.capitals = controller?.textDocumentProxy.autocapitalizationType != UITextAutocapitalizationType.none
        typed { $0.updateCapitals() }
    }

    // MARK: other keys

    func cycleLang() {
        lang = lang.next
        if fullAccess { var p = TK.prefs; p.lang = lang; TK.prefs = p }
        tick.impactOccurred()
    }

    private func updateReturnKey() {
        switch controller?.textDocumentProxy.returnKeyType ?? .default {
        case .go: returnLabel = "이동"
        case .google, .yahoo, .search: returnLabel = "검색"
        case .join: returnLabel = "가입"
        case .next: returnLabel = "다음"
        case .route: returnLabel = "경로"
        case .send: returnLabel = "보내기"
        case .done: returnLabel = "완료"
        case .continue: returnLabel = "계속"
        case .emergencyCall: returnLabel = "긴급"
        default: returnLabel = nil
        }
    }

    // MARK: helpers

    private func ms(since t: Date) -> Int { Int(Date().timeIntervalSince(t) * 1000) }

    private func flash(_ text: String) {
        message = text
        messageReset?.cancel()
        guard text != Self.accessHint else { return }     // stays until it is switched on
        let w = DispatchWorkItem { [weak self] in
            if self?.message == text { self?.message = "" }
        }
        messageReset = w
        DispatchQueue.main.asyncAfter(deadline: .now() + 3, execute: w)
    }

    private func startMeter() {
        elapsed = 0
        level = 0
        meter?.invalidate()
        let t = Timer(timeInterval: 1.0 / 30, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.level = self.loudness.level
            self.elapsed = Date().timeIntervalSince(self.heardAt ?? Date())
        }
        RunLoop.main.add(t, forMode: .common)
        meter = t
    }

    private func stopMeter() {
        meter?.invalidate()
        meter = nil
        level = 0
    }
}

/// The text field in the app being typed into.
private final class Field: TypingTarget {
    weak var proxy: UITextDocumentProxy?
    var before: String? { proxy?.documentContextBeforeInput }
    func insert(_ text: String) { proxy?.insertText(text) }
    func deleteBackward() { proxy?.deleteBackward() }
}
