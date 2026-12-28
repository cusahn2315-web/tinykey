import SwiftUI
import UIKit

@MainActor func openSystemSettings() {
    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
}

/// Two slow, blurred lights behind everything; they drift to a new spot on every page.
struct GlowBackground: View {
    var step: Int

    private static let spots: [(CGFloat, CGFloat)] = [
        (-0.28, -0.30), (0.32, -0.26), (-0.22, -0.18), (0.30, -0.32), (-0.30, -0.24), (0.24, -0.20), (0.0, -0.42),
    ]

    var body: some View {
        let p = Self.spots[step % Self.spots.count]
        GeometryReader { geo in
            let w = geo.size.width, h = geo.size.height
            ZStack {
                Theme.ink
                Circle()
                    .fill(Theme.mint.opacity(0.20))
                    .frame(width: w * 1.1, height: w * 1.1)
                    .blur(radius: 90)
                    .offset(x: p.0 * w, y: p.1 * h)
                Circle()
                    .fill(Theme.cyan.opacity(0.13))
                    .frame(width: w * 0.9, height: w * 0.9)
                    .blur(radius: 100)
                    .offset(x: -p.0 * w * 0.8, y: h * 0.38)
            }
            .frame(width: w, height: h)
        }
        .ignoresSafeArea()
        .animation(.easeInOut(duration: 1.2), value: step)
        .allowsHitTesting(false)
    }
}

/// The app icon's five bars, drawn in SwiftUI.
struct LogoMark: View {
    var size: CGFloat = 32
    private let heights: [CGFloat] = [0.26, 0.46, 0.64, 0.40, 0.22]

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.27, style: .continuous)
                .fill(LinearGradient(colors: [Color(red: 0.09, green: 0.11, blue: 0.15), Theme.ink],
                                     startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(RoundedRectangle(cornerRadius: size * 0.27, style: .continuous).stroke(Theme.line))
            Theme.signal.mask {
                HStack(spacing: size * 0.058) {
                    ForEach(heights.indices, id: \.self) { i in
                        Capsule().frame(width: size * 0.088, height: size * heights[i])
                    }
                }
            }
            .frame(width: size * 0.7, height: size * 0.7)
        }
        .frame(width: size, height: size)
    }
}

struct Badge: View {
    var icon: String
    var text: String

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.system(size: 11, weight: .bold))
            Text(text).font(.system(size: 13, weight: .semibold))
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(Capsule().fill(Color.white.opacity(0.07)))
        .overlay(Capsule().stroke(Theme.line))
        .foregroundStyle(.white.opacity(0.85))
    }
}

struct FeatureRow: View {
    var icon: String
    var title: String
    var detail: String

    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(Theme.mint)
                .frame(width: 40, height: 40)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Theme.mint.opacity(0.12)))
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.system(size: 16, weight: .semibold)).foregroundStyle(.white)
                Text(detail)
                    .font(.system(size: 14))
                    .foregroundStyle(Theme.dim)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Theme.ink2.opacity(0.85)))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Theme.line))
    }
}

struct NumberedRow: View {
    var n: Int
    var text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text("\(n)")
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(Theme.ink)
                .frame(width: 24, height: 24)
                .background(Circle().fill(Theme.signal))
                .alignmentGuide(.firstTextBaseline) { $0[VerticalAlignment.center] + 5 }
            Text(text)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(.white)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

struct NoteCard: View {
    var icon: String
    var text: String

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: icon).font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.mint)
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(.white.opacity(0.7))
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Theme.mint.opacity(0.07)))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Theme.mint.opacity(0.18)))
    }
}

struct StatusChip: View {
    var icon: String
    var text: String
    var tint: Color

    var body: some View {
        HStack(spacing: 7) {
            Image(systemName: icon).font(.system(size: 14, weight: .semibold))
            Text(text).font(.system(size: 14, weight: .semibold))
        }
        .foregroundStyle(tint)
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(Capsule().fill(tint.opacity(0.12)))
    }
}

struct PillButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 14, weight: .semibold))
            .padding(.horizontal, 16)
            .padding(.vertical, 9)
            .background(Capsule().fill(Color.white.opacity(configuration.isPressed ? 0.16 : 0.10)))
            .foregroundStyle(.white)
    }
}

struct TextLinkStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(.white.opacity(configuration.isPressed ? 0.4 : 0.6))
            .frame(maxWidth: .infinity, minHeight: 40)
            .contentShape(Rectangle())
    }
}

/// Fades and lifts content in, one after another.
private struct StaggerIn: ViewModifier {
    var index: Int
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 14)
            .onAppear {
                withAnimation(.spring(response: 0.55, dampingFraction: 0.85).delay(0.1 + Double(index) * 0.07)) { shown = true }
            }
    }
}

extension View {
    func staggerIn(_ index: Int) -> some View { modifier(StaggerIn(index: index)) }
}
