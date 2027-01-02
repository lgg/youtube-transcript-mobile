import Foundation

/// Canonical editable provider selection. Preserve the existing UserDefaults keys and profile schema.
struct ProviderSelectionState: Equatable {
    private(set) var selected: Provider = .free
    private(set) var chain = true
    private(set) var profiles: [FallbackProfile]
    private(set) var activeProfile: UUID?
    private(set) var order = Provider.recommended
    private(set) var timeout = 30.0

    init() {
        let p=FallbackProfile(name:"",order:Provider.recommended)
        profiles=[p]; activeProfile=p.id
    }

    init(store: UserDefaults, catalog: [Provider]) {
        self.init()
        if let p=store.string(forKey:"provider").flatMap(Provider.init(rawValue:)), catalog.contains(p) { selected=p }
        if store.object(forKey:"chain") != nil { chain=store.bool(forKey:"chain") }
        if let a=store.stringArray(forKey:"order") {
            let candidates=a.compactMap(Provider.init(rawValue:)).filter{catalog.contains($0)}
            if !candidates.isEmpty { order=Array(candidates.prefix(10)) }
        }
        let savedTimeout=store.double(forKey:"timeout")
        if savedTimeout>=10 { timeout=min(90,savedTimeout) }
        let legacy=FallbackProfile(name:"",order:order,timeout:timeout).normalized(catalog:catalog)
        if let raw=store.data(forKey:"fallbackProfiles"), let values=try? JSONDecoder().decode([FallbackProfile].self,from:raw), !values.isEmpty {
            profiles=Array(values.prefix(20)).map{$0.normalized(catalog:catalog)}
        } else { profiles=[legacy] }
        let chosen=store.string(forKey:"activeProfile").flatMap(UUID.init(uuidString:))
        let p=profiles.first{$0.id==chosen} ?? profiles[0]
        activeProfile=p.id; order=p.order; timeout=p.timeout
    }

    func persist(to store:UserDefaults) {
        if let data=try? JSONEncoder().encode(profiles) { store.set(data,forKey:"fallbackProfiles") }
        store.set(activeProfile?.uuidString,forKey:"activeProfile")
        store.set(selected.rawValue,forKey:"provider")
        store.set(chain,forKey:"chain")
        store.set(order.map(\.rawValue),forKey:"order")
        store.set(timeout,forKey:"timeout")
    }

    @discardableResult mutating func selectProvider(_ provider:Provider,catalog:[Provider]) -> Bool {
        guard catalog.contains(provider),chain || selected != provider else { return false }
        chain=false; selected=provider
        return true
    }

    mutating func selectHistoryProvider(_ provider:Provider,catalog:[Provider]) {
        if catalog.contains(provider) { selected=provider }
    }

    @discardableResult mutating func setMode(_ enabled:Bool) -> Bool {
        guard chain != enabled else { return false }
        chain=enabled; return true
    }

    @discardableResult mutating func selectProfile(_ id:UUID,enableFallback:Bool=false) -> Bool {
        guard let p=profiles.first(where:{$0.id==id}) else { return false }
        let nextMode=enableFallback || chain
        guard activeProfile != id || chain != nextMode || order != p.order || timeout != p.timeout else { return false }
        activeProfile=id; order=p.order; timeout=p.timeout; chain=nextMode
        return true
    }

    @discardableResult mutating func replaceOrder(_ values:[Provider],catalog:[Provider]) -> Bool {
        guard !values.isEmpty,values.count<=10,Set(values).count==values.count,values.allSatisfy({catalog.contains($0)}),values != order else { return false }
        order=values; syncActiveProfile(); return true
    }

    @discardableResult mutating func setTimeout(_ value:Double) -> Bool {
        guard value.isFinite,(10...90).contains(value),value != timeout else { return false }
        timeout=value; syncActiveProfile(); return true
    }

    @discardableResult mutating func addProfile(_ name:String,order values:[Provider]?=nil) -> Bool {
        let title=String(name.trimmingCharacters(in:.whitespacesAndNewlines).prefix(60))
        guard !title.isEmpty,profiles.count<20,!profiles.contains(where:{$0.name.caseInsensitiveCompare(title) == .orderedSame}) else { return false }
        let p=FallbackProfile(name:title,order:values ?? order,timeout:values==nil ? timeout : 30)
        profiles.append(p)
        selectProfile(p.id)
        return true
    }

    @discardableResult mutating func renameProfile(_ name:String) -> Bool {
        let title=String(name.trimmingCharacters(in:.whitespacesAndNewlines).prefix(60))
        guard let i=profiles.firstIndex(where:{$0.id==activeProfile}),!title.isEmpty,
              !profiles.contains(where:{$0.id != activeProfile && $0.name.caseInsensitiveCompare(title) == .orderedSame}) else { return false }
        profiles[i].name=title
        return true
    }

    @discardableResult mutating func deleteActiveProfile() -> Bool {
        guard profiles.count>1 else { return false }
        profiles.removeAll{$0.id==activeProfile}
        return selectProfile(profiles[0].id)
    }

    /// Return whether the foreground selection needs cancellation/invalidation.
    @discardableResult mutating func deleteProvider(_ provider:Provider,catalog:[Provider]) -> Bool {
        let affectsResult=selected==provider || order.contains(provider)
        if selected==provider { selected = .free }
        profiles=profiles.map{$0.normalized(catalog:catalog)}
        if let p=profiles.first(where:{$0.id==activeProfile}) {
            order=p.order; timeout=p.timeout
        } else {
            order=order.filter{catalog.contains($0)}
            if order.isEmpty { order=Provider.recommended }
        }
        return affectsResult
    }

    private mutating func syncActiveProfile() {
        if let index=profiles.firstIndex(where:{$0.id==activeProfile}) {
            profiles[index].order=order
            profiles[index].timeout=timeout
        }
    }
}
