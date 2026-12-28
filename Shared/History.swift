import Foundation

/// One recognized utterance. Stays on this device.
struct Dictation: Codable, Identifiable, Equatable {
    var id = UUID()
    var text: String
    var date = Date()
    var seconds: Double
    var ms: Int
}

/// The app's history, in the app's own container.
enum HistoryStore {
    static let limit = 200

    private static var url: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("history.json")
    }

    static func load() -> [Dictation] {
        guard let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([Dictation].self, from: data)) ?? []
    }

    static func save(_ items: [Dictation]) {
        guard let data = try? JSONEncoder().encode(items) else { return }
        try? data.write(to: url, options: .atomic)
    }
}

/// What the keyboard typed, one JSON per line in the shared container, until the app moves it into its history.
enum Inbox {
    private static let url = TK.dir.appendingPathComponent("inbox.jsonl")

    static func add(_ item: Dictation) {
        guard var line = try? JSONEncoder().encode(item) else { return }
        line.append(0x0A)
        TK.append(line, to: url, limit: 1_000_000)
    }

    /// Takes everything out, oldest first. Moves the file away first, so a line written meanwhile is not lost.
    static func drain() -> [Dictation] {
        let taken = TK.dir.appendingPathComponent("inbox-\(UUID().uuidString).jsonl")
        guard (try? FileManager.default.moveItem(at: url, to: taken)) != nil else { return [] }
        defer { try? FileManager.default.removeItem(at: taken) }
        guard let data = try? Data(contentsOf: taken) else { return [] }
        return data.split(separator: 0x0A).compactMap { try? JSONDecoder().decode(Dictation.self, from: $0) }
    }

    static func clear() { _ = drain() }
}
