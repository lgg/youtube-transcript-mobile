import Foundation

enum TranscriptWorkChannel: String, Codable { case manual, link, share }

struct TranscriptWork: Codable, Equatable, Identifiable {
    var id=UUID()
    let video:String
    let selection:FetchSelection
    let custom:[CustomProvider]
    let request:AutomationRequest?
    let channel:TranscriptWorkChannel
    var created=Date()
    var saveHistory:Bool { request?.saveHistory != false }
    var isValid:Bool {
        Video.parse(video)==video && !selection.sources.isEmpty && selection.sources.count<=10 &&
        Set(selection.sources).count==selection.sources.count && selection.perProviderTimeout.isFinite &&
        (1...90).contains(selection.perProviderTimeout) && custom.count<=30 &&
        (request == nil || (request?.video==video && request?.url() != nil)) &&
        ((channel == .manual) == (request == nil))
    }
}
struct FailedTranscriptWork: Codable, Equatable, Identifiable {
    let work:TranscriptWork
    let message:String
    var id:UUID { work.id }
}
struct DeferredTranscriptCompletion: Codable, Equatable, Identifiable {
    var id=UUID()
    let event:AutomationCompletion
}

/// Model-only ledger: separate the selected foreground request from independently running jobs.
struct TranscriptWorkLedger: Codable, Equatable {
    static let maximumPending=16
    static let maximumRunning=3
    var pending:[TranscriptWork]=[]
    var foreground:UUID?
    var failed:[FailedTranscriptWork]=[]
    var deferred:[DeferredTranscriptCompletion]=[]
    var current:TranscriptWork? { pending.first{$0.id==foreground} }
    mutating func enqueue(_ work:TranscriptWork,foreground:Bool) -> Bool {
        guard work.isValid,pending.count<Self.maximumPending,!pending.contains(where:{$0.id==work.id}) else { return false }
        if work.request?.hasCallbacks==true && deferred.count+pending.filter({$0.request?.hasCallbacks==true}).count>=Self.maximumPending { return false }
        pending.append(work)
        if foreground { self.foreground=work.id }
        return true
    }
    mutating func detachForeground() { foreground=nil }
    @discardableResult mutating func remove(_ id:UUID) -> Bool {
        let visible=foreground==id
        if visible { foreground=nil }
        pending.removeAll{$0.id==id}
        return visible
    }
    func runnable(executing:Set<UUID>,limit:Int=Self.maximumRunning) -> [TranscriptWork] {
        let capacity=max(0,limit-executing.count)
        let queued=pending.filter{!executing.contains($0.id)}
        let preferred=queued.filter{$0.id==foreground}
        return Array((preferred+queued.filter{$0.id != foreground}).prefix(capacity))
    }
    /// Prune work that is no longer authorized before allocating the available slots.
    /// The caller cancels its tasks before launching the returned runnable work.
    func schedule(executing:Set<UUID>,limit:Int=Self.maximumRunning,allows:(TranscriptWork)->Bool)
        -> (rejected:[UUID],runnable:[TranscriptWork]) {
        let rejected=pending.filter{!allows($0)}.map(\.id)
        let rejectedIDs=Set(rejected)
        var permitted=self
        permitted.pending.removeAll{rejectedIDs.contains($0.id)}
        return (rejected,permitted.runnable(executing:executing.subtracting(rejectedIDs),limit:limit))
    }
    mutating func recordFailure(_ work:TranscriptWork,message:String) {
        guard work.saveHistory else { return }
        failed.removeAll{$0.id==work.id}
        failed.append(FailedTranscriptWork(work:work,message:String(message.prefix(500))))
        failed=Array(failed.suffix(Self.maximumPending))
    }
    mutating func deferCompletion(_ event:AutomationCompletion) {
        guard event.request.hasCallbacks else { return }
        deferred.append(DeferredTranscriptCompletion(event:event))
        // Never silently evict an undelivered callback.
    }
    func persistent() -> Self {
        var copy=self
        copy.pending=copy.pending.filter(\.saveHistory)
        if !copy.pending.contains(where:{$0.id==copy.foreground}) { copy.foreground=nil }
        copy.failed=copy.failed.filter{$0.work.saveHistory}
        copy.deferred=copy.deferred.filter{$0.event.request.saveHistory != false}
        return copy
    }
    mutating func normalize() {
        var ids=Set<UUID>()
        pending=Array(pending.filter{$0.isValid && $0.saveHistory && ids.insert($0.id).inserted}.prefix(Self.maximumPending))
        if current == nil { foreground=nil }
        failed=Array(failed.filter{$0.work.isValid && $0.work.saveHistory}.suffix(Self.maximumPending))
        deferred=deferred.filter{$0.event.request.saveHistory != false && $0.event.request.url() != nil && $0.event.payload.utf8.count<=8_000_000}
    }
}
