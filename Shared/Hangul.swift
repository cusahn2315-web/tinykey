import Foundation

/// Two-set (두벌식) Hangul on QWERTY positions: key -> jamo, jamo -> syllables, and back.
enum Hangul {
    private static let plain: [Character: Character] = [
        "q": "ㅂ", "w": "ㅈ", "e": "ㄷ", "r": "ㄱ", "t": "ㅅ", "y": "ㅛ", "u": "ㅕ", "i": "ㅑ", "o": "ㅐ", "p": "ㅔ",
        "a": "ㅁ", "s": "ㄴ", "d": "ㅇ", "f": "ㄹ", "g": "ㅎ", "h": "ㅗ", "j": "ㅓ", "k": "ㅏ", "l": "ㅣ",
        "z": "ㅋ", "x": "ㅌ", "c": "ㅊ", "v": "ㅍ", "b": "ㅠ", "n": "ㅜ", "m": "ㅡ",
    ]
    private static let shifted: [Character: Character] = ["q": "ㅃ", "w": "ㅉ", "e": "ㄸ", "r": "ㄲ", "t": "ㅆ", "o": "ㅒ", "p": "ㅖ"]

    static func jamo(_ key: Character, shift: Bool) -> Character { (shift ? shifted[key] : nil) ?? plain[key] ?? key }

    private static let cho = Array("ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ")
    private static let jung = Array("ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ")
    private static let jong: [Character?] = [nil] + Array("ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ").map { $0 }
    private static let pairs: [String: Character] = [
        "ㅗㅏ": "ㅘ", "ㅗㅐ": "ㅙ", "ㅗㅣ": "ㅚ", "ㅜㅓ": "ㅝ", "ㅜㅔ": "ㅞ", "ㅜㅣ": "ㅟ", "ㅡㅣ": "ㅢ",
        "ㄱㅅ": "ㄳ", "ㄴㅈ": "ㄵ", "ㄴㅎ": "ㄶ", "ㄹㄱ": "ㄺ", "ㄹㅁ": "ㄻ", "ㄹㅂ": "ㄼ", "ㄹㅅ": "ㄽ", "ㄹㅌ": "ㄾ",
        "ㄹㅍ": "ㄿ", "ㄹㅎ": "ㅀ", "ㅂㅅ": "ㅄ",
    ]

    private static func isVowel(_ c: Character) -> Bool { jung.contains(c) }

    /// Typed jamo -> what they spell, one entry per written character with the number of jamo it took.
    static func syllables(_ keys: [Character]) -> [(text: Character, count: Int)] {
        var out: [(text: Character, count: Int)] = []
        var i = 0
        func at(_ j: Int) -> Character? { j < keys.count ? keys[j] : nil }
        func vowel(_ j: Int) -> (Character, Int)? {
            guard let v = at(j), isVowel(v) else { return nil }
            if let w = at(j + 1), let both = pairs[String([v, w])], isVowel(both) { return (both, 2) }
            return (v, 1)
        }
        while i < keys.count {
            let start = i
            guard let c = cho.firstIndex(of: keys[i]), let (v, used) = vowel(i + 1), let m = jung.firstIndex(of: v) else {
                if let (v, used) = vowel(i) { out.append((v, used)); i += used } else { out.append((keys[i], 1)); i += 1 }
                continue
            }
            i += 1 + used
            var t = 0
            // A consonant closes the syllable unless a vowel follows: then it starts the next one.
            if let a = at(i), let one = jong.firstIndex(of: a), !(at(i + 1).map(isVowel) ?? false) {
                t = one
                i += 1
                if let b = at(i), let both = pairs[String([a, b])], let two = jong.firstIndex(of: both),
                   !(at(i + 1).map(isVowel) ?? false) {
                    t = two
                    i += 1
                }
            }
            out.append((Character(UnicodeScalar(0xAC00 + (c * 21 + m) * 28 + t)!), i - start))
        }
        return out
    }

    /// The letter keys (without shift) that spell a text; other characters are left out.
    static func keys(for character: Character) -> [Character] {
        var parts: [Character] = [character]
        if let s = character.unicodeScalars.first?.value, (0xAC00...0xD7A3).contains(s) {
            let n = Int(s) - 0xAC00
            parts = [cho[n / 588], jung[n % 588 / 28]] + (jong[n % 28].map { [$0] } ?? [])
        }
        return parts.flatMap { p in pairs.first { $0.value == p }.map { Array($0.key) } ?? [p] }
            .compactMap { p in (plain.first { $0.value == p } ?? shifted.first { $0.value == p })?.key }
    }
}
