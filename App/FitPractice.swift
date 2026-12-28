import SwiftUI
import UIKit

/// Type a few lines; the board learns where the thumbs land and reshapes its keys. The intended key is known here, so
/// a tap that lands on the neighbor still teaches the right one. Each session starts afresh, with other sentences.
struct FitPractice: View {
    var demoTaps = 0                    // screenshots: start with this many taps done
    var onboarding: (() -> Void)?       // a page of the onboarding: its own first lines, and where to go next
    @AppStorage("fitOffered") private var fitOffered = false
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var line = 0
    @State private var done = 0         // keys typed in this line
    @State private var fit = TouchFit()
    @State private var finished = false
    @State private var misses = 0

    @State private var lines: [PracticeText.Line]

    init(demoTaps: Int = 0, onboarding: (() -> Void)? = nil) {
        self.demoTaps = demoTaps
        self.onboarding = onboarding
        _lines = State(initialValue: onboarding != nil || demoTaps > 0 ? PracticeText.first : [])
    }

    private var current: PracticeText.Line { lines.isEmpty ? PracticeText.first[0] : lines[line] }
    private var target: Character? { finished || lines.isEmpty ? nil : current.keys[done].key }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                if onboarding == nil { GlowBackground(step: finished ? 6 : line + 1) }
                VStack(spacing: 0) {
                    HStack {
                        progress.opacity(onboarding == nil ? 1 : 0)      // the onboarding has its own
                        Spacer(minLength: 16)
                        if let onboarding {
                            Button("건너뛰기", action: onboarding)
                                .font(.system(size: 15, weight: .semibold)).foregroundStyle(.white.opacity(0.6)).frame(height: 36)
                                .opacity(finished ? 0 : 1)
                        } else {
                            Button { dismiss() } label: {
                                Image(systemName: "xmark").font(.system(size: 14, weight: .bold)).foregroundStyle(.white.opacity(0.8))
                                    .frame(width: 36, height: 36).background(Circle().fill(Theme.ink2))
                            }
                            .accessibilityLabel("닫기")
                        }
                    }
                    .padding(.horizontal, 20).padding(.top, 8)
                    Spacer()
                    if finished { result } else { prompt }
                    Spacer()
                    board(bottom: geo.safeAreaInsets.bottom)
                }
            }
        }
        .background { if onboarding == nil { Theme.ink.ignoresSafeArea() } }
        .preferredColorScheme(.dark)
        .sensoryFeedback(.impact(weight: .light), trigger: done)
        .sensoryFeedback(.error, trigger: misses)
        .sensoryFeedback(.success, trigger: finished) { _, now in now }
        .onAppear {
            if lines.isEmpty { lines = PracticeText.next() }
            for i in 0..<demoTaps where !finished { tapped(target!, CGPoint(x: 0.22 - 0.02 * Double(i % 18), y: 0.3 * sin(Double(i)))) }
        }
    }

    private var progress: some View {
        HStack(spacing: 6) {
            ForEach(lines.indices, id: \.self) { i in
                let part = finished || i < line ? 1 : i > line ? 0 : Double(done) / Double(current.keys.count)
                Capsule().fill(Color.white.opacity(0.12))
                    .overlay(alignment: .leading) {
                        GeometryReader { g in Capsule().fill(Theme.signal).frame(width: g.size.width * part) }
                    }
                    .frame(height: 5)
            }
        }
        .animation(.easeOut(duration: 0.2), value: done)
        .accessibilityHidden(true)
    }

    private var prompt: some View {
        let at = current.keys[done].char
        return VStack(spacing: 14) {
            if onboarding != nil && line == 0 && done == 0 {
                Text("키를 손에 맞춰 볼까요?").font(.system(size: 28, weight: .bold)).foregroundStyle(.white)
                Text("두 줄만 쳐 보세요. 엄지가 실제로 닿는 자리에 맞춰 키 모양이 바뀌어요.")
                    .font(.system(size: 15)).foregroundStyle(Theme.dim).multilineTextAlignment(.center).lineSpacing(3)
                    .padding(.bottom, 10)
            } else {
                Text("평소처럼 편하게 쳐 보세요").font(.system(size: 15, weight: .medium)).foregroundStyle(Theme.dim)
            }
            current.text.enumerated().reduce(Text("")) { all, item in
                let (i, c) = item
                return Text("\(all)\(Text(String(c)).foregroundStyle(i < at ? Theme.mint : i == at ? .white : .white.opacity(0.35)).underline(i == at, color: Theme.mint))")
            }
            .font(.system(size: onboarding != nil && line == 0 && done == 0 ? 22 : 28, weight: .bold))
            .multilineTextAlignment(.center)
            .lineSpacing(6)
            Text("정확히 맞히려고 애쓰지 않아도 돼요.\n빗나간 자리까지 배우는 연습이에요.")
                .font(.system(size: 14)).foregroundStyle(Theme.dim).multilineTextAlignment(.center).lineSpacing(3)
        }
        .padding(.horizontal, 24)
    }

    private var result: some View {
        VStack(spacing: 14) {
            Image(systemName: "checkmark.circle.fill").font(.system(size: 40)).foregroundStyle(Theme.signal)
            Text("키를 손에 맞췄어요").font(.system(size: 28, weight: .bold)).foregroundStyle(.white)
            Text(onboarding == nil ? "\(fit.taps / 2)번 누른 자리를 배웠어요. 한글과 영어에 똑같이 적용되고, 쓰면서도 조금씩 더 맞춰 가요."
                                   : "키보드 오른쪽 위의 ‘가A’를 누르면 이 자판이 나와요. 쓰면서도 조금씩 더 맞춰 가요.")
                .font(.system(size: 15)).foregroundStyle(Theme.dim).multilineTextAlignment(.center).lineSpacing(3)
            HStack(spacing: 12) {
                Button("더 맞추기") { withAnimation { lines = PracticeText.next(); line = 0; done = 0; finished = false } }
                    .buttonStyle(SignalButtonStyle(filled: false))
                Button(onboarding == nil ? "완료" : "다음") { onboarding?() ?? dismiss() }.buttonStyle(SignalButtonStyle())
            }
            .padding(.top, 10)
        }
        .padding(.horizontal, 24)
    }

    /// As wide and as high on the screen as the real keyboard, so that the thumbs reach the same way.
    private func board(bottom: CGFloat) -> some View {
        LetterBoardView(look: LetterBoard.Look(hangul: current.hangul, target: target),
                        offsets: finished ? fit.offsets() : [:],
                        onKey: { key, at in
                            guard !finished else { return }
                            if case .char(let c) = key, let at { tapped(c, at) } else { misses += 1 }
                        })
            .frame(height: 210)
            .padding(.top, 8)
            .padding(.bottom, bottom > 0 ? 75 - bottom : 4)
            .background(Color(white: 0.17).ignoresSafeArea())
    }

    private func tapped(_ key: Character, _ at: CGPoint) {
        fit.add(key, at, weight: 2)
        if done + 1 < current.keys.count { done += 1; return }
        if line + 1 < lines.count { withAnimation { line += 1; done = 0 }; return }
        withAnimation(.spring(response: 0.5, dampingFraction: 0.8)) { finished = true }
        guard demoTaps == 0 else { return }
        fitOffered = true
        model.prefs.fitKeys = true
        model.touchFit = fit
    }
}
