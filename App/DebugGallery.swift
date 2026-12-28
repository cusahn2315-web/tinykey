#if DEBUG
import AVFoundation
import SwiftUI

/// Launch arguments for screenshots in the simulator:
/// `-step N` (onboarding page), `-home`, `-demo` (sample history), `-settings`, `-gallery N` (keyboard),
/// `-practice N` (fitting the keys, N taps in), `-typing` (letter keys into a string),
/// `-store N -demo` (App Store screenshots, StoreShots.swift).
/// `-selftest a.wav,b.wav` recognizes 16 kHz mono files (absolute, or relative to Documents) and prints the text.
enum DebugLaunch {
    static let args = ProcessInfo.processInfo.arguments

    static func has(_ key: String) -> Bool { args.contains(key) }

    static func int(_ key: String) -> Int? {
        guard let i = args.firstIndex(of: key), args.indices.contains(i + 1) else { return nil }
        return Int(args[i + 1])
    }

    static func apply() {
        if let step = int("-step") {
            UserDefaults.standard.set(false, forKey: "onboarded")
            UserDefaults.standard.set(step, forKey: "onboardingStep")
        }
        if has("-home") { UserDefaults.standard.set(true, forKey: "onboarded") }
    }

    static func selfTest(_ asr: ASREngine) {
        guard let i = args.firstIndex(of: "-selftest"), args.indices.contains(i + 1) else { return }
        let documents = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        for name in args[i + 1].split(separator: ",").map(String.init) {
            let url = name.hasPrefix("/") ? URL(fileURLWithPath: name) : documents.appendingPathComponent(name)
            do {
                let file = try AVAudioFile(forReading: url)
                let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length))!
                try file.read(into: buffer)
                let pcm = Array(UnsafeBufferPointer(start: buffer.floatChannelData![0], count: Int(buffer.frameLength)))
                let t = Date()
                let text = try asr.transcribe(pcm, lang: .auto)
                print(String(format: "[selftest] %@ %.1f s, %.0f Hz, %.0f ms: %@", url.lastPathComponent,
                             Double(pcm.count) / file.processingFormat.sampleRate, file.processingFormat.sampleRate,
                             Date().timeIntervalSince(t) * 1000, text))
            } catch {
                print("[selftest] \(name): \(error)")
            }
        }
        print("[selftest] finished")
    }
}

/// `-typing`: the letter keys typing into a string, for touch tests in the simulator (it takes no other keyboards).
struct TypingBench: View {
    private final class Field: ObservableObject, TypingTarget {
        @Published var text = ""
        let typer = Typer()
        var before: String? { text }
        init() { typer.target = self }
        func insert(_ t: String) { text += t }
        func deleteBackward() { if !text.isEmpty { text.removeLast() } }

        func press(_ key: KeyLayout.Key, at: CGPoint?) {
            switch key {
            case .char(let c) where c.isASCII && c.isLetter: typer.letter(c, at: at)
            case .char(let c): typer.symbol(String(c))
            case .space: typer.space()
            case .enter: typer.symbol("\n")
            case .delete: typer.backspace()
            case .shift: typer.tapShift()
            case .hangul: typer.switchLanguage()
            default: break
            }
            objectWillChange.send()
        }
    }

    @StateObject private var field = Field()

    var body: some View {
        VStack(spacing: 0) {
            Text(field.text.isEmpty ? "-" : field.text).font(.title).accessibilityIdentifier("typed")
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            KeyboardUI(state: KeyboardUIState(needsGlobe: false, letters: true, hangul: field.typer.hangul, shift: field.typer.shift),
                       actions: KeyboardActions(key: { field.press($0, at: $1) }))
                .frame(height: KeyboardUI.height(letters: true))
                .accessibilityIdentifier("board")
                .padding(.bottom, 40)
        }
        .background(Color(white: 0.17))
    }
}

/// The letter keys, light (page 4) and dark (5): plain, fitted, and symbols.
struct LettersGallery: View {
    var dark: Bool

    /// A right thumb: everything lands low and to the right, more so far from the thumb.
    static var fitted: TouchFit {
        var fit = TouchFit()
        for (r, row) in ["qwertyuiop", "asdfghjkl", "zxcvbnm"].enumerated() {
            for (i, key) in row.enumerated() {
                let x = 0.34 - 0.055 * Double(i), y = 0.3 * sin(Double(i) * 0.9 + Double(r) * 1.7)
                for _ in 0..<40 { fit.add(key, CGPoint(x: x, y: y)) }
            }
        }
        return fit
    }

    var body: some View {
        VStack(spacing: 10) {
            face(KeyboardUIState(needsGlobe: false, letters: true), .letters)
            face(KeyboardUIState(phase: .listening, level: 0.7, elapsed: 2.4, returnLabel: "보내기", letters: true, hangul: false, shift: .on,
                                 offsets: Self.fitted.offsets()), .letters)
            face(KeyboardUIState(message: "아무 말도 들리지 않았어요", letters: true), .numbers)
            Spacer(minLength: 0)
        }
        .padding(.top, 4)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(dark ? Color.black : Color(white: 0.95))
        .environment(\.colorScheme, dark ? .dark : .light)
    }

    private func face(_ state: KeyboardUIState, _ page: KeyLayout.Page) -> some View {
        LettersFace(state: state, actions: KeyboardActions(), page: page)
            .frame(height: 250)
            .background(dark ? Color(white: 0.17) : Color(red: 0.82, green: 0.84, blue: 0.87))
    }
}

/// The keyboard's face in its states, light (pages 0, 1) and dark (2, 3).
struct KeyboardGallery: View {
    var page: Int

    private var states: [(String, KeyboardUIState)] {
        return [
            ("대기", KeyboardUIState()),
            ("마이크 켜는 중", KeyboardUIState(phase: .starting)),
            ("듣는 중", KeyboardUIState(phase: .listening, level: 0.7, elapsed: 2.4)),
            ("밀어서 취소", KeyboardUIState(phase: .listening, cancelArmed: true, level: 0.3, elapsed: 3.1)),
            ("받아쓰는 중", KeyboardUIState(phase: .processing, returnLabel: "보내기")),
            ("입력 완료", KeyboardUIState(phase: .done, lang: .ko, returnLabel: "검색")),
        ]
    }

    var body: some View {
        let scheme: ColorScheme = page >= 2 ? .dark : .light
        let slice = states[(page % 2) * 3 ..< (page % 2) * 3 + 3]
        VStack(spacing: 14) {
            ForEach(Array(slice), id: \.0) { name, state in
                VStack(alignment: .leading, spacing: 6) {
                    Text(name).font(.caption.bold()).foregroundStyle(.secondary).padding(.leading, 12)
                    KeyboardUI(state: state, actions: KeyboardActions())
                        .frame(height: 226)
                        .background(scheme == .dark ? Color(white: 0.17) : Color(red: 0.82, green: 0.84, blue: 0.87))
                        .environment(\.colorScheme, scheme)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.top, 8)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(scheme == .dark ? Color.black : Color(white: 0.95))
        .environment(\.colorScheme, scheme)
    }
}
#endif
