import SwiftUI
import UIKit

/// Welcome → microphone → privacy (right before Settings asks for Full Access) → add the keyboard → answer by voice →
/// fit the letter keys to the hand → use it anywhere. The step is remembered: iOS may end the app while the user is in Settings.
struct OnboardingView: View {
    @AppStorage("onboardingStep") private var step = 0
    @State private var forward = true
    private let onFinish: () -> Void
    private let lastStep = 6

    init(onFinish: @escaping () -> Void) { self.onFinish = onFinish }

    var body: some View {
        ZStack {
            GlowBackground(step: step)
            VStack(spacing: 0) {
                header
                ZStack {
                    page(step)
                        .id(step)
                        .transition(.asymmetric(
                            insertion: .offset(x: forward ? 56 : -56).combined(with: .opacity),
                            removal: .offset(x: forward ? -56 : 56).combined(with: .opacity)))
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
    }

    @ViewBuilder private func page(_ s: Int) -> some View {
        switch s {
        case 0: WelcomePage { go(1) }
        case 1: MicPage { go(2) }
        case 2: PrivacyPage { go(3) }
        case 3: KeyboardSetupPage(next: { go(4) }, later: finish)
        case 4: TryPage { go(5) }
        case 5: FitPractice(onboarding: { go(6) })
        default: EverywherePage(finish: finish)
        }
    }

    private func finish() {
        onFinish()
        step = 0
    }

    private func go(_ s: Int) {
        forward = s > step
        // Next run loop, so the page being removed already carries the new direction.
        DispatchQueue.main.async {
            withAnimation(.spring(response: 0.5, dampingFraction: 0.9)) { step = max(0, min(lastStep, s)) }
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            Button { go(step - 1) } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 16, weight: .semibold))
                    .frame(width: 36, height: 36)
                    .background(Circle().fill(Color.white.opacity(0.07)))
            }
            .opacity(step > 0 ? 1 : 0)
            .disabled(step == 0)
            .accessibilityLabel("이전")
            StepProgress(current: step, total: lastStep)
                .opacity(step > 0 ? 1 : 0)
            Color.clear.frame(width: 36, height: 36)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 16)
        .frame(height: 52)
        .animation(.easeInOut(duration: 0.25), value: step)
    }
}

struct StepProgress: View {
    var current: Int
    var total: Int

    var body: some View {
        HStack(spacing: 6) {
            ForEach(1...total, id: \.self) { i in
                Capsule()
                    .fill(i <= current ? AnyShapeStyle(Theme.signal) : AnyShapeStyle(Color.white.opacity(0.12)))
                    .frame(height: 4)
            }
        }
        .animation(.spring(response: 0.5, dampingFraction: 0.85), value: current)
        .accessibilityElement()
        .accessibilityLabel("\(total)단계 중 \(current)단계")
    }
}

/// Eyebrow, title, subtitle, a visual, and the buttons pinned to the bottom.
struct PageScaffold<Visual: View, Actions: View>: View {
    var eyebrow: String
    var title: String
    var subtitle: String? = nil
    var followsEnd = false          // like a chat: stay at the bottom as it grows
    @ViewBuilder var visual: () -> Visual
    @ViewBuilder var actions: () -> Actions

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 12) {
                    Text(eyebrow)
                        .font(.system(size: 13, weight: .bold))
                        .tracking(0.6)
                        .foregroundStyle(Theme.mint)
                        .staggerIn(0)
                    Text(title)
                        .font(.system(size: 31, weight: .bold))
                        .tracking(-0.6)
                        .lineSpacing(2)
                        .foregroundStyle(.white)
                        .fixedSize(horizontal: false, vertical: true)
                        .staggerIn(1)
                    if let subtitle {
                        Text(subtitle)
                            .font(.system(size: 16))
                            .foregroundStyle(Theme.dim)
                            .lineSpacing(4)
                            .fixedSize(horizontal: false, vertical: true)
                            .staggerIn(2)
                    }
                    visual()
                        .padding(.top, 14)
                        .staggerIn(3)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 24)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .defaultScrollAnchor(followsEnd ? .bottom : nil, for: .sizeChanges)
            VStack(spacing: 4) { actions() }
                .padding(.horizontal, 24)
                .padding(.bottom, 10)
        }
    }
}

// MARK: - 0 welcome

/// The two things tinykey is: dictation that stays on the phone and costs nothing, and keys that fit the hand.
struct WelcomePage: View {
    var next: () -> Void

    var body: some View {
        GeometryReader { geo in
            let small = geo.size.height < 640
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                DictationDemo()
                    .scaleEffect(small ? 0.8 : 1)
                    .frame(height: small ? 172 : 218)
                    .padding(.horizontal, 24)
                Spacer(minLength: 14)
                VStack(spacing: small ? 14 : 20) {
                    Text("말로 쓰고,\n손에 맞춰 쳐요")
                        .font(.system(size: small ? 31 : 36, weight: .bold))
                        .tracking(-0.8)
                        .lineSpacing(2)
                        .multilineTextAlignment(.center)
                        .foregroundStyle(.white)
                        .staggerIn(0)
                    VStack(spacing: 10) {
                        FeatureRow(icon: "mic.fill", title: "구독 없는 받아쓰기", detail: "서버 없이 iPhone 안에서만. 목소리는 어디로도 가지 않아요.")
                            .staggerIn(1)
                        FeatureRow(icon: "hand.tap.fill", title: "손에 맞춰지는 자판", detail: "엄지가 닿는 자리를 배워 키 모양이 바뀌어요.")
                            .staggerIn(2)
                    }
                }
                .padding(.horizontal, 24)
                Spacer(minLength: 14)
                Button("시작하기", action: next)
                    .buttonStyle(SignalButtonStyle())
                    .padding(.horizontal, 24)
                    .padding(.bottom, 10)
                    .staggerIn(3)
            }
        }
    }
}

/// A voice waveform that "speaks" and then types the sentence, in a loop.
struct DictationDemo: View {
    private let lines = ["내일 오후 세 시에 회의 잡아 줘", "이 브랜치에 커밋하고 머지해 줘", "Let's grab lunch at noon", "장 볼 거: 우유, 계란, 사과"]

    var body: some View {
        TimelineView(.animation) { ctx in
            let t = ctx.date.timeIntervalSinceReferenceDate
            let cycle = 5.2, listenFor = 1.7
            let line = lines[Int(t / cycle) % lines.count]
            let local = t.truncatingRemainder(dividingBy: cycle)
            let listening = local < listenFor
            let typed = listening ? 0 : min(line.count, Int((local - listenFor) / 0.05) + 1)
            VStack(spacing: 26) {
                ZStack {
                    Circle()
                        .fill(Theme.mint.opacity(listening ? 0.20 : 0.07))
                        .frame(width: 190, height: 190)
                        .blur(radius: 30)
                    Theme.signal
                        .mask(Waveform(level: listening ? 0.9 : 0.12, bars: 24, height: 92, barWidth: 5, color: .white))
                        .frame(width: 24 * 5 + 23 * 5, height: 92)
                }
                .frame(height: 130)
                .animation(.easeInOut(duration: 0.35), value: listening)
                HStack(spacing: 1) {
                    Text(String(line.prefix(typed)))
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                    Rectangle()
                        .fill(Theme.mint)
                        .frame(width: 2, height: 22)
                        .opacity(listening || Int(t * 2.4) % 2 == 0 ? 1 : 0)
                    Spacer(minLength: 0)
                }
                .font(.system(size: 19, weight: .medium))
                .foregroundStyle(.white)
                .padding(.horizontal, 18)
                .frame(height: 62)
                .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Theme.ink2.opacity(0.9)))
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(Theme.line))
            }
        }
        .accessibilityHidden(true)
    }
}

// MARK: - 1 microphone

struct MicPage: View {
    @EnvironmentObject private var model: AppModel
    var next: () -> Void

    var body: some View {
        PageScaffold(eyebrow: "마이크",
                     title: model.micGranted ? "준비됐어요" : "마이크를\n허용해 주세요",
                     subtitle: model.micPermission == .denied
                        ? "설정에서 tinykey의 마이크를 켜 주세요."
                        : "버튼을 누르고 있는 동안에만 마이크가 켜져요. 손을 떼면 바로 꺼지고, 녹음은 남지 않아요.") {
            MicOrb(granted: model.micGranted)
                .frame(maxWidth: .infinity)
                .frame(height: 290)
        } actions: {
            if model.micGranted {
                Button("다음", action: next).buttonStyle(SignalButtonStyle())
            } else if model.micPermission == .denied {
                Button("설정 열기") { openSystemSettings() }.buttonStyle(SignalButtonStyle())
            } else {
                Button("마이크 허용") {
                    Task {
                        await model.requestMic()
                        if model.micGranted {
                            try? await Task.sleep(for: .milliseconds(650))
                            next()
                        }
                    }
                }
                .buttonStyle(SignalButtonStyle())
            }
        }
    }
}

struct MicOrb: View {
    var granted: Bool
    @State private var pulse = false

    var body: some View {
        ZStack {
            ForEach(0..<3, id: \.self) { i in
                Circle()
                    .stroke(Theme.mint.opacity(0.30 - Double(i) * 0.08), lineWidth: 1.2)
                    .frame(width: 132 + CGFloat(i) * 58, height: 132 + CGFloat(i) * 58)
                    .scaleEffect(pulse ? 1.06 : 0.94)
                    .animation(.easeInOut(duration: 1.8).repeatForever(autoreverses: true).delay(Double(i) * 0.25), value: pulse)
            }
            Circle()
                .fill(Theme.signal)
                .frame(width: 112, height: 112)
                .shadow(color: Theme.mint.opacity(0.45), radius: 28)
            Image(systemName: granted ? "checkmark" : "mic.fill")
                .font(.system(size: 42, weight: .bold))
                .foregroundStyle(Theme.ink)
                .contentTransition(.symbolEffect(.replace))
        }
        .animation(.spring(response: 0.4, dampingFraction: 0.7), value: granted)
        .onAppear { pulse = true }
    }
}

// MARK: - 2 privacy

struct PrivacyPage: View {
    var next: () -> Void

    var body: some View {
        PageScaffold(eyebrow: "개인정보", title: "설정을 켜기 전에,\n약속할게요") {
            VStack(spacing: 10) {
                FeatureRow(icon: "cpu", title: "목소리는 iPhone을 떠나지 않아요",
                           detail: "녹음도 인식도 키보드 안에서 끝나요. 받아쓴 뒤에는 바로 지워요.")
                FeatureRow(icon: "airplane", title: "구독도, 계정도, 인터넷도 없어요",
                           detail: "서버가 없으니 낼 요금도 없어요. 비행기 모드에서도 똑같이 받아써요.")
                FeatureRow(icon: "keyboard", title: "무엇을 쳤는지 저장하지 않아요",
                           detail: "키를 맞추려고 누른 자리의 평균만 남겨요.")
                FeatureRow(icon: "hand.raised.fill", title: "‘전체 접근 허용’은 마이크용이에요",
                           detail: "iOS는 이 설정이 켜진 키보드에만 마이크를 허락해요. 켤 때 나오는 경고는 모든 키보드에 똑같이 나와요.")
            }
        } actions: {
            Button("좋아요", action: next).buttonStyle(SignalButtonStyle())
        }
    }
}

// MARK: - 3 add the keyboard

struct KeyboardSetupPage: View {
    @EnvironmentObject private var model: AppModel
    var next: () -> Void
    var later: () -> Void
    @State private var opened = false

    var body: some View {
        PageScaffold(eyebrow: "키보드", title: model.keyboardAdded ? "키보드가\n추가됐어요" : "tinykey 키보드를\n추가해 주세요") {
            VStack(alignment: .leading, spacing: 22) {
                SettingsMock()
                if model.keyboardAdded {
                    StatusChip(icon: "checkmark.circle.fill", text: "tinykey 키보드를 찾았어요", tint: Theme.mint)
                        .transition(.scale(scale: 0.9).combined(with: .opacity))
                } else {
                    VStack(alignment: .leading, spacing: 13) {
                        NumberedRow(n: 1, text: "아래 버튼으로 설정 열기")
                        NumberedRow(n: 2, text: "‘키보드’ 누르기")
                        NumberedRow(n: 3, text: "‘tinykey’와 ‘전체 접근 허용’ 켜기")
                    }
                    Text(opened ? "아직 tinykey 키보드가 보이지 않아요. 두 스위치를 모두 켰는지 확인해 주세요."
                                : "켜고 돌아오면 자동으로 다음으로 넘어가요.")
                        .font(.system(size: 14))
                        .foregroundStyle(opened ? .orange : Theme.dim)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .animation(.spring(response: 0.4, dampingFraction: 0.8), value: model.keyboardAdded)
        } actions: {
            if model.keyboardAdded {
                Button("다음", action: next).buttonStyle(SignalButtonStyle())
            } else {
                Button("설정 열기") {
                    openSystemSettings()
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1) { opened = true }
                }
                .buttonStyle(SignalButtonStyle())
                Button("나중에 할게요", action: later).buttonStyle(TextLinkStyle())
            }
        }
        .task {
            guard !model.keyboardAdded else { return }        // came back to this page: let them read it
            while !Task.isCancelled && !model.keyboardAdded {
                try? await Task.sleep(for: .seconds(0.5))
                model.refreshKeyboard()
            }
            guard !Task.isCancelled else { return }
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            try? await Task.sleep(for: .seconds(1.1))
            if !Task.isCancelled { next() }
        }
    }
}

/// A looping, miniature Settings: tap "키보드", then switch on "tinykey" and "전체 접근 허용".
struct SettingsMock: View {
    @State private var phase = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ZStack {
                HStack(spacing: 4) {
                    Image(systemName: "chevron.left").font(.system(size: 15, weight: .semibold))
                    Text(phase >= 2 ? "tinykey" : "앱").font(.system(size: 15))
                    Spacer()
                }
                .foregroundStyle(Color.blue)
                Text(phase >= 2 ? "키보드" : "tinykey")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
            }
            .animation(nil, value: phase)
            ZStack {
                if phase < 2 {
                    MockGroup {
                        MockRow(icon: "mic.fill", tint: .orange, title: "마이크") { MockToggle(on: true) }
                        MockDivider(inset: 52)
                        MockRow(icon: "keyboard.fill", tint: Color(white: 0.45), title: "키보드", highlighted: phase == 1) {
                            Image(systemName: "chevron.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(.white.opacity(0.3))
                        }
                    }
                    .transition(.move(edge: .leading).combined(with: .opacity))
                } else {
                    MockGroup {
                        MockRow(title: "tinykey", highlighted: phase == 3) { MockToggle(on: phase >= 3) }
                        MockDivider(inset: 14)
                        MockRow(title: "전체 접근 허용", highlighted: phase == 4) { MockToggle(on: phase >= 4) }
                    }
                    .transition(.move(edge: .trailing).combined(with: .opacity))
                }
            }
            .frame(height: 97, alignment: .top)
            .clipped()
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.black))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Theme.line))
        .task {
            while !Task.isCancelled {
                for (p, wait) in [(0, 1.3), (1, 0.8), (2, 1.0), (3, 0.9), (4, 2.2)] {
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.85)) { phase = p }
                    try? await Task.sleep(for: .seconds(wait))
                    if Task.isCancelled { return }
                }
            }
        }
        .accessibilityHidden(true)
    }
}

private struct MockGroup<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(spacing: 0) { content }
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color(white: 0.11)))
    }
}

private struct MockDivider: View {
    var inset: CGFloat
    var body: some View {
        Rectangle().fill(Color.white.opacity(0.08)).frame(height: 1).padding(.leading, inset)
    }
}

private struct MockRow<Trailing: View>: View {
    var icon: String? = nil
    var tint: Color = .clear
    var title: String
    var highlighted = false
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 12) {
            if let icon {
                Image(systemName: icon)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .background(RoundedRectangle(cornerRadius: 7, style: .continuous).fill(tint))
            }
            Text(title).font(.system(size: 16)).foregroundStyle(.white)
            Spacer()
            trailing
        }
        .padding(.horizontal, 12)
        .frame(height: 48)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white.opacity(highlighted ? 0.10 : 0)))
    }
}

private struct MockToggle: View {
    var on: Bool
    var body: some View {
        Capsule()
            .fill(on ? Color.green : Color(white: 0.3))
            .frame(width: 50, height: 30)
            .overlay(alignment: on ? .trailing : .leading) {
                Circle().fill(.white).frame(width: 26, height: 26).padding(2)
                    .shadow(color: .black.opacity(0.2), radius: 2, y: 1)
            }
    }
}

// MARK: - 4 try it

/// The moment that matters: answer a message by voice, with the real keyboard.
struct TryPage: View {
    @EnvironmentObject private var model: AppModel
    var next: () -> Void
    @State private var text = ""
    @State private var bubbles = [Bubble(text: "내일 몇 시에 만날까?", mine: false)]

    struct Bubble: Identifiable, Equatable {
        var id = UUID()
        var text: String
        var mine: Bool
    }

    private var success: Bool { bubbles.contains { $0.mine } }

    var body: some View {
        PageScaffold(eyebrow: success ? "성공" : "연습", title: success ? "이게 전부예요!" : "말로 답장해 보세요", followsEnd: true) {
            VStack(alignment: .leading, spacing: 12) {
                ForEach(bubbles.suffix(4)) { b in
                    Text(b.text)
                        .font(.system(size: 17))
                        .foregroundStyle(b.mine ? Theme.ink : .white)
                        .padding(.horizontal, 15)
                        .padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .fill(b.mine ? AnyShapeStyle(Theme.signal) : AnyShapeStyle(Color(white: 0.17))))
                        .frame(maxWidth: .infinity, alignment: b.mine ? .trailing : .leading)
                        .transition(.scale(scale: 0.7, anchor: b.mine ? .bottomTrailing : .bottomLeading).combined(with: .opacity))
                }
                KeyboardField(text: $text)
                    .id(model.keyboardAdded)                  // looks for the keyboard again once it is there
                    .frame(minHeight: 48, maxHeight: 96)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Theme.ink2))
                    .overlay(alignment: .leading) {
                        if text.isEmpty {
                            Text("“세 시에 만나자”")
                                .font(.system(size: 17))
                                .foregroundStyle(.white.opacity(0.3))
                                .padding(.leading, 17)
                                .allowsHitTesting(false)
                        }
                    }
                    .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Theme.mint.opacity(0.45)))
                    .padding(.top, 4)
                status.padding(.top, 2)
            }
            .animation(.spring(response: 0.42, dampingFraction: 0.78), value: bubbles)
        } actions: {
            if success {
                Button("다음", action: next).buttonStyle(SignalButtonStyle())
            } else {
                Button("건너뛰기", action: next).buttonStyle(TextLinkStyle())
            }
        }
        .onChange(of: model.keyboardDictations) { Task { await send() } }
        #if DEBUG
        .task { if DebugLaunch.has("-demo") { text = "세 시에 만나자"; await send() } }
        #endif
    }

    /// The keyboard just typed: let the text be seen in the field, then send it off like a message.
    private func send() async {
        try? await Task.sleep(for: .seconds(0.8))
        let said = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !said.isEmpty else { return }
        let first = !success
        text = ""
        bubbles.append(Bubble(text: said, mine: true))
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        guard first else { return }
        try? await Task.sleep(for: .seconds(1))
        bubbles.append(Bubble(text: "좋아, 그때 봐!", mine: false))
    }

    @ViewBuilder private var status: some View {
        if success {
            if let r = model.lastResult {
                StatusChip(icon: "bolt.fill", text: String(format: "%.1f초 말하고, %.2f초 만에 글이 됐어요", r.seconds, Double(r.ms) / 1000),
                           tint: Theme.mint)
            }
        } else if !model.keyboardAdded {
            problem("키보드가 아직 추가되지 않았어요")
        } else if model.fullAccess == false {
            problem("거의 다 됐어요. ‘전체 접근 허용’만 켜 주세요")
        } else {
            Text("아래 버튼을 누른 채로 말하고, 다 말하면 떼세요.\n다른 키보드가 보이면 지구본 키를 길게 눌러 tinykey를 고르세요.")
                .font(.system(size: 14))
                .foregroundStyle(Theme.dim)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func problem(_ text: String) -> some View {
        HStack(spacing: 10) {
            Text(text)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(.orange)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            Button("설정 열기") { openSystemSettings() }.buttonStyle(PillButtonStyle())
        }
    }
}

/// A text field that brings up the tinykey keyboard by itself (if the user has added it).
struct KeyboardField: UIViewRepresentable {
    @Binding var text: String

    final class Field: UITextView {
        override var textInputMode: UITextInputMode? {
            UITextInputMode.activeInputModes.first { $0.primaryLanguage == TK.keyboardLanguage } ?? super.textInputMode
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return }
            // After the page's transition, or the keyboard's own animation fights with it.
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
                if self?.window != nil { self?.becomeFirstResponder() }
            }
        }
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var text: Binding<String>
        init(_ text: Binding<String>) { self.text = text }
        func textViewDidChange(_ v: UITextView) { text.wrappedValue = v.text }
    }

    func makeCoordinator() -> Coordinator { Coordinator($text) }

    func makeUIView(context: Context) -> Field {
        let v = Field()
        v.delegate = context.coordinator
        v.font = .systemFont(ofSize: 17)
        v.textColor = .white
        v.tintColor = UIColor(Theme.mint)
        v.backgroundColor = .clear
        v.isScrollEnabled = false
        v.textContainerInset = UIEdgeInsets(top: 13, left: 12, bottom: 13, right: 12)
        v.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        v.accessibilityLabel = "답장"
        return v
    }

    func updateUIView(_ v: Field, context: Context) {
        if v.text != text { v.text = text }
    }
}

// MARK: - 5 anywhere

struct EverywherePage: View {
    var finish: () -> Void

    var body: some View {
        PageScaffold(eyebrow: "준비 끝", title: "어떤 앱에서든\n똑같이 써요",
                     subtitle: "입력창을 누르고 지구본 키를 길게 눌러 tinykey를 고르세요. 한 번 고르면 다음에도 그대로 나와요.") {
            VStack(spacing: 18) {
                GlobeDemo()
                TryElsewhere()
            }
        } actions: {
            Button("시작하기", action: finish).buttonStyle(SignalButtonStyle())
        }
    }
}

/// Two places everyone has, one tap away.
struct TryElsewhere: View {
    @Environment(\.openURL) private var openURL

    var body: some View {
        HStack(spacing: 10) {
            place("메시지에서 써 보기", icon: "message.fill", url: "sms:")
            place("메일에서 써 보기", icon: "envelope.fill", url: "mailto:")
        }
    }

    private func place(_ title: String, icon: String, url: String) -> some View {
        Button { openURL(URL(string: url)!) } label: {
            VStack(alignment: .leading, spacing: 10) {
                Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundStyle(Theme.mint)
                Text(title).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(15)
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Theme.ink2))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Theme.line))
        }
        .buttonStyle(.plain)
    }
}

/// Holding the globe key and choosing tinykey, in a loop.
struct GlobeDemo: View {
    @State private var phase = 0          // 0 idle, 1 globe held, 2 menu, 3 tinykey chosen

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            HStack(spacing: 8) {
                Image(systemName: "globe")
                    .font(.system(size: 21))
                    .foregroundStyle(phase == 1 || phase == 2 ? Theme.ink : .white)
                    .frame(width: 48, height: 44)
                    .background(RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(phase == 1 || phase == 2 ? AnyShapeStyle(Theme.signal) : AnyShapeStyle(Color(white: 0.24))))
                    .scaleEffect(phase == 1 ? 0.92 : 1)
                RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color(white: 0.24)).frame(height: 44)
                    .overlay {
                        if phase == 3 {
                            RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Theme.signal)
                                .overlay(Label("누르고 말하기", systemImage: "mic.fill").font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.ink))
                                .transition(.opacity)
                        }
                    }
            }
            if phase == 2 || phase == 3 {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(["한국어", "English (US)", "tinykey"], id: \.self) { name in
                        Text(name)
                            .font(.system(size: 15, weight: name == "tinykey" ? .semibold : .regular))
                            .foregroundStyle(name == "tinykey" && phase == 3 ? Theme.ink : .white)
                            .frame(width: 158, height: 36, alignment: .leading)
                            .padding(.leading, 14)
                            .background(name == "tinykey" && phase == 3 ? AnyShapeStyle(Theme.signal) : AnyShapeStyle(Color.clear))
                    }
                }
                .background(Color(white: 0.2))
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .offset(y: -54)
                .transition(.scale(scale: 0.8, anchor: .bottomLeading).combined(with: .opacity))
            }
        }
        .frame(height: 164, alignment: .bottomLeading)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.black))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Theme.line))
        .task {
            while !Task.isCancelled {
                for (p, wait) in [(0, 0.9), (1, 0.6), (2, 1.1), (3, 1.9)] {
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { phase = p }
                    try? await Task.sleep(for: .seconds(wait))
                    if Task.isCancelled { return }
                }
            }
        }
        .accessibilityHidden(true)
    }
}
