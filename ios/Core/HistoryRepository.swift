import Foundation

enum HistoryFiles {
    static func write(_ data:Data,to url:URL) throws {
        try FileManager.default.createDirectory(at:url.deletingLastPathComponent(),withIntermediateDirectories:true)
        #if os(iOS)
        try data.write(to:url,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication])
        #else
        try data.write(to:url,options:.atomic)
        #endif
    }
}
struct HistoryTransfer: Codable, Equatable, Identifiable {
    var schema=1
    var id=UUID()
    let transcript:Transcript
    static let maximumBytes=8_000_000
    func validated() throws -> Self {
        let item=transcript
        guard schema==1,Video.parse(item.video)==item.video,Provider.allCases.contains(item.provider),
              item.title.unicodeScalars.count<=500,item.date.timeIntervalSince1970.isFinite,
              !item.plain.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty,
              item.plain.utf16.count<=1_000_000,!item.plain.contains("\0"),
              item.timed == nil || (item.usableTimedText != nil && item.timed!.utf16.count<=1_000_000 && !item.timed!.contains("\0")) else {
            throw TranscriptError.malformed
        }
        return self
    }
    func encoded() throws -> Data {
        let bytes=try JSONEncoder().encode(validated())
        guard bytes.count<=Self.maximumBytes else { throw TranscriptError.tooLarge }
        return bytes
    }
    static func decode(_ data:Data) throws -> Self {
        guard data.count<=maximumBytes else { throw TranscriptError.tooLarge }
        return try JSONDecoder().decode(Self.self,from:data).validated()
    }
    static func read(_ url:URL) throws -> Self {
        let info=try url.resourceValues(forKeys:[.fileSizeKey])
        if let size=info.fileSize,size>maximumBytes { throw TranscriptError.tooLarge }
        return try decode(Data(contentsOf:url))
    }
}
extension HistoryArchive {
    /// Apply only mutations made since the last durable read. The archive can have
    /// changed in another process (e.g. a native App Intent) in the meantime.
    func reconciled(from base:Self,onto durable:Self) -> Self {
        var active=Dictionary(durable.history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        let before=Dictionary(base.history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        let after=Dictionary(history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        for (id,old) in before where after[id]==nil {
            if let current=active[id],current.date<=old.date { active.removeValue(forKey:id) }
        }
        for (id,item) in after where item != before[id] {
            if let old=before[id],active[id]==nil,item.date<=old.date { continue }
            if active[id].map({$0.date<=item.date}) ?? true { active[id]=item }
        }
        let oldTrash=Dictionary(base.trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        let newTrash=Dictionary(trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        var deleted=Dictionary(durable.trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        for id in oldTrash.keys where newTrash[id]==nil { deleted.removeValue(forKey:id) }
        for (id,entry) in newTrash where oldTrash[id] != entry { deleted[id]=entry }
        var seen=Set<UUID>()
        let receipts=((durable.importedTransfers ?? [])+(importedTransfers ?? [])).filter{seen.insert($0).inserted}
        return Self(history:active.values.sorted{$0.date==$1.date ? $0.id<$1.id : $0.date>$1.date},
                    trash:deleted.values.sorted{$0.deletedAt==$1.deletedAt ? $0.id.uuidString<$1.id.uuidString : $0.deletedAt>$1.deletedAt},
                    importedTransfers:receipts.isEmpty ? nil : Array(receipts.suffix(512)))
    }
    mutating func importTransfer(_ transfer:HistoryTransfer) {
        guard !(importedTransfers ?? []).contains(transfer.id) else { return }
        let item=transfer.transcript
        // A delayed/replayed handoff must not resurrect a transcript deliberately deleted after it was retrieved.
        if !trash.contains(where:{$0.transcript.id==item.id && $0.deletedAt>=item.date}) { insert(item) }
        importedTransfers=Array(((importedTransfers ?? [])+[transfer.id]).suffix(512))
    }
}
enum HistoryRepository {
    static func read(_ path:URL) throws -> HistoryArchive {
        guard FileManager.default.fileExists(atPath:path.path) else { return HistoryArchive() }
        return try HistoryArchive.decode(Data(contentsOf:path))
    }
    static func commit(path:URL,base:HistoryArchive,local:HistoryArchive,transfers:[HistoryTransfer]=[]) throws -> HistoryArchive {
        try FileManager.default.createDirectory(at:path.deletingLastPathComponent(),withIntermediateDirectories:true)
        func transaction(_ target:URL) throws -> HistoryArchive {
            let durable=try read(target)
            var next=local.reconciled(from:base,onto:durable)
            for transfer in transfers { next.importTransfer(try transfer.validated()) }
            if next != durable { try HistoryFiles.write(JSONEncoder().encode(next),to:target) }
            return next
        }
        #if canImport(Darwin)
        // Coordinated replacement prevents cross-process stale reads, while atomic
        // writing preserves the old archive if a write is interrupted.
        var coordinationError:NSError?
        var outcome:Result<HistoryArchive,Error>?
        NSFileCoordinator(filePresenter:nil).coordinate(writingItemAt:path,options:.forReplacing,error:&coordinationError) { url in
            outcome=Result { try transaction(url) }
        }
        if let coordinationError { throw coordinationError }
        guard let outcome else { throw CocoaError(.fileWriteUnknown) }
        return try outcome.get()
        #else
        return try transaction(path)
        #endif
    }
}
/// The extension writes independent, atomically-created envelopes; it never
/// reads or replaces the application's archive and never stores provider keys.
enum SharedHistoryInbox {
    static let canonicalGroup="group.io.github.lgg.youtubetranscript.ios"
    static func groupCandidates(remapped:[String]) -> [String] {
        var seen=Set<String>()
        return (remapped.filter{$0==canonicalGroup || $0.hasPrefix(canonicalGroup+".")}+[canonicalGroup]).filter{seen.insert($0).inserted}
    }
    static func root() -> URL? {
        #if os(iOS)
        let remapped=Bundle.main.object(forInfoDictionaryKey:"ALTAppGroups") as? [String] ?? []
        for group in groupCandidates(remapped:remapped) {
            if let container=FileManager.default.containerURL(forSecurityApplicationGroupIdentifier:group) {
                return container.appendingPathComponent("TranscriptHistoryInbox-v1",isDirectory:true)
            }
        }
        #endif
        return nil
    }
    static func deposit(_ transfer:HistoryTransfer,root:URL) throws {
        try HistoryFiles.write(transfer.encoded(),to:root.appendingPathComponent(transfer.id.uuidString+".json"))
    }
    static func files(root:URL) throws -> [URL] {
        guard FileManager.default.fileExists(atPath:root.path) else { return [] }
        return try FileManager.default.contentsOfDirectory(at:root,includingPropertiesForKeys:[.isRegularFileKey,.isSymbolicLinkKey],options:[.skipsHiddenFiles])
            .filter { url in
                guard url.pathExtension=="json",UUID(uuidString:url.deletingPathExtension().lastPathComponent) != nil,
                      let values=try? url.resourceValues(forKeys:[.isRegularFileKey,.isSymbolicLinkKey]) else { return false }
                return values.isRegularFile==true && values.isSymbolicLink != true
            }.sorted{$0.lastPathComponent<$1.lastPathComponent}
    }
}
