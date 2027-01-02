package io.github.lgg.youtubetranscript

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal object AutomationRuntime {
    val client by lazy { ProviderClient() }
    val fetchLock=Mutex()
    val historyRevision=MutableStateFlow(0L)
    fun notifyHistoryChanged() { historyRevision.update { it+1 } }
}

internal data class AutomationCompletion(val request: AutomationRequest,val status: AutomationStatus,val payload: String="")
internal data class FetchSelection(val sources: List<Provider>,val sequential: Boolean,val perProviderTimeout: Long)

internal fun resolveFetchSelection(request: AutomationRequest?,selected: Provider,chainEnabled: Boolean,profiles: ChainProfiles,catalog: List<Provider>,singleTimeout:Int=90): FetchSelection {
    require(validChainTimeout(singleTimeout))
    request?.provider?.let { name ->
        val matches=catalog.filter { it.name==name || it.label==name }
        require(matches.size==1)
        return FetchSelection(matches, false,singleTimeout.toLong())
    }
    val profile=request?.profile?.let { name ->
        val matches=profiles.items.filter { it.id==name || it.name==name }
        require(matches.size==1)
        matches.single()
    } ?: profiles.active
    return if(chainEnabled || request?.profile!=null) FetchSelection(profile.enabledProviders,true,profile.timeoutSeconds.toLong())
        else FetchSelection(listOf(selected),false,singleTimeout.toLong())
}

/** The same provider/cache/fallback execution path serves interactive and automation calls. */
internal suspend fun fetchTranscript(
    id: String, selection: FetchSelection,client: ProviderClient,history: List<Transcript>,refresh: Boolean,
    keyAvailable: (Provider)->Boolean,key: suspend (Provider)->String,custom: (Provider)->CustomProvider?,
    onAttempt: (Int,Provider)->Unit={_,_->},onFailure: (Provider,Failure)->Unit={_,_->},
    accepts: (Transcript)->Boolean={true}
): Transcript = AutomationRuntime.fetchLock.withLock {
    suspend fun attempt(source: Provider): Transcript {
        if(!refresh && !source.isCustom) history.firstOrNull { it.id==id && it.provider==source && accepts(it) }?.let { return it }
        if(source.requiresKey && !keyAvailable(source)) throw TranscriptException(Failure.KEY)
        val item=client.get(source,id,if(source.requiresKey) key(source) else "",selection.perProviderTimeout,custom(source))
        if(!accepts(item)) throw TranscriptException(Failure.MISSING)
        return item
    }
    if(selection.sequential) firstSuccessful(selection.sources,onAttempt,onFailure,::attempt)
        ?: throw TranscriptException(Failure.EXHAUSTED)
    else attempt(selection.sources.single())
}


/** Called only after a channel-specific authorization check. Recheck before writing or returning data. */
internal suspend fun executeBackground(storage: Storage,request: AutomationRequest,authorized: ()->Boolean): Pair<String,Boolean?> {
    if(!authorized()) throw SecurityException("unauthorized")
    val config=withContext(Dispatchers.IO) { storage.customProviders }
    val selection=resolveFetchSelection(request,storage.provider,storage.chainEnabled,storage.chainProfiles,
        orderedProviders+config.map { it.provider },storage.singleProviderTimeout)
    val cache=withContext(Dispatchers.IO) {
        mergeHistory(storage.pendingExternal().getOrDefault(emptyList()),storage.history().getOrDefault(emptyList()))
    }
    val item=withTimeoutOrNull((request.timeout ?: 90)*1000L) {
        fetchTranscript(request.video,selection,AutomationRuntime.client,cache,false,
            keyAvailable=storage::hasKey,key={ withContext(Dispatchers.IO) { storage.key(it) } },
            custom={ p -> config.firstOrNull { it.provider==p } },accepts=request::accepts)
    } ?: throw TranscriptException(Failure.TIMEOUT)
    val archive=withContext(Dispatchers.IO) { storage.archive().getOrDefault(HistoryArchive()) }
    val resolved=archive.history.firstOrNull { it.id==item.id && it.provider==item.provider && it.created>=item.created }
        ?: archive.retrieved(item,storage.shareManualTitles)
    val output=request.render(resolved)
    currentCoroutineContext().ensureActive()
    if(!authorized()) throw SecurityException("unauthorized")
    val saved=if(request.saveHistory!=false) withContext(Dispatchers.IO) { storage.appendExternal(item) } else null
    if(saved==true) AutomationRuntime.notifyHistoryChanged()
    return output to saved
}
