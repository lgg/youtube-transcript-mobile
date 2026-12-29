import Foundation

/// A new tap/reset invalidates previous expiry even if its cancelled task is already resuming.
struct CopyFeedbackState<Target: Equatable>: Equatable {
    private(set) var generation: UInt64 = 0
    private(set) var target: Target?
    @discardableResult mutating func record(_ target: Target, succeeded: Bool) -> UInt64 {
        generation &+= 1
        self.target=succeeded ? target : nil
        return generation
    }
    mutating func expire(_ token: UInt64) {
        if token==generation { target=nil }
    }
    mutating func reset() { generation &+= 1; target=nil }
}

/// Do not associate a copied checkmark with replacement content sharing a history ID.
struct TranscriptCopyTarget: Equatable {
    let id: String
    let date: Date
    let timed: Bool
    let text: String
    init(_ transcript: Transcript,timed: Bool,text: String) {
        id=transcript.id; date=transcript.date; self.timed=timed; self.text=text
    }
}
