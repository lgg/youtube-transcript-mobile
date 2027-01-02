import Foundation

enum MainDestination: String, Codable, CaseIterable, Identifiable {
    case guide, transcript, history, settings
    var id: String { rawValue }
    var titleKey: String {
        switch self { case .guide:return "Guide"; case .transcript:return "Transcript"; case .history:return "History"; case .settings:return "Settings" }
    }
    var icon: String {
        switch self { case .guide:return "book"; case .transcript:return "text.bubble"; case .history:return "clock"; case .settings:return "gearshape" }
    }
}

enum MainBarPresentation: Equatable {
    case hidden, nativeLabels, customLabels, customIcons
    var usesNativeTabs: Bool { self == .nativeLabels }
    var showsCustomBar: Bool { self == .customLabels || self == .customIcons }
}

struct MainBarItem: Identifiable, Equatable {
    let destination: MainDestination
    let visibleLabelKey: String?
    let isSelected: Bool
    var id: MainDestination { destination }
    var accessibilityLabelKey: String { destination.titleKey }
}

struct MainNavigationPreferences: Codable, Equatable {
    var order: [MainDestination] = MainDestination.allCases
    var visible: Set<MainDestination> = Set(MainDestination.allCases)
    var showBar = true
    var showLabels = true
    var visibleOrder: [MainDestination] { order.filter { visible.contains($0) } }
    func barPresentation(for destination: MainDestination) -> MainBarPresentation {
        guard showBar else { return .hidden }
        guard showLabels else { return .customIcons }
        return visible.contains(destination) ? .nativeLabels : .customLabels
    }
    func barItems(for destination: MainDestination) -> [MainBarItem] {
        guard showBar else { return [] }
        return visibleOrder.map {
            MainBarItem(destination:$0,visibleLabelKey:showLabels ? $0.titleKey : nil,isSelected:$0 == destination)
        }
    }
    mutating func normalize() {
        var seen=Set<MainDestination>()
        order=(order+MainDestination.allCases).filter { seen.insert($0).inserted }
        if visible.count<2 { visible=Set(order.prefix(2)) }
    }
    mutating func setVisible(_ destination:MainDestination,_ value:Bool) {
        if value { visible.insert(destination) }
        else if visible.count>2 { visible.remove(destination) }
    }
    mutating func move(_ destination:MainDestination,by offset:Int) {
        guard let i=order.firstIndex(of:destination),order.indices.contains(i+offset) else { return }
        order.swapAt(i,i+offset)
    }
    mutating func reorder(from offsets:IndexSet,to destination:Int) {
        guard offsets.allSatisfy({order.indices.contains($0)}),(0...order.count).contains(destination) else { return }
        let moved=offsets.map { order[$0] }
        let target=destination-offsets.filter { $0<destination }.count
        var remaining=order.enumerated().filter{!offsets.contains($0.offset)}.map(\.element)
        guard (0...remaining.count).contains(target) else { return }
        remaining.insert(contentsOf:moved,at:target); order=remaining
    }
    func fallbacks(from current:MainDestination) -> [MainDestination] {
        [.transcript,.history,.settings].filter { $0 != current && (!showBar || !visible.contains($0)) }
    }
    static func decode(_ data:Data?) -> Self {
        guard let data,var value=try? JSONDecoder().decode(Self.self,from:data) else { return Self() }
        value.normalize(); return value
    }
}

enum SettingsTab: String, CaseIterable, Identifiable {
    case general, appearance, features, providers
    var id:String { rawValue }
    var titleKey:String {
        switch self { case .general:return "General"; case .appearance:return "Appearance"; case .features:return "Features"; case .providers:return "Providers" }
    }
}
enum SettingsGroup: String, CaseIterable, Identifiable {
    case language, guide, retention, about, theme, navigation, clipboard, automation, profile, providerMode, chain, availableProviders, customProviders
    var id:String { rawValue }
    var tab:SettingsTab {
        switch self {
        case .language,.guide,.retention,.about:return .general
        case .theme,.navigation:return .appearance
        case .clipboard,.automation:return .features
        case .profile,.providerMode,.chain,.availableProviders,.customProviders:return .providers
        }
    }
    var titleKey:String {
        switch self {
        case .language:return "Language"; case .guide:return "Guide"; case .retention:return "History"
        case .about:return "About"; case .theme:return "Theme"; case .navigation:return "Navigation"
        case .clipboard:return "Quick access"; case .automation:return "Automation"; case .profile:return "Preset"
        case .providerMode:return "Providers"; case .chain:return "Active chain"; case .availableProviders:return "Available providers"; case .customProviders:return "Custom providers"
        }
    }
    var keys:[String] {
        let terms:[String]
        switch self {
        case .language:terms=["System","English","Русский","Language locale localization"]
        case .guide:terms=["Open guide","Instructions setup installation"]
        case .retention:terms=["Automatically empty Trash","7 days","30 days","90 days","Never","History trash retention","Share manual video titles across providers","Apply manual title edits to entries for the same video across providers"]
        case .about:terms=["Version","Star Project on GitHub","Privacy","About license"]
        case .theme:terms=["System","Light","Dark","Theme colors"]
        case .navigation:terms=["Show tab bar","Show tab labels","Reset navigation","Guide","Transcript","History","Settings","Reorder hide tabs"]
        case .clipboard:terms=["Automatically paste YouTube links","Automatically get transcript after pasting","New clipboard links replace the current link. When automatic retrieval is enabled, the detected link is sent to your configured providers after you allow paste","Clipboard paste copy auto fetch"]
        case .automation:terms=["Allow native Shortcuts actions","Automatically process deep links","Automatically process shared links","Allow automatic result copy","Allow trusted result callbacks","Allow system Shortcuts callbacks","Completion shortcut name (optional)","Trusted callback URLs","Return transcript results to Shortcuts or other trusted apps via callback URLs","Shortcuts Siri Share automation callbacks"]
        case .profile:terms=["Fallback profile","New profile","Rename profile","Delete profile","Apply recommended chain"]
        case .providerMode:terms=["Sequential fallback","Timeout per provider","Single-provider timeout"]
        case .chain:terms=["Providers are tried in order. Use Edit to drag and reorder","Manage API key","Move up","Move down","Remove provider"]
        case .availableProviders:terms=["API key required","API key saved","Self-hosted","Experimental","Add provider","Manage API key"]
        case .customProviders:terms=["Add custom provider","Custom provider","Endpoint","API key","Authorization"]
        }
        return [titleKey,tab.titleKey]+terms
    }
}

struct SettingsSearchIndex {
    private let terms:[SettingsGroup:[String]]
    init(locales:[String]=["en"],translate:(String,String)->String={key,_ in key}) {
        terms=Dictionary(uniqueKeysWithValues:SettingsGroup.allCases.map { group in
            (group,Array(Set(locales.flatMap { language in group.keys.map { Self.normalize(translate($0,language)) } })).filter{!$0.isEmpty})
        })
    }
    static func eligibleLocales(available:[String],preferred:[String],active:String) -> [String] {
        let supported=available.filter{$0.lowercased() != "base"}
        func resolve(_ candidate:String) -> String? {
            let tag=candidate.replacingOccurrences(of:"_",with:"-").lowercased()
            if let exact=supported.first(where:{$0.replacingOccurrences(of:"_",with:"-").lowercased()==tag}) { return exact }
            let requested=Locale(identifier:candidate)
            guard let language=requested.languageCode else { return nil }
            let matches=supported.filter { Locale(identifier:$0).languageCode==language }
            if let script=requested.scriptCode {
                if let exactScript=matches.first(where:{Locale(identifier:$0).scriptCode==script}) { return exactScript }
                return matches.first(where:{Locale(identifier:$0).scriptCode==nil && Locale(identifier:$0).regionCode==nil})
            }
            if let region=requested.regionCode,let sameRegion=matches.first(where:{Locale(identifier:$0).regionCode==region}) { return sameRegion }
            return matches.first(where:{Locale(identifier:$0).scriptCode==nil && Locale(identifier:$0).regionCode==nil}) ?? matches.first
        }
        var seen=Set<String>()
        let result=(preferred+[active]).compactMap(resolve).filter { seen.insert($0).inserted }
        return result.isEmpty ? [resolve(active) ?? supported.first ?? "en"] : result
    }
    static func normalize(_ text:String) -> String {
        text.folding(options:[.caseInsensitive,.diacriticInsensitive,.widthInsensitive],locale:Locale(identifier:"en_US_POSIX"))
            .lowercased().split(whereSeparator:\.isWhitespace).joined(separator:" ")
    }
    private static func close(_ a:String,_ b:String) -> Bool {
        let x=Array(a),y=Array(b)
        let limit=x.count>=8 ? 2 : 1
        guard x.count>=4,abs(x.count-y.count)<=limit,y.count<=128 else { return false }
        var row=Array(0...y.count)
        for (i,c) in x.enumerated() {
            var next=[i+1]
            for (j,d) in y.enumerated() {
                next.append(min(next[j]+1,row[j+1]+1,row[j]+(c==d ? 0 : 1)))
            }
            row=next
        }
        return row[y.count]<=limit
    }
    func results(query:String,preferred:SettingsTab) -> [SettingsGroup] {
        let q=Self.normalize(String(query.prefix(128)))
        guard !q.isEmpty else { return SettingsGroup.allCases.filter{$0.tab==preferred} }
        let tokens=q.split(separator:" ").map(String.init)
        return SettingsGroup.allCases.enumerated().compactMap { index,group -> (SettingsGroup,Int,Int)? in
            let values=terms[group] ?? []
            let words=values.flatMap{$0.split(separator:" ").map(String.init)}
            var score=0
            if values.contains(q) { score=0 }
            else if values.contains(where:{$0.hasPrefix(q)}) { score=1 }
            else if values.contains(where:{$0.contains(q)}) { score=2 }
            else {
                for token in tokens {
                    if words.contains(where:{$0.contains(token)}) { score+=3 }
                    else if words.contains(where:{Self.close(token,$0)}) { score+=5 }
                    else { return nil }
                }
            }
            return (group,score+(group.tab==preferred ? 0 : 100),index)
        }.sorted { ($0.1,$0.2)<($1.1,$1.2) }.map{$0.0}
    }
}
