import CoreGraphics
import Foundation

/// The text field, as far as typing is concerned (a UITextDocumentProxy; a string in tests).
protocol TypingTarget: AnyObject {
    var before: String? { get }          // text before the cursor, if the app tells
    func insert(_ text: String)
    func deleteBackward()
}

/// Turns key taps into text (Hangul composition, shift, sentence capitals) and learns from corrections.
final class Typer {
    enum Shift { case off, on, lock }

    weak var target: TypingTarget?
    var hangul = true
    var capitals = true                  // the field wants sentences to start with a capital
    var shift = Shift.off
    var fit = TouchFit()
    private(set) var fitChanged = false

    private var jamo: [Character] = []   // the syllable being composed
    private var composed = ""            // ... as it stands in the text
    private var editedAt = Date.distantPast
    private var spaceAt = Date.distantPast
    private var shiftAt = Date.distantPast
    private var autoShift = false
    /// The last letter tap, kept until the next key shows whether it was meant.
    private var lastTap: (key: Character, at: CGPoint)?
    private var regretted: (key: Character, at: CGPoint)?

    // MARK: keys

    /// `at`: where in the key the thumb landed; nil when it slid there from another key.
    func letter(_ key: Character, at: CGPoint?) {
        learn(key, at)
        dropStaleComposition()
        if hangul {
            let next = jamo + [Hangul.jamo(key, shift: shift != .off)]
            write(next)
        } else {
            finish()
            insert(shift == .off ? String(key) : key.uppercased())
        }
        if shift == .on { shift = .off }
    }

    func symbol(_ s: String) {
        settleTap()
        finish()
        insert(s)
        updateCapitals()
    }

    func space() {
        settleTap()
        finish()
        // Two quick spaces after a word end the sentence.
        if Date().timeIntervalSince(spaceAt) < 0.35, let t = target?.before, t.hasSuffix(" "),
           let c = t.dropLast().last, c.isLetter || c.isNumber {
            target?.deleteBackward()
            insert(". ")
            spaceAt = .distantPast
        } else {
            insert(" ")
            spaceAt = Date()
        }
        updateCapitals()
    }

    func backspace() {
        regretted = lastTap
        lastTap = nil
        dropStaleComposition()
        if jamo.count > 1 {
            write(Array(jamo.dropLast()))
        } else {
            finish()
            target?.deleteBackward()
            editedAt = Date()
            updateCapitals()
        }
    }

    func tapShift() {
        let now = Date()
        shift = shift == .on && now.timeIntervalSince(shiftAt) < 0.35 && !autoShift ? .lock : shift == .off ? .on : .off
        autoShift = false
        shiftAt = now
    }

    func switchLanguage() {
        settleTap()
        finish()
        hangul.toggle()
        shift = .off
        updateCapitals()
    }

    /// The syllable is done: something else is typed, or the cursor went elsewhere.
    func finish() {
        jamo = []
        composed = ""
    }

    /// The field changed, or the keyboard went away.
    func reset() {
        finish()
        lastTap = nil
        regretted = nil
        shift = .off
        updateCapitals()
    }

    func updateCapitals() {
        guard !hangul, capitals, shift != .lock else { return }
        let t = target?.before ?? ""
        let start = t.isEmpty || t.hasSuffix("\n") || [". ", "? ", "! "].contains { t.hasSuffix($0) }
        if start { shift = .on; autoShift = true } else if autoShift { shift = .off; autoShift = false }
    }

    func takeFit() -> TouchFit? {
        defer { fitChanged = false }
        return fitChanged ? fit : nil
    }

    // MARK: composition

    /// Replaces the syllable in the text by what these jamo spell, touching only what differs.
    private func write(_ next: [Character]) {
        let parts = Hangul.syllables(next)
        let text = String(parts.map(\.text))
        if text != composed {
            let same = text.commonPrefix(with: composed).count
            for _ in 0..<(composed.count - same) { target?.deleteBackward() }
            if same < text.count { target?.insert(String(text.dropFirst(same))) }
        }
        jamo = Array(next.suffix(parts.last?.count ?? 0))
        composed = parts.last.map { String($0.text) } ?? ""
        editedAt = Date()
    }

    private func insert(_ s: String) {
        target?.insert(s)
        editedAt = Date()
    }

    /// The user may have moved the cursor or sent the message since. While typing fast the app's report lags, so it
    /// only counts after a pause; apps that never report anything are taken at our word.
    private func dropStaleComposition() {
        guard !jamo.isEmpty, Date().timeIntervalSince(editedAt) > 0.6, let t = target?.before else { return }
        if !t.hasSuffix(composed) { finish() }
    }

    // MARK: learning

    /// A tap that was not deleted was meant. One that was deleted and replaced by a neighboring key was meant for that
    /// neighbor: the keyboard was wrong, not the thumb.
    private func learn(_ key: Character, _ at: CGPoint?) {
        settleTap()
        if let r = regretted, r.key != key, let d = Self.step(from: key, to: r.key), abs(d.x) <= 1.1, abs(d.y) <= 1 {
            fit.add(key, CGPoint(x: r.at.x + d.x, y: r.at.y + d.y))
            fitChanged = true
        }
        regretted = nil
        lastTap = at.map { (key, $0) }
    }

    private func settleTap() {
        guard let t = lastTap else { return }
        fit.add(t.key, t.at)
        fitChanged = true
        lastTap = nil
    }

    /// From one letter key to another, in key sizes.
    private static func step(from a: Character, to b: Character) -> CGPoint? {
        func place(_ c: Character) -> CGPoint? {
            for (y, (row, x0)) in [("qwertyuiop", 0.0), ("asdfghjkl", 0.5), ("zxcvbnm", 1.5)].enumerated() {
                if let i = Array(row).firstIndex(of: c) { return CGPoint(x: x0 + Double(i), y: Double(y)) }
            }
            return nil
        }
        guard let p = place(a), let q = place(b) else { return nil }
        return CGPoint(x: q.x - p.x, y: q.y - p.y)
    }
}
