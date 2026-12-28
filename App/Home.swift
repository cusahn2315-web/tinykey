import SwiftUI
import UIKit

struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage("fitOffered") private var fitOffered = false
    @State private var showSettings = false
    @State private var showPractice = false
    @State private var toast: String?
    @State private var toastTask: Task<Void, Never>?

    var body: some View {
        ZStack(alignment: .bottom) {
            GlowBackground(step: 6).opacity(0.8)
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    header.padding(.bottom, 4)
                    if !model.loadError.isEmpty {
                        NoteCard(icon: "exclamationmark.triangle.fill", text: "음성 인식 모델을 불러오지 못했어요: \(model.loadError)")
                    }
                    setupCard
                    testCard
                    if !fitOffered { fitCard }
                    historySection.padding(.top, 12)
                    footer.padding(.top, 20)
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 48)
            }
            if let toast {
                Text(toast)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Theme.ink)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                    .background(Capsule().fill(Theme.signal))
                    .shadow(color: .black.opacity(0.3), radius: 12, y: 4)
                    .padding(.bottom, 18)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(isPresented: $showSettings) { SettingsView().environmentObject(model) }
        .fullScreenCover(isPresented: $showPractice) { FitPractice().environmentObject(model) }
        .animation(.spring(response: 0.4, dampingFraction: 0.85), value: model.history)
        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: toast)
        #if DEBUG
        .onAppear { if ProcessInfo.processInfo.arguments.contains("-settings") { showSettings = true } }
        #endif
    }

    private var header: some View {
        HStack(spacing: 10) {
            LogoMark(size: 32)
            Text("tinykey")
                .font(.system(size: 26, weight: .bold))
                .tracking(-0.5)
                .foregroundStyle(.white)
            Spacer()
            Button { showSettings = true } label: {
                Image(systemName: "gearshape.fill")
                    .font(.system(size: 17))
                    .foregroundStyle(.white.opacity(0.85))
                    .frame(width: 40, height: 40)
                    .background(Circle().fill(Theme.ink2))
                    .overlay(Circle().stroke(Theme.line))
            }
            .accessibilityLabel("설정")
        }
    }

    /// One card at a time: what is missing, or, when all is set, where to use it first.
    @ViewBuilder private var setupCard: some View {
        switch model.setup {
        case .microphone:
            callout(icon: "mic.slash.fill", title: "마이크 권한이 꺼져 있어요",
                    detail: "받아쓰려면 마이크가 필요해요. 소리는 이 iPhone 밖으로 나가지 않아요.",
                    button: model.micPermission == .denied ? "설정 열기" : "허용") {
                if model.micPermission == .denied { openSystemSettings() } else { Task { await model.requestMic() } }
            }
        case .keyboard:
            callout(icon: "keyboard", title: "키보드를 추가해 주세요",
                    detail: "설정 → 키보드에서 ‘tinykey’와 ‘전체 접근 허용’을 켜면 어떤 앱에서든 말로 쓸 수 있어요.",
                    button: "설정 열기") { openSystemSettings() }
        case .fullAccess:
            callout(icon: "checklist", title: "거의 다 됐어요",
                    detail: "설정 → 키보드에서 ‘전체 접근 허용’을 켜 주세요. iOS는 이 설정이 있어야 키보드에 마이크를 허락해요.",
                    button: "설정 열기") { openSystemSettings() }
        case .done:
            if !model.usedElsewhere {
                Card {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("이제 다른 앱에서 써 보세요")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.white)
                            Text("입력창에서 지구본 키를 길게 눌러 tinykey를 고르면 돼요.")
                                .font(.system(size: 13))
                                .foregroundStyle(Theme.dim)
                        }
                        Spacer(minLength: 0)
                        Button { withAnimation { model.usedElsewhere = true } } label: {
                            Image(systemName: "xmark").font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.dim)
                                .frame(width: 32, height: 32)
                        }
                        .accessibilityLabel("닫기")
                    }
                    TryElsewhere()
                }
            }
        }
    }

    private func callout(icon: String, title: String, detail: String, button: String, action: @escaping () -> Void) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(.orange)
                .frame(width: 34, height: 34)
                .background(Circle().fill(Color.orange.opacity(0.14)))
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white)
                Text(detail).font(.system(size: 13)).foregroundStyle(Theme.dim).fixedSize(horizontal: false, vertical: true)
                Button(button, action: action).buttonStyle(PillButtonStyle()).padding(.top, 6)
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Color.orange.opacity(0.06)))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(Color.orange.opacity(0.2)))
    }

    private var testCard: some View {
        Card {
            HStack {
                Text("여기서 바로 말해 보기")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                Spacer()
                Menu {
                    Picker("언어", selection: $model.prefs.lang) {
                        ForEach(TK.Lang.allCases, id: \.self) { Text($0 == .auto ? "자동 (한국어·English)" : $0.label).tag($0) }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(model.prefs.lang.label)
                        Image(systemName: "chevron.up.chevron.down").font(.system(size: 10, weight: .bold))
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.white.opacity(0.85))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(Color.white.opacity(0.08)))
                }
            }
            TalkButton(phase: model.talkPhase, cancelArmed: model.cancelArmed, level: model.level,
                       elapsed: model.elapsed, idleTitle: "길게 눌러 말하기")
                .frame(height: 74)
                .talkGesture(began: { model.startRecording() },
                             armed: { model.cancelArmed = $0 },
                             ended: { cancelled in cancelled ? model.cancelRecording() : model.stopRecording() })
                .opacity(model.modelsReady && model.micGranted ? 1 : 0.45)
                .allowsHitTesting(model.modelsReady && model.micGranted)
            if let r = model.lastResult, !model.recording {
                VStack(alignment: .leading, spacing: 6) {
                    Text(r.text)
                        .font(.system(size: 16))
                        .foregroundStyle(.white)
                        .textSelection(.enabled)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("\(String(format: "%.1f", r.seconds))초 음성 → \(r.ms) ms · 이 iPhone에서 처리")
                        .font(.system(size: 12).monospacedDigit())
                        .foregroundStyle(Theme.mint.opacity(0.9))
                }
                .transition(.opacity)
            } else {
                Text(model.notice.isEmpty ? "누른 채로 말하고, 위로 밀면 취소돼요" : model.notice)
                    .font(.system(size: 13))
                    .foregroundStyle(Theme.dim)
            }
        }
    }

    private var fitCard: some View {
        Card {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "hand.tap.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(Theme.mint)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(Theme.mint.opacity(0.14)))
                VStack(alignment: .leading, spacing: 4) {
                    Text("글자 키를 내 손에 맞추기").font(.system(size: 16, weight: .semibold)).foregroundStyle(.white)
                    Text("세 줄만 쳐 보세요. 엄지가 실제로 닿는 자리에 맞춰 키 모양이 바뀌어요.")
                        .font(.system(size: 13)).foregroundStyle(Theme.dim).fixedSize(horizontal: false, vertical: true)
                    Button("맞춰 보기") { fitOffered = true; showPractice = true }.buttonStyle(PillButtonStyle()).padding(.top, 6)
                }
                Spacer(minLength: 0)
                Button { withAnimation { fitOffered = true } } label: {
                    Image(systemName: "xmark").font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.dim).frame(width: 32, height: 32)
                }
                .accessibilityLabel("닫기")
            }
        }
    }

    private var historySection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("최근 받아쓰기").font(.system(size: 20, weight: .bold)).foregroundStyle(.white)
                Spacer()
                if !model.history.isEmpty {
                    Text("\(model.history.count)개").font(.system(size: 13, weight: .medium)).foregroundStyle(Theme.dim)
                }
            }
            if model.history.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: model.prefs.saveHistory ? "text.bubble" : "clock.badge.xmark")
                        .font(.system(size: 26))
                        .foregroundStyle(Theme.mint.opacity(0.8))
                    Text(model.prefs.saveHistory ? "아직 받아쓴 글이 없어요" : "기록 저장이 꺼져 있어요")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(.white)
                    Text(model.prefs.saveHistory ? "키보드나 위의 버튼으로 말해 보세요.\n기록은 이 iPhone에만 남아요." : "설정에서 다시 켤 수 있어요.")
                        .font(.system(size: 13))
                        .foregroundStyle(Theme.dim)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .background(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(Theme.line, style: StrokeStyle(lineWidth: 1, dash: [5, 4])))
            } else {
                ForEach(model.history) { item in
                    HistoryRow(item: item)
                        .onTapGesture { copy(item.text) }
                        .contextMenu {
                            Button { copy(item.text) } label: { Label("복사", systemImage: "doc.on.doc") }
                            ShareLink(item: item.text) { Label("공유", systemImage: "square.and.arrow.up") }
                            Button(role: .destructive) { model.delete(item) } label: { Label("삭제", systemImage: "trash") }
                        }
                        .transition(.move(edge: .top).combined(with: .opacity))
                }
            }
        }
    }

    private var footer: some View {
        HStack(spacing: 6) {
            Image(systemName: "lock.fill").font(.system(size: 11))
            Text("모든 처리는 이 iPhone 안에서 이뤄져요")
        }
        .font(.system(size: 12, weight: .medium))
        .foregroundStyle(.white.opacity(0.35))
        .frame(maxWidth: .infinity)
    }

    private func copy(_ text: String) {
        UIPasteboard.general.string = text
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        toastTask?.cancel()
        toast = "복사했어요"
        toastTask = Task {
            try? await Task.sleep(for: .seconds(1.4))
            if !Task.isCancelled { toast = nil }
        }
    }
}

struct HistoryRow: View {
    var item: Dictation

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(item.text)
                .font(.system(size: 16))
                .foregroundStyle(.white)
                .lineLimit(5)
                .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 5) {
                Text(item.date, format: .relative(presentation: .named))
                Text("·")
                Text("\(String(format: "%.1f", item.seconds))초")
                Spacer()
                Image(systemName: "doc.on.doc").font(.system(size: 11))
            }
            .font(.system(size: 12))
            .foregroundStyle(Theme.dim)
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Theme.ink2.opacity(0.9)))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Theme.line))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .accessibilityHint("눌러서 복사")
    }
}

// MARK: - settings

struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @AppStorage("onboarded") private var onboarded = true
    @State private var confirmClear = false
    @State private var showPractice = false

    private var version: String {
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "?"
        let b = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "?"
        return "\(v) (\(b))"
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("언어", selection: $model.prefs.lang) {
                        ForEach(TK.Lang.allCases, id: \.self) { Text($0 == .auto ? "자동 (한국어·English)" : $0.label).tag($0) }
                    }
                    Toggle("마이크 켜 두기", isOn: $model.prefs.keepMic).tint(Theme.mint)
                } header: {
                    Text("받아쓰기")
                } footer: {
                    Text("키보드가 열려 있는 동안 마이크를 미리 열어 둬서, 누르자마자 받아써요. 키보드가 열릴 때 마이크 표시가 잠깐 켜졌다가, 버튼을 누르기 전까지는 음소거돼요. 키보드가 열려 있는 동안 음악은 멈춰요.")
                }
                .listRowBackground(Theme.ink2)

                Section {
                    Toggle("받아쓰기 기록 저장", isOn: $model.prefs.saveHistory).tint(Theme.mint)
                    Button("기록 모두 지우기", role: .destructive) { confirmClear = true }
                        .disabled(model.history.isEmpty)
                } header: {
                    Text("기록")
                } footer: {
                    Text("기록은 이 iPhone의 tinykey 앱 안에만 저장돼요. 녹음 파일은 저장하지 않아요.")
                }
                .listRowBackground(Theme.ink2)

                Section {
                    Toggle("키를 내 손에 맞추기", isOn: $model.prefs.fitKeys).tint(Theme.mint)
                    Button("손에 다시 맞추기") { showPractice = true }
                    Button("원래 모양으로 되돌리기", role: .destructive) { model.touchFit = TouchFit() }
                        .disabled(model.touchFit.taps == 0)
                } header: {
                    Text("글자 자판")
                } footer: {
                    Text("다시 맞출 때마다 다른 문장이 나와요. 평소에 칠 때도 조금씩 배워요. 키마다 누른 자리의 평균만 이 iPhone에 저장하고, 무엇을 썼는지는 저장하지 않아요.")
                }
                .listRowBackground(Theme.ink2)

                Section("키보드") {
                    Button("키보드 설정 열기") { openSystemSettings() }
                    Button("처음 안내 다시 보기") {
                        dismiss()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { withAnimation { onboarded = false } }
                    }
                }
                .listRowBackground(Theme.ink2)

                Section {
                    LabeledContent("음성 인식", value: "tinyasr · 기기 안에서")
                    LabeledContent("인터넷 연결", value: "사용하지 않음")
                    LabeledContent("수집하는 정보", value: "없음")
                    Link("개인정보 처리방침", destination: TK.privacyURL)
                } header: {
                    Text("개인정보")
                } footer: {
                    Text("tinykey에는 서버도, 계정도, 분석 도구도 없어요. \(model.prefs.keepMic ? "마이크는 버튼을 누르는 동안에만 소리를 듣고" : "마이크는 버튼을 누르는 동안에만 켜지고"), 소리는 받아쓴 직후 메모리에서 지워져요.")
                }
                .listRowBackground(Theme.ink2)

                Section {
                    Link(destination: TK.sourceURL) {
                        HStack {
                            Text("소스 코드")
                            Spacer()
                            Image(systemName: "arrow.up.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.dim)
                        }
                    }
                    NavigationLink("오픈소스 라이선스") { LicensesView() }
                } header: {
                    Text("정보")
                } footer: {
                    Text("tinykey \(version)")
                }
                .listRowBackground(Theme.ink2)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.ink)
            .tint(Theme.mint)
            .navigationTitle("설정")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("완료") { dismiss() } }
            }
            .fullScreenCover(isPresented: $showPractice) { FitPractice().environmentObject(model) }
            .confirmationDialog("기록을 모두 지울까요?", isPresented: $confirmClear, titleVisibility: .visible) {
                Button("모두 지우기", role: .destructive) { model.clearHistory() }
            }
        }
        .preferredColorScheme(.dark)
    }
}

struct LicensesView: View {
    private let files = [("tinykey · tinyasr", "GNU GPL v3.0 이상", "LICENSE"),
                         ("함께 쓴 오픈소스", "MIT, CC BY", "NOTICES.txt")]

    var body: some View {
        List(files, id: \.2) { title, license, file in
            NavigationLink {
                ScrollView {
                    Text((try? String(contentsOf: Bundle.main.bundleURL.appendingPathComponent(file), encoding: .utf8)) ?? "")
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundStyle(.white.opacity(0.75))
                        .textSelection(.enabled)
                        .padding(18)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .background(Theme.ink)
                .navigationTitle(title)
            } label: {
                LabeledContent(title, value: license)
            }
            .listRowBackground(Theme.ink2)
        }
        .scrollContentBackground(.hidden)
        .background(Theme.ink)
        .navigationTitle("오픈소스 라이선스")
        .navigationBarTitleDisplayMode(.inline)
    }
}
