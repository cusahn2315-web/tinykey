import CoreGraphics
import Foundation

/// Where the thumbs really land: for each letter key, the sum of the distances from its middle (in key sizes) and how
/// many taps. No text and no order of keys. Shared by Korean and English, whose letters sit on the same keys.
struct TouchFit: Codable, Equatable {
    struct Spot: Codable, Equatable { var x = 0.0, y = 0.0, n = 0.0 }
    private(set) var spots: [String: Spot] = [:]

    var taps: Int { Int(spots.values.reduce(0) { $0 + $1.n }) }

    /// `weight`: practice taps, whose key is certain, count more than everyday ones.
    mutating func add(_ key: Character, _ d: CGPoint, weight: Double = 1) {
        guard abs(d.x) < 1.2, abs(d.y) < 1 else { return }        // meant for another key
        var s = spots[String(key)] ?? Spot()
        if s.n >= 120 { s.x /= 2; s.y /= 2; s.n /= 2 }            // hands change: old taps fade
        s.x += d.x * weight; s.y += d.y * weight; s.n += weight
        spots[String(key)] = s
    }

    /// How far to move each key. With few taps a key follows the hand's overall drift, and no key moves far.
    func offsets() -> [Character: CGPoint] {
        let all = spots.values.reduce(into: Spot()) { $0.x += $1.x; $0.y += $1.y; $0.n += $1.n }
        let hand = CGPoint(x: all.x / (all.n + 20), y: all.y / (all.n + 20))
        var out: [Character: CGPoint] = [:]
        for key in "qwertyuiopasdfghjklzxcvbnm" {
            let s = spots[String(key)] ?? Spot()
            let x = (s.x + 4 * hand.x) / (s.n + 4), y = (s.y + 4 * hand.y) / (s.n + 4)
            out[key] = CGPoint(x: min(0.3, max(-0.3, x)), y: min(0.24, max(-0.24, y)))
        }
        return out
    }
}

/// The keys of one page for a given size. Every point belongs to a key: there are no dead gaps.
struct KeyLayout {
    enum Page { case letters, numbers, symbols }

    enum Key: Hashable {
        case char(Character)
        case shift, delete, page(Page), globe, hangul, space, enter
    }

    struct Cell {
        var key: Key
        var base: CGRect          // the plain, unfitted cell, gaps included
        var middle: CGPoint       // where taps are expected
        var corners: [CGPoint]    // the drawn key: top left, top right, bottom right, bottom left
    }

    let size: CGSize
    let unit: CGSize              // one letter cell
    private(set) var rows: [[Cell]] = []
    private static let gap = CGSize(width: 3, height: 5)

    init(page: Page, size: CGSize, globe: Bool, offsets: [Character: CGPoint] = [:]) {
        self.size = size
        unit = CGSize(width: size.width / 10, height: size.height / 4)
        let chars = { (s: String) in s.map { (Key.char($0), 1.0) } }
        var plan: [[(Key, Double)]]                 // widths in letter cells
        switch page {
        case .letters:
            plan = [chars("qwertyuiop"), chars("asdfghjkl"), [(.shift, 1.5)] + chars("zxcvbnm") + [(.delete, 1.5)]]
        case .numbers:
            plan = [chars("1234567890"), chars("-/:;()₩&@\""), [(.page(.symbols), 1.5)] + ".,?!'".map { (.char($0), 1.4) } + [(.delete, 1.5)]]
        case .symbols:
            plan = [chars("[]{}#%^*+="), chars("_\\|~<>€£¥•"), [(.page(.numbers), 1.5)] + ".,?!'".map { (.char($0), 1.4) } + [(.delete, 1.5)]]
        }
        let left: [(Key, Double)] = [(.page(page == .letters ? .numbers : .letters), 1.35)] + (globe ? [(.globe, 1.1)] : []) + [(.hangul, 1.25)]
        plan.append(left + [(.space, 10 - 2.1 - left.reduce(0) { $0 + $1.1 }), (.enter, 2.1)])

        for (r, row) in plan.enumerated() {
            var x = (10 - row.reduce(0) { $0 + $1.1 }) / 2 * unit.width
            rows.append(row.map { key, w in
                let base = CGRect(x: x, y: CGFloat(r) * unit.height, width: w * unit.width, height: unit.height)
                x += base.width
                var middle = CGPoint(x: base.midX, y: base.midY)
                if page == .letters, case .char(let c) = key, let o = offsets[c] {
                    middle.x += o.x * unit.width
                    middle.y += o.y * unit.height
                }
                return Cell(key: key, base: base, middle: middle, corners: [])
            })
        }
        for r in rows.indices {
            for i in rows[r].indices {
                let g = Self.gap
                rows[r][i].corners = [corner(r, i, top: true, right: false, dx: g.width, dy: g.height),
                                      corner(r, i, top: true, right: true, dx: -g.width, dy: g.height),
                                      corner(r, i, top: false, right: true, dx: -g.width, dy: -g.height),
                                      corner(r, i, top: false, right: false, dx: g.width, dy: -g.height)]
            }
        }
    }

    func cell(at p: CGPoint) -> Cell {
        let r = p.y >= edge(3, p.x) ? 3 : p.y >= edge(2, p.x) ? 2 : p.y >= edge(1, p.x) ? 1 : 0
        return rows[r][(0..<rows[r].count - 1).filter { p.x > side(r, $0, p.y) }.count]
    }

    func cell(_ key: Key) -> Cell? { rows.joined().first { $0.key == key } }

    /// Distance of a tap from the plain middle of a key, in key sizes.
    func distance(_ p: CGPoint, from cell: Cell) -> CGPoint {
        CGPoint(x: (p.x - cell.base.midX) / unit.width, y: (p.y - cell.base.midY) / unit.height)
    }

    // MARK: borders

    /// The border above row r at x: halfway between the expected taps of the rows on both sides.
    private func edge(_ r: Int, _ x: CGFloat) -> CGFloat {
        let y = CGFloat(r) * unit.height
        guard r == 1 || r == 2 else { return y }       // the outer edge, and the bottom row, stay put
        return y + (shift(r - 1, x) + shift(r, x)) / 2
    }

    /// How far row r has moved up or down at x.
    private func shift(_ r: Int, _ x: CGFloat) -> CGFloat {
        let row = rows[r]
        let d = { (c: Cell) in c.middle.y - c.base.midY }
        guard let i = row.lastIndex(where: { $0.base.midX <= x }) else { return d(row[0]) }
        guard i + 1 < row.count else { return d(row[i]) }
        let t = (x - row[i].base.midX) / (row[i + 1].base.midX - row[i].base.midX)
        return d(row[i]) * (1 - t) + d(row[i + 1]) * t
    }

    /// The border between keys i and i + 1 of row r at height y: halfway between, at a right angle to the line joining them.
    private func side(_ r: Int, _ i: Int, _ y: CGFloat) -> CGFloat {
        let a = rows[r][i], b = rows[r][i + 1]
        let moved = (a.middle.x - a.base.midX + b.middle.x - b.base.midX) / 2
        let slope = min(0.18, max(-0.18, (b.middle.y - a.middle.y) / max(1, b.middle.x - a.middle.x)))   // stay key-shaped
        return a.base.maxX + moved - (y - (a.middle.y + b.middle.y) / 2) * slope
    }

    private func corner(_ r: Int, _ i: Int, top: Bool, right: Bool, dx: CGFloat, dy: CGFloat) -> CGPoint {
        let row = rows[r], border = top ? r : r + 1
        let x = { (y: CGFloat) -> CGFloat in
            right ? (i + 1 < row.count ? side(r, i, y) : row[i].base.maxX) : (i > 0 ? side(r, i - 1, y) : row[i].base.minX)
        }
        var y = edge(border, right ? row[i].base.maxX : row[i].base.minX)
        y = edge(border, x(y))
        return CGPoint(x: x(y) + dx, y: y + dy)
    }
}
