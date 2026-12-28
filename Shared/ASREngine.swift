import Foundation

/// tinyasr (C API, static library) over the bundled Korean and English models. All on-device.
final class ASREngine: @unchecked Sendable {  // every entry point takes `lock`
    enum Failure: Error, LocalizedError {
        case load(String), recognize(String)
        var errorDescription: String? {
            switch self { case .load(let s), .recognize(let s): return s }
        }
    }

    /// The models ship once, in the app; the keyboard (tinykey.app/PlugIns/x.appex) reads them from there.
    private let dir: URL = {
        var bundle = Bundle.main.bundleURL
        if bundle.pathExtension == "appex" { bundle = bundle.deletingLastPathComponent().deletingLastPathComponent() }
        return bundle.appendingPathComponent("Models", isDirectory: true)
    }()
    private var models: [String: OpaquePointer] = [:]   // model file stem -> tinyasr_models*
    private var lid: OpaquePointer?
    private let lock = NSLock()

    /// Performance cores: steps wait for their slowest thread, so mixing in efficiency cores is slower.
    private let threads: UInt32 = {
        var n: Int32 = 0; var size = MemoryLayout<Int32>.size
        sysctlbyname("hw.perflevel0.physicalcpu", &n, &size, nil, 0)
        return UInt32(max(1, min(Int(n), 4)))
    }()

    /// A keyboard gets little memory (~180 MB on an iPhone 17e): there, only one recognizer is loaded at a time.
    private let single = Bundle.main.bundleURL.pathExtension == "appex"
    private var lastStem = "ko"

    /// Loads everything (the app).
    func load() throws {
        lock.lock(); defer { lock.unlock() }
        _ = try model("ko")
        _ = try model("en-es-it-pt")
        try loadLID()
    }

    /// Loads what the next recognition will most likely need, while the user is still talking (the keyboard).
    func prepare(_ lang: TK.Lang) {
        lock.lock(); defer { lock.unlock() }
        if lang == .auto { try? loadLID() }
        _ = try? model(lang == .auto ? lastStem : stem(lang.rawValue))
    }

    /// Gives the memory back. The models load again in ~0.1 s when needed.
    func unload() {
        lock.lock(); defer { lock.unlock() }
        models.values.forEach { tinyasr_free($0) }
        models.removeAll()
        if let lid { tinylid_free(lid) }
        lid = nil
    }

    private func stem(_ code: String) -> String { code == "en" ? "en-es-it-pt" : "ko" }

    private func loadLID() throws {
        guard lid == nil else { return }
        let lidData = try Data(contentsOf: dir.appendingPathComponent("tinylid.bin"))
        let vadData = try Data(contentsOf: dir.appendingPathComponent("silero_vad.onnx"))
        lid = lidData.withUnsafeBytes { tinylid_load($0.bindMemory(to: UInt8.self).baseAddress, $0.count) }
        guard let lid else { throw Failure.load("tinylid.bin을 읽지 못했습니다") }
        _ = vadData.withUnsafeBytes { tinylid_set_vad(lid, $0.bindMemory(to: UInt8.self).baseAddress, $0.count) }
    }

    private func model(_ stem: String) throws -> OpaquePointer {
        if let m = models[stem] { return m }
        if single {
            models.values.forEach { tinyasr_free($0) }
            models.removeAll()
        }
        var err = [CChar](repeating: 0, count: 512)
        let tzf = dir.appendingPathComponent("\(stem).tzf").path
        let vad = dir.appendingPathComponent("silero_vad.onnx").path
        guard let m = tinyasr_load_file(tzf, vad, &err, err.count) else {
            throw Failure.load("\(stem): \(String(cString: err))")
        }
        tinyasr_set_threads(m, threads)
        models[stem] = m
        lastStem = stem
        return m
    }

    /// Korean or English, by tinylid; Korean when it hears no speech.
    func detect(_ pcm: [Float]) -> String {
        guard let lid else { return "ko" }
        var out = [CChar](repeating: 0, count: 32)
        var p: Float = 0
        let ok = pcm.withUnsafeBufferPointer { tinylid_detect(lid, $0.baseAddress, $0.count, "ko,en", &out, out.count, &p) }
        return ok == 1 ? String(cString: out) : "ko"
    }

    /// 16 kHz mono float PCM -> text.
    func transcribe(_ pcm: [Float], lang: TK.Lang) throws -> String {
        lock.lock(); defer { lock.unlock() }
        if lang == .auto { try loadLID() }
        let code = lang == .auto ? detect(pcm) : lang.rawValue
        let m = try model(stem(code))
        var err = [CChar](repeating: 0, count: 512)
        guard let f = tinyasr_file_new(m, code, 0, &err, err.count) else {
            throw Failure.recognize(String(cString: err))
        }
        defer { tinyasr_file_free(f) }
        pcm.withUnsafeBufferPointer { tinyasr_file_push(f, $0.baseAddress, $0.count) }
        tinyasr_file_finish(f)
        var text = ""
        while let s = tinyasr_file_next(f) {
            guard let data = String(cString: s).data(using: .utf8),
                  let words = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { continue }
            for w in words {
                guard let t = w["text"] as? String else { continue }
                let join = (w["join"] as? Bool) ?? false
                if !text.isEmpty && !join && !text.hasSuffix("\n") { text += " " }
                text += t
            }
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
