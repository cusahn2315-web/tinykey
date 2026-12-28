import Foundation

/// What to type while the keys learn the hand. Never the same twice in a row: a session takes sentences not used yet,
/// preferring those with keys the session still lacks. None needs shift (no double consonants, ㅒ or ㅖ).
enum PracticeText {
    struct Line: Equatable {
        var text: String, hangul: Bool

        /// Every key to hit, with the place of its character in the text.
        var keys: [(key: Character, char: Int)] {
            text.enumerated().flatMap { i, c in
                (hangul ? Hangul.keys(for: c) : c == " " ? [] : [c]).map { ($0, i) }
            }
        }
    }

    /// The first time: two lines with nearly every key.
    static let first = [Line(text: korean[0], hangul: true), Line(text: korean[1], hangul: true)]

    static let korean = [
        "다람쥐 헌 쳇바퀴에 타고파", "여유로운 요즘 우유 한 병", "토요일 오후에 카페에서 만나요", "유리컵에 차가운 포도 주스",
        "버스 정류장 앞 작은 분식집", "휴대폰 충전기를 챙겨 주세요", "제주도 푸른 바다가 보여요", "커피 향이 퍼지는 아침",
        "퇴근하고 한강에서 자전거 타요", "여름 휴가는 동해로 가요", "냉장고에 두부랑 애호박 하나", "축구 경기 표를 구해 줘",
        "택배는 문 앞에 놓아 주세요", "야구장 치킨은 왜 더 맛나요", "비 오는 날 파전에 막걸리", "우표를 모으는 취미가 생겨요",
        "겨울 코트를 세탁소에 맡겨요", "얇은 티셔츠 두 벌 챙기기", "피아노 연주를 들으며 휴식", "구름 위로 비행기가 지나가요",
        "프랑스 요리를 배우는 중", "교통 카드 충전해 주세요", "노트북 배터리가 부족해요", "해 지는 바닷가 노을 풍경",
    ]
    static let english = [
        "the quick brown fox jumps over", "pack my box with five dozen jugs", "see you at the cafe around six",
        "can we move the call to friday", "my flight lands just after seven", "please bring a jacket and gloves",
        "a lazy cat naps in the quiet sun", "we mixed lemon juice with honey", "the zebra quietly walked back",
        "save your work before you go",
    ]

    /// Two Korean lines and an English one.
    static func next() -> [Line] {
        var used = Set(UserDefaults.standard.stringArray(forKey: "practiced") ?? first.map(\.text))
        var covered = Set<Character>()
        let lines = [true, true, false].map { hangul -> Line in
            let all = hangul ? korean : english
            if all.allSatisfy(used.contains) { used.subtract(all) }
            let some = all.filter { !used.contains($0) }.shuffled().prefix(6).map { Line(text: $0, hangul: hangul) }
            let pick = some.max { a, b in Set(a.keys.map(\.key)).subtracting(covered).count < Set(b.keys.map(\.key)).subtracting(covered).count }!
            used.insert(pick.text)
            covered.formUnion(pick.keys.map(\.key))
            return pick
        }
        UserDefaults.standard.set(Array(used), forKey: "practiced")
        return lines
    }
}
