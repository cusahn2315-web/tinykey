import SwiftUI

/// tinykey's look: near-black ink, a mint-to-cyan "signal" gradient, and a warm red while listening.
enum Theme {
    static let mint = Color(red: 0.24, green: 0.86, blue: 0.62)
    static let cyan = Color(red: 0.20, green: 0.78, blue: 0.95)
    static let listen = Color(red: 1.00, green: 0.33, blue: 0.38)
    static let ink = Color(red: 0.035, green: 0.04, blue: 0.055)
    static let ink2 = Color(red: 0.075, green: 0.085, blue: 0.11)
    static let line = Color.white.opacity(0.08)
    static let dim = Color.white.opacity(0.55)

    static let signal = LinearGradient(colors: [mint, cyan], startPoint: .topLeading, endPoint: .bottomTrailing)
    static let listenGradient = LinearGradient(colors: [listen, Color(red: 1.0, green: 0.52, blue: 0.36)],
                                               startPoint: .leading, endPoint: .trailing)
}

/// Bars that breathe on their own, or follow a live level (0...1).
struct Waveform: View {
    var level: Double? = nil
    var bars = 28
    var height: CGFloat = 44
    var barWidth: CGFloat = 3
    var color: Color = .white

    var body: some View {
        TimelineView(.animation) { ctx in
            let t = ctx.date.timeIntervalSinceReferenceDate
            HStack(alignment: .center, spacing: barWidth) {
                ForEach(0..<bars, id: \.self) { i in
                    let x = Double(i) / Double(max(1, bars - 1))
                    // A live level reaches out to the last bars and moves faster than the idle breathing.
                    let envelope = level == nil ? 0.25 + 0.75 * sin(x * .pi) : 0.5 + 0.5 * sin(x * .pi)
                    let wobble = level == nil
                        ? 0.55 + 0.45 * sin(t * 5.2 + Double(i) * 0.7) * sin(t * 2.3 + Double(i) * 0.31)
                        : 0.68 + 0.32 * sin(t * 11 + Double(i) * 1.9) * sin(t * 4.7 + Double(i) * 0.83)
                    let amp = level.map { 0.08 + 0.92 * $0 } ?? 0.42
                    Capsule()
                        .fill(color)
                        .frame(width: barWidth, height: max(barWidth, height * amp * envelope * wobble))
                }
            }
            .frame(height: height)
            .animation(.easeOut(duration: 0.08), value: level ?? -1)
        }
    }
}

/// Full-width capsule call to action.
struct SignalButtonStyle: ButtonStyle {
    var filled = true
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 17, weight: .semibold))
            .frame(maxWidth: .infinity, minHeight: 56)
            .foregroundStyle(filled ? Theme.ink : .white)
            .background {
                if filled { Capsule().fill(Theme.signal) } else { Capsule().stroke(Theme.line, lineWidth: 1) }
            }
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .opacity(configuration.isPressed ? 0.9 : 1)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

struct Card<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 14) { content }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Theme.ink2))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(Theme.line, lineWidth: 1))
    }
}
