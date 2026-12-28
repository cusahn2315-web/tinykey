import SwiftUI
import UIKit

/// The keyboard with letter keys: a slim hold-to-talk button above QWERTY (두벌식 in Korean).
struct LettersFace: View {
    var state: KeyboardUIState
    var actions: KeyboardActions
    var page = KeyLayout.Page.letters        // the page to start on
    @State private var turned: KeyLayout.Page?
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let p = KeyPalette.of(scheme)
        VStack(spacing: 4) {
            HStack(spacing: 8) {
                TalkButton(phase: state.phase, cancelArmed: state.cancelArmed, level: state.level, elapsed: state.elapsed,
                           idleTitle: state.message.isEmpty ? "누르고 말하기" : state.message, cornerRadius: 14, compact: true)
                    .talkGesture(began: actions.pressBegan, armed: actions.cancelArmed, ended: actions.pressEnded)
                Button { actions.showLetters(false) } label: {
                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                        .font(.system(size: 15, weight: .semibold))
                        .frame(width: 46).frame(maxHeight: .infinity)
                        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(p.special))
                        .foregroundStyle(p.label)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("큰 말하기 버튼")
            }
            .frame(height: 40)
            .padding(.horizontal, 6)
            LetterBoardView(look: LetterBoard.Look(page: turned ?? page, hangul: state.hangul, shift: state.shift,
                                                   returnLabel: state.returnLabel, globe: state.needsGlobe,
                                                   dark: scheme == .dark),
                            offsets: state.offsets,
                            onKey: { key, at in
                                if case .page(let next) = key { turned = next; return }
                                if key == .space || key == .hangul { turned = .letters }
                                actions.key(key, at)
                            },
                            onCursor: actions.moveCursor)
                .zIndex(1)                   // the enlarged letter reaches over the talk button
        }
        .padding(.top, 6)
        .padding(.bottom, 2)
    }
}

struct LetterBoardView: UIViewRepresentable {
    var look: LetterBoard.Look
    var offsets: [Character: CGPoint] = [:]
    var onKey: (KeyLayout.Key, CGPoint?) -> Void
    var onCursor: (Int) -> Void = { _ in }

    func makeUIView(context: Context) -> LetterBoard { LetterBoard() }

    func updateUIView(_ v: LetterBoard, context: Context) {
        v.onKey = onKey
        v.onCursor = onCursor
        v.look = look
        v.fit(to: offsets)
    }
}

/// Draws all keys and follows every finger, so that two thumbs can overlap. A letter counts when the finger lifts or
/// the next one lands; until then it can slide to another key.
final class LetterBoard: UIView {
    struct Look: Equatable {
        var page = KeyLayout.Page.letters
        var hangul = true
        var shift = Typer.Shift.off
        var returnLabel: String?
        var globe = false
        var dark = true
        var target: Character?               // practice: the key to hit
    }

    /// The key, and for a letter where in it the finger landed (key sizes from its middle; nil after sliding).
    var onKey: (KeyLayout.Key, CGPoint?) -> Void = { _, _ in }
    var onCursor: (Int) -> Void = { _ in }
    var look = Look() { didSet { if look != oldValue { relayout() } } }

    private struct Press { var key: KeyLayout.Key; var start: CGPoint; var slid = false }
    private var presses: [(touch: UITouch, press: Press)] = []
    private var layout = KeyLayout(page: .letters, size: CGSize(width: 390, height: 208), globe: false)
    private var offsets: [Character: CGPoint] = [:]
    private var animation: (from: [Character: CGPoint], to: [Character: CGPoint], start: CFTimeInterval, link: CADisplayLink)?
    private var timer: Timer?
    private var cursorX: CGFloat?            // the space bar moves the cursor
    private let bubble = UILabel()

    override init(frame: CGRect) {
        super.init(frame: frame)
        isOpaque = false
        isMultipleTouchEnabled = true
        contentMode = .redraw
        clipsToBounds = false
        bubble.textAlignment = .center
        bubble.font = .systemFont(ofSize: 32)
        bubble.layer.cornerRadius = 12
        bubble.layer.cornerCurve = .continuous
        bubble.layer.masksToBounds = true
        bubble.isHidden = true
        addSubview(bubble)
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        relayout()
    }

    override func willMove(toWindow window: UIWindow?) {
        super.willMove(toWindow: window)
        if window == nil { forget(); animation?.link.invalidate(); animation = nil }
    }

    /// Moves the keys to where the hand expects them, visibly when they are already on screen.
    func fit(to new: [Character: CGPoint]) {
        guard new != (animation?.to ?? offsets) else { return }
        animation?.link.invalidate()
        animation = nil
        guard window != nil else { offsets = new; relayout(); return }
        let link = CADisplayLink(target: self, selector: #selector(step))
        animation = (offsets, new, CACurrentMediaTime(), link)
        link.add(to: .main, forMode: .common)
    }

    @objc private func step() {
        guard let a = animation else { return }
        let t = min(1, (CACurrentMediaTime() - a.start) / 0.6), e = 1 - pow(1 - t, 3)
        offsets = [:]
        for key in Set(a.from.keys).union(a.to.keys) {
            let p = a.from[key] ?? .zero, q = a.to[key] ?? .zero
            offsets[key] = CGPoint(x: p.x + (q.x - p.x) * e, y: p.y + (q.y - p.y) * e)
        }
        if t == 1 { a.link.invalidate(); animation = nil; offsets = a.to }
        relayout()
    }

    private func relayout() {
        guard bounds.width > 0 else { return }
        layout = KeyLayout(page: look.page, size: bounds.size, globe: look.globe, offsets: fitting ? offsets : [:])
        accessibilityElements = nil
        setNeedsDisplay()
    }

    /// Sideways the hands hold the phone differently: plain keys, and nothing to learn.
    private var fitting: Bool { bounds.width < 500 }

    // MARK: touches

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches.sorted(by: { $0.timestamp < $1.timestamp }) {
            let p = touch.location(in: self), cell = layout.cell(at: p)
            if let target = look.target, let goal = layout.cell(.char(target)) {
                let d = layout.distance(p, from: goal)
                if abs(d.x) < 1.2, abs(d.y) < 0.9 { onKey(.char(target), d) } else { onKey(cell.key, nil) }
                continue
            }
            settle()                                      // the next finger is down: earlier letters are final
            presses.append((touch, Press(key: cell.key, start: p)))
            switch cell.key {
            case .char: showBubble(cell)
            case .delete:
                onKey(.delete, nil)
                repeatDelete(after: 0.4)
            case .space:
                timer?.invalidate()
                timer = .scheduledTimer(withTimeInterval: 0.35, repeats: false) { [weak self] _ in
                    guard let self, let s = self.presses.last, s.press.key == .space else { return }
                    self.cursorX = s.touch.location(in: self).x
                    self.setNeedsDisplay()
                }
            case .shift, .page, .hangul: onKey(cell.key, nil)
            case .globe, .enter: break                    // when the finger lifts
            }
        }
        setNeedsDisplay()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches {
            guard let i = presses.firstIndex(where: { $0.touch === touch }) else { continue }
            let p = touch.location(in: self)
            if let x = cursorX, presses[i].press.key == .space {
                let steps = Int((p.x - x) / 9)
                if steps != 0 { cursorX = x + CGFloat(steps) * 9; onCursor(steps) }
            } else if case .char = presses[i].press.key {
                let s = presses[i].press.start, cell = layout.cell(at: p)
                guard hypot(p.x - s.x, p.y - s.y) > layout.unit.width * 0.45, case .char = cell.key, cell.key != presses[i].press.key else { continue }
                presses[i].press.key = cell.key
                presses[i].press.slid = true
                showBubble(cell)
                setNeedsDisplay()
            }
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches {
            guard let i = presses.firstIndex(where: { $0.touch === touch }) else { continue }
            let press = presses.remove(at: i).press
            switch press.key {
            case .char: send(press)
            case .space:
                if cursorX == nil { onKey(.space, nil) }
                cursorX = nil
                timer?.invalidate()
            case .delete: timer?.invalidate()
            case .globe, .enter: if layout.cell(at: touch.location(in: self)).key == press.key { onKey(press.key, nil) }
            default: break
            }
        }
        refreshBubble()
        setNeedsDisplay()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        presses.removeAll { touches.contains($0.touch) }
        if presses.isEmpty { forget() }
        setNeedsDisplay()
    }

    private func settle() {
        for (_, press) in presses { if case .char = press.key { send(press) } }
        presses.removeAll { if case .char = $0.press.key { return true } else { return false } }
    }

    private func send(_ press: Press) {
        guard let cell = layout.cell(press.key) else { return }
        onKey(press.key, press.slid || !fitting ? nil : layout.distance(press.start, from: cell))
    }

    private func repeatDelete(after delay: TimeInterval) {
        timer?.invalidate()
        timer = .scheduledTimer(withTimeInterval: delay, repeats: false) { [weak self] _ in
            guard let self, self.presses.contains(where: { $0.press.key == .delete }) else { return }
            self.onKey(.delete, nil)
            self.repeatDelete(after: 0.08)
        }
    }

    private func forget() {
        presses = []
        timer?.invalidate()
        cursorX = nil
        bubble.isHidden = true
    }

    // MARK: drawing

    private func label(_ key: KeyLayout.Key) -> (text: String?, symbol: String?) {
        switch key {
        case .char(let c):
            guard look.page == .letters else { return (String(c), nil) }
            return (look.hangul ? String(Hangul.jamo(c, shift: look.shift != .off)) : look.shift == .off ? String(c) : c.uppercased(), nil)
        case .shift: return (nil, look.shift == .off ? "shift" : look.shift == .on ? "shift.fill" : "capslock.fill")
        case .delete: return (nil, "delete.left")
        case .page(let p): return (p == .letters ? (look.hangul ? "가나다" : "ABC") : p == .numbers ? "123" : "#+=", nil)
        case .globe: return (nil, "globe")
        case .hangul: return ("한/영", nil)
        case .space: return (look.hangul ? "스페이스" : "space", nil)
        case .enter: return look.returnLabel.map { ($0, nil) } ?? (nil, "return")
        }
    }

    override func draw(_ rect: CGRect) {
        guard let g = UIGraphicsGetCurrentContext() else { return }
        let palette = KeyPalette.of(look.dark ? .dark : .light)
        let key = UIColor(palette.key), special = UIColor(palette.special), ink = UIColor(palette.label)
        let down = Set(presses.map(\.press.key))
        for cell in layout.rows.joined() {
            let face = Self.rounded(cell.corners, radius: 8)
            var fill = special, text = ink
            switch cell.key {
            case .char(let c):
                fill = key
                if c == look.target { fill = UIColor(Theme.mint); text = UIColor(Theme.ink) }
            case .space: fill = down.contains(.space) ? special : key
            case .shift: if look.shift != .off { fill = look.dark ? .white : key; text = .black }
            case .enter: if look.returnLabel != nil { fill = .systemBlue; text = .white }
            default: if down.contains(cell.key) { fill = key }
            }
            g.saveGState()
            g.translateBy(x: 0, y: 1)
            g.addPath(face)
            g.setFillColor(UIColor(palette.shadow).cgColor)
            g.fillPath()
            g.restoreGState()
            g.addPath(face)
            g.setFillColor(fill.cgColor)
            g.fillPath()
            if cursorX != nil { continue }                // a blank board while it moves the cursor
            let n = CGFloat(cell.corners.count)
            let middle = CGPoint(x: cell.corners.reduce(0) { $0 + $1.x } / n, y: cell.corners.reduce(0) { $0 + $1.y } / n)
            let (string, symbol) = label(cell.key)
            if let string {
                var big = false
                if case .char = cell.key { big = true }
                let s = NSAttributedString(string: string, attributes: [
                    .font: UIFont.systemFont(ofSize: big ? 23 : 15, weight: big || look.returnLabel == nil ? .regular : .medium), .foregroundColor: text])
                let size = s.size()
                s.draw(at: CGPoint(x: middle.x - size.width / 2, y: middle.y - size.height / 2))
            } else if let symbol, let image = UIImage(systemName: symbol, withConfiguration: UIImage.SymbolConfiguration(pointSize: 18))?
                .withTintColor(text, renderingMode: .alwaysOriginal) {
                image.draw(at: CGPoint(x: middle.x - image.size.width / 2, y: middle.y - image.size.height / 2))
            }
        }
    }

    private static func rounded(_ c: [CGPoint], radius: CGFloat) -> CGPath {
        let path = CGMutablePath()
        path.move(to: CGPoint(x: (c[0].x + c[1].x) / 2, y: (c[0].y + c[1].y) / 2))
        for i in 1...c.count { path.addArc(tangent1End: c[i % c.count], tangent2End: c[(i + 1) % c.count], radius: radius) }
        path.closeSubpath()
        return path
    }

    private func showBubble(_ cell: KeyLayout.Cell) {
        bubble.text = label(cell.key).text
        bubble.backgroundColor = look.dark ? UIColor(white: 0.5, alpha: 1) : .white
        bubble.textColor = look.dark ? .white : .black
        let size = CGSize(width: 50, height: 54)
        let x = min(bounds.width - size.width - 2, max(2, cell.middle.x - size.width / 2))
        bubble.frame = CGRect(x: x, y: cell.corners[0].y - size.height - 2, width: size.width, height: size.height)
        bubble.isHidden = false
    }

    private func refreshBubble() {
        if case .char(let c)? = presses.last?.press.key, let cell = layout.cell(.char(c)) { showBubble(cell) } else { bubble.isHidden = true }
    }

    // MARK: VoiceOver

    private final class KeyElement: UIAccessibilityElement {
        var press: () -> Void = {}
        override func accessibilityActivate() -> Bool { press(); return true }
    }

    override var accessibilityElements: [Any]? {
        get {
            if let made = super.accessibilityElements { return made }
            let names: [KeyLayout.Key: String] = [.shift: "시프트", .delete: "지우기", .globe: "다음 키보드", .hangul: "한영 전환",
                                                  .enter: look.returnLabel ?? "줄바꿈"]
            let made = layout.rows.joined().map { cell -> KeyElement in
                let e = KeyElement(accessibilityContainer: self)
                e.accessibilityLabel = names[cell.key] ?? label(cell.key).text
                e.accessibilityTraits = .keyboardKey
                e.accessibilityFrameInContainerSpace = cell.base
                e.press = { [weak self] in self?.onKey(cell.key, nil) }
                return e
            }
            super.accessibilityElements = made
            return made
        }
        set { super.accessibilityElements = newValue }
    }
}
