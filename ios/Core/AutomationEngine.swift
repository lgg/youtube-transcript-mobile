import Foundation

struct AutomationCompletion: Codable, Equatable {
    let request: AutomationRequest
    let status: AutomationStatus
    var payload: String = ""
}

enum AutomationExecutionError: LocalizedError {
    case disabled, busy, timeout
    var errorDescription: String? {
        switch self {
        case .disabled: return "Automation is disabled in Settings."
        case .busy: return "Another transcript request is in progress."
        case .timeout: return "Automation request timed out."
        }
    }
}

func automationErrorCode(_ error: Error) -> String {
    if error is CancellationError { return "cancelled" }
    if let e=error as? AutomationExecutionError {
        switch e { case .disabled: return "disabled"; case .busy: return "busy"; case .timeout: return "timeout" }
    }
    if let e=error as? TranscriptError {
        switch e {
        case .invalid: return "invalid"
        case .malformed: return "response"
        case .missingKey: return "key"
        case .http(let code): return "http_\(code)"
        case .tooLarge: return "too_large"
        case .exhausted: return "exhausted"
        }
    }
    return "network"
}

struct FetchSelection: Codable, Equatable {
    let sources: [Provider]
    let perProviderTimeout: Double
    static func resolve(_ request: AutomationRequest?,selected: Provider,chain: Bool,order: [Provider],
                        timeout: Double,profiles: [FallbackProfile],catalog: [Provider],custom: [CustomProvider]) throws -> Self {
        if let name=request?.provider {
            let matches=catalog.filter { p in p.rawValue==name || custom.first{$0.provider==p}?.name==name }
            guard matches.count==1 else { throw TranscriptError.invalid }
            return Self(sources:matches,perProviderTimeout:90)
        }
        if let name=request?.profile {
            let matches=profiles.filter {$0.id.uuidString.caseInsensitiveCompare(name) == .orderedSame || $0.name==name}
            guard matches.count==1 else { throw TranscriptError.invalid }
            let p=matches[0]
            return Self(sources:p.order,perProviderTimeout:p.timeout)
        }
        return chain ? Self(sources:Array(order.prefix(10)),perProviderTimeout:timeout) : Self(sources:[selected],perProviderTimeout:90)
    }
}

/// One awaited provider at a time; cancellation and an exhausted global budget
/// must never fall through into another network attempt.
@MainActor func fetchTranscript(id: String,selection: FetchSelection,custom: [CustomProvider],totalTimeout: Int?,
                                key: (Provider)->String,onAttempt: (Provider)->Void,accepts: (Transcript)->Bool={_ in true}) async throws -> Transcript {
    guard !selection.sources.isEmpty, selection.sources.count<=10,
          Set(selection.sources).count==selection.sources.count,
          selection.perProviderTimeout.isFinite, (1...90).contains(selection.perProviderTimeout) else { throw TranscriptError.invalid }
    let clock=ContinuousClock()
    let deadline=totalTimeout.map { clock.now.advanced(by:.seconds($0)) }
    func remaining() throws -> Double {
        guard let deadline else { return selection.perProviderTimeout }
        let delta=clock.now.duration(to:deadline).components
        let seconds=Double(delta.seconds)+Double(delta.attoseconds)/1e18
        guard seconds>0 else { throw AutomationExecutionError.timeout }
        return min(seconds,selection.perProviderTimeout)
    }
    var last: Error=TranscriptError.exhausted
    for p in selection.sources {
        try Task.checkCancellation()
        let limit=try remaining()
        onAttempt(p)
        do {
            let result=try await Client.fetch(p,id:id,key:key(p),timeout:limit,custom:custom.first{$0.provider==p})
            try Task.checkCancellation()
            _=try remaining()
            guard accepts(result) else { throw TranscriptError.malformed }
            return result
        } catch {
            try Task.checkCancellation()
            _=try remaining()
            last=error
        }
    }
    throw last
}
