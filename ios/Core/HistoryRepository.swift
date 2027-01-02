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
              item.title.unicodeScalars.count<=500,(item.manualTitle?.unicodeScalars.count ?? 0)<=500,item.manualTitleEdited?.timeIntervalSince1970.isFinite != false,item.date.timeIntervalSince1970.isFinite,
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
    func reconciled(from base:Self,onto durable:Self,sharing:Bool=true) -> Self {
        var active=Dictionary(durable.history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        let before=Dictionary(base.history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        let after=Dictionary(history.map{($0.id,$0)},uniquingKeysWith:{a,b in a.date>=b.date ? a : b})
        for (id,old) in before where after[id]==nil {
            if let current=active[id],current.date<=old.date { active.removeValue(forKey:id) }
        }
        for (id,item) in after.sorted(by:{ (before[$0.key] == nil ? 1 : 0) < (before[$1.key] == nil ? 1 : 0) }) where item != before[id] {
            if let old=before[id],active[id]==nil,item.date<=old.date { continue }
            guard let current=active[id] else {
                let restored=base.trash.first{row in row.transcript.id==item.id && row.transcript.date==item.date && !trash.contains(where:{$0.id==row.id})}
                let durableRestore=restored.flatMap{ row in durable.trash.first{$0.id==row.id}?.transcript }
                let previous=base.history.filter{$0.video==item.video}
                let latest=durable.history.filter{$0.video==item.video}
                let changed=previous.count != latest.count || previous.contains{old in
                    !latest.contains{$0.id==old.id && $0.manualTitle==old.manualTitle && $0.manualTitleEdited==old.manualTitleEdited}
                }
                let inheritedOrBlank=item.manualTitle==nil || previous.contains{$0.manualTitle==item.manualTitle && $0.manualTitleEdited==item.manualTitleEdited}
                active[id]=durableRestore ?? (before[id]==nil && restored==nil && changed && inheritedOrBlank
                    ? Self(history:Array(active.values)).resolved(item,sharing:sharing) : item)
                continue
            }
            let old=before[id]
            let edited=old.map{$0.manualTitle != item.manualTitle || $0.manualTitleEdited != item.manualTitleEdited} ?? false
            var next=item.date>current.date ? item : current
            if item.date>current.date,item.titleNeedsLookup==true,let title=current.automaticTitle { next.title=title }
            if let old, item.date==current.date && (old.title != item.title || old.titleNeedsLookup != item.titleNeedsLookup) {
                next.title=item.title; next.titleNeedsLookup=item.titleNeedsLookup
            }
            next.manualTitle=edited ? item.manualTitle : current.manualTitle
            next.manualTitleEdited=edited ? item.manualTitleEdited : current.manualTitleEdited
            active[id]=next
        }
        let oldTrash=Dictionary(base.trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        let newTrash=Dictionary(trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        var deleted=Dictionary(durable.trash.map{($0.id,$0)},uniquingKeysWith:{a,_ in a})
        for id in oldTrash.keys where newTrash[id]==nil { deleted.removeValue(forKey:id) }
        for (id,entry) in newTrash where oldTrash[id] != entry {
            guard let old=oldTrash[id] else {
                var moved=entry
                if let previous=before[entry.transcript.id],let latest=durable.history.first(where:{$0.id==entry.transcript.id && $0.date==entry.transcript.date}),previous.date==entry.transcript.date {
                    if previous.manualTitle==entry.transcript.manualTitle && previous.manualTitleEdited==entry.transcript.manualTitleEdited {
                        moved.transcript.manualTitle=latest.manualTitle; moved.transcript.manualTitleEdited=latest.manualTitleEdited
                    }
                    if previous.title==entry.transcript.title && previous.titleNeedsLookup==entry.transcript.titleNeedsLookup {
                        moved.transcript.title=latest.title; moved.transcript.titleNeedsLookup=latest.titleNeedsLookup
                    }
                }
                deleted[id]=moved; continue
            }
            guard var current=deleted[id] else { continue }
            if old.transcript.manualTitle != entry.transcript.manualTitle || old.transcript.manualTitleEdited != entry.transcript.manualTitleEdited {
                current.transcript.manualTitle=entry.transcript.manualTitle
                current.transcript.manualTitleEdited=entry.transcript.manualTitleEdited
            }
            if old.transcript.title != entry.transcript.title || old.transcript.titleNeedsLookup != entry.transcript.titleNeedsLookup {
                current.transcript.title=entry.transcript.title
                current.transcript.titleNeedsLookup=entry.transcript.titleNeedsLookup
            }
            deleted[id]=current
        }
        for (identity,old) in before {
            guard let edited=after[identity],edited.manualTitle != old.manualTitle || edited.manualTitleEdited != old.manualTitleEdited else { continue }
            for (key,entry) in deleted where oldTrash[key]==nil && entry.transcript.id==identity && entry.transcript.date==old.date {
                var row=entry
                row.transcript.manualTitle=edited.manualTitle; row.transcript.manualTitleEdited=edited.manualTitleEdited
                deleted[key]=row
            }
        }
        var seen=Set<UUID>()
        let receipts=((durable.importedTransfers ?? [])+(importedTransfers ?? [])).filter{seen.insert($0).inserted}
        return Self(history:active.values.sorted{$0.date==$1.date ? $0.id<$1.id : $0.date>$1.date},
                    trash:deleted.values.sorted{$0.deletedAt==$1.deletedAt ? $0.id.uuidString<$1.id.uuidString : $0.deletedAt>$1.deletedAt},
                    importedTransfers:receipts.isEmpty ? nil : Array(receipts.suffix(512)))
    }
    mutating func importTransfer(_ transfer:HistoryTransfer,sharing:Bool=true) {
        guard !(importedTransfers ?? []).contains(transfer.id) else { return }
        let item=transfer.transcript
        // A delayed/replayed handoff must not resurrect a transcript deliberately deleted after it was retrieved.
        if !trash.contains(where:{$0.transcript.id==item.id && $0.deletedAt>=item.date}) { insert(resolved(item,sharing:sharing)) }
        importedTransfers=Array(((importedTransfers ?? [])+[transfer.id]).suffix(512))
    }
}
enum HistoryRepository {
    static func read(_ path:URL) throws -> HistoryArchive {
        guard FileManager.default.fileExists(atPath:path.path) else { return HistoryArchive() }
        return try HistoryArchive.decode(Data(contentsOf:path))
    }
    static func commit(path:URL,base:HistoryArchive,local:HistoryArchive,transfers:[HistoryTransfer]=[],sharing:Bool=true) throws -> HistoryArchive {
        try FileManager.default.createDirectory(at:path.deletingLastPathComponent(),withIntermediateDirectories:true)
        func transaction(_ target:URL) throws -> HistoryArchive {
            let durable=try read(target)
            var next=local.reconciled(from:base,onto:durable,sharing:sharing)
            for transfer in transfers { next.importTransfer(try transfer.validated(),sharing:sharing) }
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
