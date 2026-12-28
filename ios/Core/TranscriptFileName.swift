import Foundation

/// Shared Save/Share naming contract. Bound the title by UTF-8 bytes, not UTF-16 units.
enum TranscriptFileName {
    static func make(video: String, title: String?, timed: Bool) -> String {
        precondition(Video.parse(video) == video)
        let raw = (title ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = raw.caseInsensitiveCompare(video) == .orderedSame ? "" : raw.lowercased()
        var name = ""
        var bytes = 0
        var pendingSpace = false
        let forbidden = CharacterSet(charactersIn: "\"*/:<>?\\|")
        for scalar in lower.unicodeScalars {
            if CharacterSet.whitespacesAndNewlines.contains(scalar) {
                pendingSpace = !name.isEmpty
                continue
            }
            if forbidden.contains(scalar) || CharacterSet.controlCharacters.contains(scalar) ||
                scalar.properties.generalCategory == .format { continue }
            let part = String(scalar)
            let size = part.utf8.count + (pendingSpace ? 1 : 0)
            if bytes + size > 160 { break }
            if pendingSpace { name.append("_") }
            name.append(part)
            bytes += size
            pendingSpace = false
        }
        let safe = name.trimmingCharacters(in: CharacterSet(charactersIn: "_."))
        return "YouTube-" + (safe.isEmpty ? "" : safe + "-") + video + (timed ? "-timed" : "") + ".txt"
    }
}
