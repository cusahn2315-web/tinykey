#if DEBUG
import SwiftUI

/// The App Store screenshots, 1...6: a headline over the app's own views. scripts/screenshots.sh captures them.
struct StoreShot: View {
    var page: Int
    private let screen = CGSize(width: 440, height: 956)

    private var headline: (String, String) {
        switch page {
        case 1: return ("말하면,\n글이 돼요", "구독 없이, 누르고 말하면 끝")
        case 2: return ("목소리는 iPhone을\n떠나지 않아요", "녹음도 인식도 기기 안에서")
        case 3: return ("쓸수록 손에 맞는\n키보드", "엄지가 닿는 자리를 배워요")
        case 4: return ("어떤 앱에서든\n키보드만 바꾸면 끝", "메시지, 메모, 메일, 검색")
        case 5: return ("한국어도 English도\n알아서 구분해요", "바꿀 필요 없이 그대로 말하세요")
        default: return ("받아쓴 글은\n다시 꺼내 쓰세요", "기록도 이 iPhone에만 저장")
        }
    }

    var body: some View {
        ZStack(alignment: .top) {
            GlowBackground(step: page)
            VStack(spacing: 12) {
                Text(headline.0)
                    .font(.system(size: 40, weight: .bold)).tracking(-1).lineSpacing(3)
                    .multilineTextAlignment(.center).foregroundStyle(.white)
                Text(headline.1).font(.system(size: 19, weight: .medium)).foregroundStyle(Theme.mint)
            }
            .padding(.top, 50)
            VStack(spacing: 0) {
                HStack {
                    Text("9:41").font(.system(size: 17, weight: .semibold))
                    Spacer()
                    HStack(spacing: 6) { Image(systemName: "cellularbars"); Image(systemName: "wifi"); Image(systemName: "battery.100percent") }
                        .font(.system(size: 16))
                }
                .foregroundStyle(.white).padding(.horizontal, 44).padding(.top, 20).frame(height: 58)
                scene.frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .frame(width: screen.width, height: screen.height)
            .background(Theme.ink)
            .clipShape(RoundedRectangle(cornerRadius: 58, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 58, style: .continuous).strokeBorder(Color(white: 0.30), lineWidth: 5))
            .scaleEffect(0.77, anchor: .top)
            .frame(width: screen.width * 0.77, height: screen.height * 0.77, alignment: .top)
            .padding(.top, 206)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .ignoresSafeArea()
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
        .environment(\.colorScheme, .dark)
    }

    @ViewBuilder private var scene: some View {
        switch page {
        case 1:
            typing(KeyboardUIState(phase: .listening, level: 0.75, elapsed: 2.3, needsGlobe: false, returnLabel: "보내기")) {
                Spacer()
                bubble("내일 몇 시에 만날까?", mine: false)
                bubble("세 시에 만나자", mine: true)
                bubble("좋아, 장소는?", mine: false)
                field("")
            }
        case 2: PrivacyPage {}
        case 3:
            typing(KeyboardUIState(needsGlobe: false, returnLabel: "보내기", letters: true, offsets: LettersGallery.fitted.offsets())) {
                Spacer()
                bubble("주말에 뭐 해?", mine: false)
                bubble("토요일에 한강 갈래?", mine: true)
                bubble("좋아! 몇 시에?", mine: false)
                field("두 시쯤 어때")
            }
        case 4:
            typing(KeyboardUIState(phase: .done, needsGlobe: false)) {
                Text("장 볼 것").font(.system(size: 30, weight: .bold)).foregroundStyle(.white)
                Text("우유, 계란, 사과, 그리고 커피 원두").font(.system(size: 20)).foregroundStyle(.white)
                Text("토요일 오전에 다녀오기").font(.system(size: 20)).foregroundStyle(.white)
                Spacer()
            }
        case 5:
            typing(KeyboardUIState(needsGlobe: false, returnLabel: "보내기")) {
                Spacer()
                bubble("Lunch tomorrow?", mine: false)
                bubble("Let's grab lunch at noon.", mine: true)
                bubble("회의는 언제로 할까요?", mine: false)
                bubble("내일 오후 세 시에 회의 잡아 줘", mine: true)
                field("")
            }
        default: HomeView()
        }
    }

    /// Any app's screen above the real keyboard view.
    private func typing(_ state: KeyboardUIState, @ViewBuilder content: () -> some View) -> some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 14) { content() }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(.horizontal, 20).padding(.top, 24).padding(.bottom, 14)
            VStack(spacing: 0) {
                KeyboardUI(state: state, actions: KeyboardActions()).frame(height: KeyboardUI.height(letters: state.letters))
                HStack {                              // what iOS itself shows below a keyboard
                    Image(systemName: "globe"); Spacer(); Image(systemName: "mic")
                }
                .font(.system(size: 25)).foregroundStyle(.white.opacity(0.85))
                .padding(.horizontal, 34).frame(height: 70, alignment: .top).padding(.top, 10)
            }
            .background(Color(white: 0.17))
        }
    }

    private func bubble(_ text: String, mine: Bool) -> some View {
        Text(text).font(.system(size: 20))
            .foregroundStyle(mine ? Theme.ink : .white)
            .padding(.horizontal, 17).padding(.vertical, 11)
            .background(RoundedRectangle(cornerRadius: 22, style: .continuous)
                .fill(mine ? AnyShapeStyle(Theme.signal) : AnyShapeStyle(Color(white: 0.17))))
            .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
    }

    private func field(_ text: String) -> some View {
        HStack(spacing: 2) { Text(text).font(.system(size: 20)).foregroundStyle(.white); Rectangle().fill(Theme.mint).frame(width: 2, height: 24); Spacer() }
            .padding(.horizontal, 18).frame(height: 50)
            .background(Capsule().fill(Theme.ink2)).overlay(Capsule().stroke(Theme.line))
    }
}
#endif
