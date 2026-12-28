import SwiftUI

/// What the push-to-talk button shows. Shared by the keyboard and the app's own test button.
enum TalkPhase: Equatable {
    case idle, starting, listening, processing, done     // starting: pressed, the microphone is opening
}

/// The big hold-to-talk button (visual only; attach `talkGesture`).
struct TalkButton: View {
    var phase: TalkPhase
    var cancelArmed = false
    var level: Double = 0
    var elapsed: Double = 0
    var idleTitle = "누르고 말하기"
    var cornerRadius: CGFloat = 22
    var compact = false

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: cornerRadius, style: .continuous) }

    var body: some View {
        ZStack {
            shape.fill(fill)
            if phase == .processing { Shimmer().clipShape(shape) }
            content.padding(.horizontal, 18)
        }
        .shadow(color: glow, radius: phase == .listening && !cancelArmed ? 16 : 6, y: 3)
        .scaleEffect(phase == .listening || phase == .starting ? 0.985 : 1)
        .animation(.spring(response: 0.28, dampingFraction: 0.72), value: phase)
        .animation(.easeOut(duration: 0.15), value: cancelArmed)
        .contentShape(shape)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityText)
        .accessibilityAddTraits(.isButton)
    }

    private var fill: AnyShapeStyle {
        switch phase {
        case .listening: return cancelArmed ? AnyShapeStyle(Color(white: 0.32)) : AnyShapeStyle(Theme.listenGradient)
        default: return AnyShapeStyle(Theme.signal)
        }
    }

    private var glow: Color {
        switch phase {
        case .listening: return cancelArmed ? .clear : Theme.listen.opacity(0.45)
        default: return Theme.mint.opacity(0.22)
        }
    }

    @ViewBuilder private var content: some View {
        switch phase {
        case .idle:
            label("mic.fill", idleTitle).foregroundStyle(Theme.ink)
        case .starting:
            label("mic.fill", "마이크 켜는 중").foregroundStyle(Theme.ink.opacity(0.55))
        case .listening where cancelArmed:
            label("xmark", "놓으면 취소").foregroundStyle(.white)
        case .listening:
            HStack(spacing: 14) {
                Waveform(level: level, bars: compact ? 24 : 26, height: compact ? 34 : 84, barWidth: compact ? 3.5 : 4.5, color: .white)
                Text(Self.clock(elapsed))
                    .font(.system(size: 17, weight: .semibold).monospacedDigit())
                    .foregroundStyle(.white)
            }
        case .processing:
            HStack(spacing: 10) {
                ProgressView().tint(Theme.ink)
                Text("받아쓰는 중…").font(.system(size: 17, weight: .semibold))
            }
            .foregroundStyle(Theme.ink)
        case .done:
            label("checkmark", "입력했어요").foregroundStyle(Theme.ink)
        }
    }

    private func label(_ icon: String, _ text: String) -> some View {
        HStack(spacing: 9) {
            Image(systemName: icon).font(.system(size: compact ? 16 : 19, weight: .bold))
            Text(text).font(.system(size: compact ? 16 : 17, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
        }
    }

    private var accessibilityText: String {
        switch phase {
        case .idle: return idleTitle
        case .starting: return "마이크 켜는 중"
        case .listening: return cancelArmed ? "놓으면 취소" : "듣는 중"
        case .processing: return "받아쓰는 중"
        case .done: return "입력했어요"
        }
    }

    static func clock(_ seconds: Double) -> String {
        let s = max(0, Int(seconds))
        return String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// A light band sweeping across, while recognizing.
struct Shimmer: View {
    var body: some View {
        TimelineView(.animation) { ctx in
            GeometryReader { geo in
                let w = geo.size.width
                let p = ctx.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.3) / 1.3
                LinearGradient(colors: [.clear, .white.opacity(0.45), .clear], startPoint: .leading, endPoint: .trailing)
                    .frame(width: w * 0.4)
                    .offset(x: -w * 0.4 + CGFloat(p) * w * 1.4)
            }
        }
        .allowsHitTesting(false)
    }
}

/// Hold to talk; slide up to cancel.
private struct TalkGesture: ViewModifier {
    var began: () -> Void
    var armed: (Bool) -> Void
    var ended: (Bool) -> Void          // true: cancelled
    @State private var active = false
    @State private var cancel = false
    @GestureState private var touching = false

    func body(content: Content) -> some View {
        content
            .gesture(
                DragGesture(minimumDistance: 0)
                    .updating($touching) { _, state, _ in state = true }
                    .onChanged { value in
                        if !active { active = true; cancel = false; began() }
                        let c = value.translation.height < -50
                        if c != cancel { cancel = c; armed(c) }
                    }
                    .onEnded { _ in
                        let c = cancel
                        active = false; cancel = false
                        ended(c)
                    }
            )
            .onChange(of: touching) { _, down in
                // The system took the touch away (e.g. the keyboard went away): treat it as a cancel.
                if !down && active { active = false; cancel = false; ended(true) }
            }
    }
}

extension View {
    func talkGesture(began: @escaping () -> Void, armed: @escaping (Bool) -> Void,
                     ended: @escaping (Bool) -> Void) -> some View {
        modifier(TalkGesture(began: began, armed: armed, ended: ended))
    }
}

// MARK: - the keyboard's face (also drawn by the app for previews)

struct KeyPalette {
    var key: Color, special: Color, label: Color, shadow: Color

    static func of(_ scheme: ColorScheme) -> KeyPalette {
        scheme == .dark
            ? KeyPalette(key: Color(white: 0.42), special: Color(white: 0.27), label: .white, shadow: .black.opacity(0.4))
            : KeyPalette(key: .white, special: Color(red: 0.69, green: 0.71, blue: 0.75), label: .black, shadow: .black.opacity(0.3))
    }
}

private struct KeyStyle: ButtonStyle {
    var fill: Color
    var pressed: Color
    var palette: KeyPalette
    var text: Color? = nil

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(configuration.isPressed ? pressed : fill)
                    .shadow(color: palette.shadow, radius: 0, x: 0, y: 1)
            )
            .foregroundStyle(text ?? palette.label)
            .contentShape(Rectangle())
    }
}

struct KeyboardUIState {
    var phase: TalkPhase = .idle
    var cancelArmed = false
    var level: Double = 0
    var elapsed: Double = 0
    var lang: TK.Lang = .auto
    var message = ""
    var needsGlobe = true
    var returnLabel: String? = nil
    // the letter keys
    var letters = false
    var hangul = true
    var shift = Typer.Shift.off
    var offsets: [Character: CGPoint] = [:]
}

struct KeyboardActions {
    var pressBegan: () -> Void = {}
    var cancelArmed: (Bool) -> Void = { _ in }
    var pressEnded: (Bool) -> Void = { _ in }
    var cycleLang: () -> Void = {}
    var globe: () -> Void = {}
    var type: (String) -> Void = { _ in }
    var backspace: () -> Void = {}
    var newline: () -> Void = {}
    var showLetters: (Bool) -> Void = { _ in }
    var key: (KeyLayout.Key, CGPoint?) -> Void = { _, _ in }
    var moveCursor: (Int) -> Void = { _ in }
}

struct KeyboardUI: View {
    var state: KeyboardUIState
    var actions: KeyboardActions
    @Environment(\.colorScheme) private var scheme
    @GestureState private var deleteDown = false
    @State private var repeatTimer: Timer?

    static func height(letters: Bool, compact: Bool = false) -> CGFloat { !letters ? 226 : compact ? 208 : 264 }

    var body: some View {
        if state.letters { LettersFace(state: state, actions: actions) } else { talkFace }
    }

    private var talkFace: some View {
        let p = KeyPalette.of(scheme)
        return VStack(spacing: 8) {
            topBar(p)
            TalkButton(phase: state.phase, cancelArmed: state.cancelArmed, level: state.level, elapsed: state.elapsed)
                .talkGesture(began: actions.pressBegan, armed: actions.cancelArmed, ended: actions.pressEnded)
            bottomRow(p)
        }
        .padding(.horizontal, 6)
        .padding(.top, 6)
        .padding(.bottom, 4)
        .onChange(of: deleteDown) { _, down in down ? startDeleting() : stopDeleting() }
        .onDisappear(perform: stopDeleting)
    }

    private func topBar(_ p: KeyPalette) -> some View {
        HStack(spacing: 8) {
            Button(action: actions.cycleLang) {
                Text(state.lang.short)
                    .font(.system(size: 13, weight: .semibold))
                    .frame(minWidth: 44)
                    .frame(height: 28)
                    .background(Capsule().fill(p.special))
                    .foregroundStyle(p.label)
            }
            .buttonStyle(.plain)
            .frame(width: 64, alignment: .leading)
            .accessibilityLabel("언어: \(state.lang.label)")

            Text(hint)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(state.message.isEmpty ? p.label.opacity(0.55) : p.label.opacity(0.85))
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .frame(maxWidth: .infinity)

            Button { actions.showLetters(true) } label: {
                Text("가A")
                    .font(.system(size: 13, weight: .semibold))
                    .frame(minWidth: 44)
                    .frame(height: 28)
                    .background(Capsule().fill(p.special))
                    .foregroundStyle(p.label)
            }
            .buttonStyle(.plain)
            .frame(width: 64, alignment: .trailing)
            .accessibilityLabel("글자 자판")
        }
        .frame(height: 30)
    }

    private var hint: String {
        if !state.message.isEmpty { return state.message }
        switch state.phase {
        case .listening: return state.cancelArmed ? "손을 떼면 취소돼요" : "위로 밀면 취소"
        case .processing: return "기기 안에서 받아쓰는 중"
        case .done: return "입력했어요"
        case .idle, .starting: return "누른 채로 말하고, 떼면 입력"
        }
    }

    private func bottomRow(_ p: KeyPalette) -> some View {
        HStack(spacing: 6) {
            if state.needsGlobe {
                Button(action: actions.globe) { Image(systemName: "globe").font(.system(size: 18)) }
                    .buttonStyle(KeyStyle(fill: p.special, pressed: p.key, palette: p))
                    .frame(width: 42)
                    .accessibilityLabel("다음 키보드")
            }
            ForEach([",", ".", "?"], id: \.self) { s in
                Button { actions.type(s) } label: { Text(s).font(.system(size: 20)) }
                    .buttonStyle(KeyStyle(fill: p.key, pressed: p.special, palette: p))
                    .frame(width: 34)
            }
            Button { actions.type(" ") } label: { Text("스페이스").font(.system(size: 15)) }
                .buttonStyle(KeyStyle(fill: p.key, pressed: p.special, palette: p))
            deleteKey(p).frame(width: 48)
            Button(action: actions.newline) {
                if let label = state.returnLabel {
                    Text(label).font(.system(size: 15, weight: .semibold))
                } else {
                    Image(systemName: "return").font(.system(size: 17))
                }
            }
            .buttonStyle(state.returnLabel == nil
                         ? KeyStyle(fill: p.special, pressed: p.key, palette: p)
                         : KeyStyle(fill: .blue, pressed: .blue.opacity(0.7), palette: p, text: .white))
            .frame(width: state.returnLabel == nil ? 52 : 64)
            .accessibilityLabel(state.returnLabel ?? "줄바꿈")
        }
        .frame(height: 44)
    }

    private func deleteKey(_ p: KeyPalette) -> some View {
        Image(systemName: deleteDown ? "delete.left.fill" : "delete.left")
            .font(.system(size: 18))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(deleteDown ? p.key : p.special)
                    .shadow(color: p.shadow, radius: 0, x: 0, y: 1)
            )
            .foregroundStyle(p.label)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).updating($deleteDown) { _, state, _ in state = true })
            .accessibilityElement()
            .accessibilityLabel("지우기")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { actions.backspace() }
    }

    /// One delete on touch, then repeats while held. Stops on release or when the touch is taken away.
    private func startDeleting() {
        actions.backspace()
        repeatTimer?.invalidate()
        repeatTimer = Timer.scheduledTimer(withTimeInterval: 0.45, repeats: false) { _ in
            repeatTimer = Timer.scheduledTimer(withTimeInterval: 0.08, repeats: true) { _ in actions.backspace() }
        }
    }

    private func stopDeleting() {
        repeatTimer?.invalidate()
        repeatTimer = nil
    }
}
