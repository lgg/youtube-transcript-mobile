package io.github.lgg.youtubetranscript

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class KeyStatus { IDLE, SAVING, SAVED, REMOVED, ERROR }
enum class ExportStatus { IDLE, SAVING, SAVED, ERROR }

class TranscriptModel(app: Application, private val state: SavedStateHandle) : AndroidViewModel(app) {
    private val storage = Storage(app)
    private val client = AutomationRuntime.client
    private val branding = Branding(app)
    var displayTitle by mutableStateOf(storage.displayTitle); private set
    var brandIcon by mutableStateOf(storage.brandIcon); private set
    var customIcon by mutableStateOf<android.graphics.Bitmap?>(null); private set
    var brandingBusy by mutableStateOf(false); private set
    var brandingMessage by mutableStateOf<Int?>(null); private set
    var input by mutableStateOf(state.get<String>("input").orEmpty()); private set
    var customProviders by mutableStateOf(storage.customProviders); private set
    val catalog: List<Provider> get() = orderedProviders + customProviders.map { it.provider }
    val providerGroups: List<List<Provider>> get() = providerPriorityGroups + listOf(customProviders.map { it.provider })
    fun customConfig(p: Provider): CustomProvider? = customProviders.firstOrNull { it.provider == p }
    var provider by mutableStateOf(storage.provider, neverEqualPolicy()); private set
    var chainEnabled by mutableStateOf(storage.chainEnabled); private set
    var chainProfiles by mutableStateOf(storage.chainProfiles, neverEqualPolicy()); private set
    val activeChain: ChainProfile get() = chainProfiles.active
    val chain: List<Provider> get() = activeChain.enabledProviders
    val chainTimeoutSeconds: Int get() = activeChain.timeoutSeconds
    var singleProviderTimeout by mutableIntStateOf(storage.singleProviderTimeout); private set
    fun selectSingleProviderTimeout(value:Int) { if(ready && !busy && validChainTimeout(value)) {storage.singleProviderTimeout=value;singleProviderTimeout=value} }
    var attemptStartedMs by mutableStateOf(0L); private set
    private fun updateProfiles(value: ChainProfiles): Boolean {
        if (!ready || busy || !value.isValid()) return false
        if (value==chainProfiles) return true
        cancel()
        chainProfiles=value
        storage.chainProfiles=value
        // The current transcript belongs to its actual provider, not the next profile.
        // Keep it available for explicit Refresh under the newly selected chain.
        failure=null
        return true
    }
    fun selectChainTimeout(value: Int) {
        if (validChainTimeout(value)) updateProfiles(chainProfiles.replace(activeChain.copy(timeoutSeconds=value)))
    }
    fun selectChainProfile(id: String) { updateProfiles(chainProfiles.select(id)) }
    fun useRecommendedChain(label: String) {
        updateProfiles(chainProfiles.withRecommendedProfile(label,java.util.UUID.randomUUID().toString()))
    }
    fun addChainProfile(name: String): Boolean {
        val cleaned=cleanChainName(name)
        if(cleaned.isBlank() || chainProfiles.items.size>=MAX_CHAIN_PROFILES ||
            chainProfiles.items.any { it.name.equals(cleaned,ignoreCase=true) }) return false
        val profile=activeChain.copy(id=java.util.UUID.randomUUID().toString(),name=cleaned)
        return updateProfiles(ChainProfiles(profile.id,chainProfiles.items+profile))
    }
    fun renameChainProfile(name: String): Boolean {
        val cleaned=cleanChainName(name)
        if(cleaned.isBlank() || chainProfiles.items.any { it.id!=activeChain.id && it.name.equals(cleaned,ignoreCase=true) }) return false
        return updateProfiles(chainProfiles.replace(activeChain.copy(name=cleaned)))
    }
    fun removeChainProfile() { updateProfiles(chainProfiles.remove(activeChain.id)) }
    fun setChainEntries(value: List<ChainEntry>) {
        updateProfiles(chainProfiles.replace(activeChain.copy(entries=value.toList())))
    }
    var attempt by mutableStateOf<Pair<Int, Provider>?>(null); private set
    var attemptTotal by mutableIntStateOf(0); private set
    var attemptFailures by mutableStateOf<List<Pair<Provider, Failure>>>(emptyList()); private set
    fun selectChainMode(value: Boolean) {
        if (!ready || busy || chainEnabled == value) return
        cancel()
        // Persist the exact selected profile with the mode in one preference edit.
        // An implicit default must not change under an already enabled chain on upgrade.
        storage.saveChainMode(value,chainProfiles)
        chainEnabled = value
        failure = null
    }
    fun chainAvailable(value: Provider) = !value.requiresKey || (storedKeys[value] == true && keyStatuses[value] != KeyStatus.SAVING)
    internal var navigation by mutableStateOf(storage.navigation); private set
    internal fun selectNavigation(value: NavigationPreferences) { navigation=value; storage.navigation=value }
    internal var manualDraft by mutableStateOf(state.get<Boolean>("manualDraft") == true); private set
    fun editInputValue(value: String) { applyInputValue(value,manual=true) }
    private fun updateManualDraft(value:Boolean) { if(manualDraft!=value) {manualDraft=value;state["manualDraft"]=value} }
    private fun clearManualDraft() { updateManualDraft(false) }
    var theme by mutableStateOf(storage.theme); private set
    var autoPaste by mutableStateOf(storage.autoPaste); private set
    var autoFetch by mutableStateOf(storage.autoFetch); private set
    var automationLinks by mutableStateOf(storage.automationLinks); private set
    var automationShares by mutableStateOf(storage.automationShares); private set
    var automationCopy by mutableStateOf(storage.automationCopy); private set
    var automationCallbacks by mutableStateOf(storage.automationCallbacks); private set
    var automationPlugins by mutableStateOf(storage.automationPlugins); private set
    fun selectAutomationPlugins(value: Boolean) { storage.automationPlugins=value; automationPlugins=value }
    fun revokePlugins() { storage.revokePlugins() }
    var automationBackground by mutableStateOf(storage.automationBackground); private set
    var automationToken by mutableStateOf(storage.automationToken); private set
    fun selectAutomationBackground(value: Boolean) {
        if(value && automationToken.isEmpty()) {
            val generated=runCatching { storage.rotateAutomationToken() }.getOrNull() ?: return
            automationToken=generated
        }
        storage.automationBackground=value; automationBackground=value
    }
    fun rotateAutomationToken() { runCatching { storage.rotateAutomationToken() }.onSuccess { automationToken=it } }
    var trustedCallbacks by mutableStateOf(storage.trustedCallbacks); private set
    internal var completion by mutableStateOf<AutomationCompletion?>(null); private set
    private var pendingAutomation: AutomationRequest? = null
    private var activeAutomation: AutomationRequest? = null
    private var startWhenReady = false
    private var pendingFromShare=false
    private fun cancelPendingAutomation(fromShare: Boolean) {
        if(pendingFromShare==fromShare && (pendingAutomation!=null || activeAutomation!=null)) cancel()
    }

    fun selectAutomationLinks(value: Boolean) { automationLinks=value; storage.automationLinks=value; if(!value) cancelPendingAutomation(false) }
    fun selectAutomationShares(value: Boolean) { automationShares=value; storage.automationShares=value; if(!value) cancelPendingAutomation(true) }
    fun selectAutomationCopy(value: Boolean) { automationCopy=value; storage.automationCopy=value }
    fun selectAutomationCallbacks(value: Boolean) { automationCallbacks=value; storage.automationCallbacks=value }
    fun updateTrustedCallbacks(value: String) { trustedCallbacks=value.take(8192); storage.trustedCallbacks=trustedCallbacks }
    internal fun takeCompletion(): AutomationCompletion? = completion.also { completion=null }
    internal var manualCopyResult by mutableStateOf<String?>(null); private set
    internal fun takeManualCopyResult(): String? = manualCopyResult.also { manualCopyResult=null }
    private fun queueManualCopy(item: Transcript) { if(automationCopy) manualCopyResult=item.plain }

    var trashRetention by mutableIntStateOf(storage.trashRetention); private set
    var history by mutableStateOf<List<Transcript>>(emptyList()); private set
    var shareManualTitles by mutableStateOf(storage.shareManualTitles); private set
    fun selectShareManualTitles(value:Boolean) {
        if(storage.shareManualTitles!=value) {
            storage.shareManualTitles=value
            AutomationRuntime.notifyHistoryChanged()
        }
        shareManualTitles=value
    }
    var trash by mutableStateOf<List<DeletedTranscript>>(emptyList()); private set
    var result by mutableStateOf<Transcript?>(null); private set
    var failure by mutableStateOf<Failure?>(null); private set
    var historyError by mutableStateOf(false); private set
    var historyReadFailed by mutableStateOf(false); private set
    var historyRetrying by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var entryVersion by mutableIntStateOf(state.get<Int>("entryVersion") ?: 0); private set
    var keyStatuses by mutableStateOf<Map<Provider, KeyStatus>>(emptyMap()); private set
    var storedKeys by mutableStateOf<Map<Provider, Boolean>>(emptyMap()); private set
    var exportStatus by mutableStateOf(ExportStatus.IDLE); private set
    private var pendingExport: String? = null
    private var job: Job? = null
    private val titleJobs = mutableMapOf<Triple<String,Provider,Long>,Job>()
    private val writes = Mutex()
    private var queuedSnapshot = HistoryArchive()
    private val pendingChanges = mutableListOf<ArchiveChange>()

    private fun captureChange(edit:TitleEdit?=null) {
        val snapshot=HistoryArchive(history,trash)
        if(snapshot!=queuedSnapshot || edit!=null) {
            pendingChanges.add(ArchiveChange(queuedSnapshot,snapshot,edit))
            queuedSnapshot=snapshot
        }
    }
    private val brandingWrites = Mutex()

    init {
        viewModelScope.launch {
            customIcon = withContext(Dispatchers.IO) { branding.load() }
            if (brandIcon == BrandIcon.CUSTOM && customIcon == null) {
                brandIcon = BrandIcon.DARK
                storage.brandIcon = BrandIcon.DARK
            }
            val loaded = withContext(Dispatchers.IO) { storage.archive() }
            val durableArchive = loaded.getOrDefault(HistoryArchive())
            queuedSnapshot = durableArchive
            history = mergeHistory(emptyList(),durableArchive.history)
            trash = durableArchive.trash
            historyReadFailed = loaded.isFailure
            historyError = loaded.isFailure
            storedKeys = catalog.associateWith(storage::hasKey)
            val restored = state.get<String>("resultId")
            val restoredProvider = state.get<String>("resultProvider")
            result = history.firstOrNull {
                it.id == restored && it.id == Video.parse(input) &&
                    it.provider.name == restoredProvider
            }
            ready = true
            importExternalHistory()
            expireTrash()
            result?.let(::enrichTitle)
            if(startWhenReady) { startWhenReady=false; get() }
            AutomationRuntime.historyRevision.collect { if(ready) importExternalHistory() }
        }
    }

    private suspend fun importExternalHistory() {
        writes.withLock {
            if(historyReadFailed) return@withLock
            reconcileHistoryLocked()
        }
    }

    private suspend fun reconcileHistoryLocked() {
        captureChange()
        val batch=pendingChanges.toList()
        val saved = withContext(Dispatchers.IO) { storage.reconcileArchive(batch) }
        historyError = saved.isFailure
        saved.getOrNull()?.let { durable ->
            // Preserve changes made during IO and replay them over the actual stored state.
            repeat(batch.size) { pendingChanges.removeAt(0) }
            val remaining=pendingChanges.fold(durable) { archive,change -> change.apply(archive,storage.shareManualTitles) }
            queuedSnapshot = remaining
            shareManualTitles = storage.shareManualTitles
            history = remaining.history
            trash = remaining.trash
            result?.let { visible -> history.firstOrNull { it.id==visible.id && it.provider==visible.provider && it.created==visible.created }?.let(::updateTranscriptResult) }
        }
    }

    fun refreshHistory() {
        if(ready) viewModelScope.launch {
            importExternalHistory()
            val recovered=mergeHistory(history,emptyList())
            if(recovered!=history) { history=recovered; persistHistory() }
        }
    }

    private fun updateTranscriptResult(value: Transcript?) {
        result = value
        state["resultId"] = value?.id
        state["resultProvider"] = value?.provider?.name
    }

    private fun persistHistory(edit:TitleEdit?=null) {
        captureChange(edit)
        // Never replace an unreadable on-disk history with an empty/session-only snapshot.
        if (historyReadFailed) { historyError = true; return }
        viewModelScope.launch(start=CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    if (!historyReadFailed) reconcileHistoryLocked()
                }
            }
        }
    }

    fun retryHistory() {
        if (!ready || historyRetrying) return
        if (!historyReadFailed) { persistHistory(); return }
        historyRetrying = true
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { storage.archive() }
                if (loaded.isSuccess) {
                    val saved=loaded.getOrThrow()
                    pendingChanges.clear(); queuedSnapshot=saved
                    history=mergeHistory((history+saved.history).sortedByDescending { it.created },emptyList())
                    trash=(trash+saved.trash).distinctBy { it.id }
                    historyReadFailed = false
                    expireTrash()
                    persistHistory()
                    importExternalHistory()
                }
            } finally { historyRetrying = false }
        }
    }

    fun newEntry() { entryVersion++; state["entryVersion"] = entryVersion }

    fun acceptShared(value: String) {
        val id = Video.parse(value)
        if (id == null) {
            setInputValue("")
            cancel()
            updateTranscriptResult(null)
            failure = Failure.INVALID
        } else {
            setInputValue(Video.url(id))
            failure = null
        }
    }

    internal fun acceptAutomation(request: AutomationRequest, fromShare: Boolean) {
        // A second external request must not replace an in-flight job or its result.
        if (busy || completion != null || startWhenReady) return
        val enabled=if(fromShare) automationShares else automationLinks
        cancel()
        setInputValue(Video.url(request.video))
        updateTranscriptResult(null)
        failure=null
        if(!enabled) return
        val allowed=trustedCallbacks.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
        val safe=request.copy(
            copy=automationCopy && (request.copy ?: true),
            success=request.success?.takeIf { automationCallbacks && it in allowed },
            error=request.error?.takeIf { automationCallbacks && it in allowed },
            cancel=request.cancel?.takeIf { automationCallbacks && it in allowed }
        )
        // Never silently execute a request that explicitly asked for an untrusted callback.
        if(request.hasCallbacks && listOf(request.success,request.error,request.cancel)!=listOf(safe.success,safe.error,safe.cancel)) {
            failure=Failure.INVALID
            return
        }
        pendingFromShare=fromShare
        pendingAutomation=safe
        if(request.auto != false) {
            if(ready) get() else startWhenReady=true
        }
    }

    fun setInputValue(value: String) = applyInputValue(value,manual=false)
    private fun applyInputValue(value:String,manual:Boolean) {
        val bounded = value.take(32768)
        updateManualDraft(manual && bounded.isNotBlank())
        if (bounded == input) return
        cancel()
        input = bounded
        state["input"] = Video.parse(input)?.let(Video::url).orEmpty()
        updateTranscriptResult(null)
        failure = null
    }

    fun selectProvider(value: Provider) {
        if (provider == value) return
        cancel()
        provider = value
        storage.provider = value
        // Keep the displayed transcript until Refresh succeeds with the new provider.
        failure = null
    }

    fun selectTheme(value: String) { theme = value; storage.theme = value }
    fun selectTitle(value: String) {
        displayTitle = cleanTitle(value)
        storage.displayTitle = displayTitle
        refreshBranding()
    }

    fun selectIcon(value: BrandIcon) {
        if (!ready || brandingBusy || (value == BrandIcon.CUSTOM && customIcon == null)) return
        val previous = brandIcon
        brandIcon = value
        storage.brandIcon = value
        if (runCatching { branding.applyLauncher(value) }.isFailure) {
            brandIcon = previous
            storage.brandIcon = previous
            brandingMessage = R.string.icon_error
            return
        }
        refreshBranding()
    }

    fun importIcon(uri: Uri) {
        if (!ready || brandingBusy) return
        brandingBusy = true
        viewModelScope.launch {
            try {
                customIcon = withContext(Dispatchers.IO) { branding.importImage(uri) }
                brandingBusy = false
                selectIcon(BrandIcon.CUSTOM)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                brandingMessage = R.string.icon_error
            } finally { brandingBusy = false }
        }
    }

    fun pinPersonalShortcut() {
        brandingMessage = if (runCatching { branding.pinShortcut(displayTitle,brandIcon,customIcon) }.getOrDefault(false))
            R.string.shortcut_requested else R.string.shortcut_error
    }

    fun clearBrandingMessage() { brandingMessage = null }

    private fun refreshBranding() {
        viewModelScope.launch {
            brandingWrites.withLock {
                val title = displayTitle
                val icon = brandIcon
                val image = customIcon
                withContext(Dispatchers.IO) {
                    try { branding.refreshEntries(title,icon,image) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Launcher state is reported separately by diagnostics. */ }
                }
            }
        }
    }
    fun selectAutoPaste(value: Boolean) { autoPaste = value; storage.autoPaste = value }
    fun selectAutoFetch(value: Boolean) { autoFetch=value; storage.autoFetch=value }
    fun acceptClipboard(id: String) {
        if (!ready || Video.parse(id)!=id) return
        if (Video.parse(input)==id) {clearManualDraft();return}
        setInputValue(Video.url(id))
        if(autoPaste && autoFetch) get()
    }
    fun selectTrashRetention(value: Int) { if(value in trashRetentionChoices) { trashRetention=value; storage.trashRetention=value; expireTrash() } }
    fun expireTrash() {
        if(!ready || historyReadFailed) return
        val next=HistoryArchive(history,trash).expire(trashRetention,System.currentTimeMillis()).trash
        if(next!=trash) { trash=next; persistHistory() }
    }
    fun restoreTrash(id: String) {
        if(!ready || historyReadFailed || historyRetrying) return
        val next=HistoryArchive(history,trash).restore(id)
        history=next.history; trash=next.trash; persistHistory()
    }
    fun removeTrash(id: String? = null) {
        if(!ready || historyReadFailed || historyRetrying) return
        trash=if(id==null) emptyList() else trash.filterNot { it.id==id }
        persistHistory()
    }

    fun cancel() {
        activeAutomation?.let { completion=AutomationCompletion(it,AutomationStatus.CANCEL) }
        activeAutomation=null
        pendingAutomation=null
        startWhenReady=false
        job?.cancel()
        job = null
        busy = false
        attempt = null
        attemptFailures = emptyList()
    }

    fun open(item: Transcript) {
        val saved = history.firstOrNull { it.id == item.id && it.provider == item.provider } ?: return
        val current=if(normalizedVideoTitle(saved.title,saved.id)==null)
            saved.copy(title=knownVideoTitle(history,saved.id).orEmpty(),titleNeedsLookup=true) else saved
        if(current!=saved) { history=history.map { if(it==saved) current else it }; persistHistory() }
        clearManualDraft()
        cancel()
        provider = catalog.firstOrNull { it == current.provider } ?: Provider.TUBE
        storage.provider = provider
        input = Video.url(current.id)
        state["input"] = input
        updateTranscriptResult(current)
        failure = null
        enrichTitle(current)
    }

    fun editTitle(item:Transcript,value:String?) {
        if(value!=null && value.isBlank()) return
        captureChange()
        val archive=HistoryArchive(history,trash)
        val now=System.currentTimeMillis()
        val edit=TitleEdit(item,value,storage.shareManualTitles,now)
        val next=edit.apply(archive)
        history=next.history; trash=next.trash
        result?.takeIf { it.id==item.id && (edit.sharing || it.provider==item.provider) }?.let { visible ->
            updateTranscriptResult(history.firstOrNull { it.id==visible.id && it.provider==visible.provider && it.created==visible.created }
                ?: visible.copy(manualTitle=value?.trim()?.take(500),manualTitleEdited=if(value==null) null else now))
        }
        persistHistory(edit)
    }

    private fun enrichTitle(item: Transcript) {
        if (!item.titleNeedsLookup && normalizedVideoTitle(item.title,item.id)!=null) return
        val key=Triple(item.id,item.provider,item.created)
        if(titleJobs.containsKey(key)) return
        titleJobs[key]=viewModelScope.launch {
            try {
                val title=client.title(item.id) ?: return@launch
                fun same(t:Transcript)=t.id==item.id && t.provider==item.provider && t.created==item.created
                val updated=history.map { if(same(it)) it.copy(title=title,titleNeedsLookup=false) else it }
                val deleted=trash.map { if(same(it.transcript)) it.copy(transcript=it.transcript.copy(title=title,titleNeedsLookup=false)) else it }
                result?.takeIf(::same)?.let { updateTranscriptResult(it.copy(title=title,titleNeedsLookup=false)) }
                if(updated!=history || deleted!=trash) { history=updated; trash=deleted; persistHistory() }
            } finally { titleJobs.remove(key) }
        }
    }

    fun get(refresh: Boolean = false) {
        if (busy || !ready || completion!=null || (!chainEnabled && keyStatuses[provider] == KeyStatus.SAVING)) return
        val request=pendingAutomation
        pendingAutomation=null
        val id = Video.parse(input) ?: run { failure = Failure.INVALID; return }
        clearManualDraft()
        val selection=try {
            resolveFetchSelection(request,provider,chainEnabled,chainProfiles,catalog,singleProviderTimeout)
        } catch (_: IllegalArgumentException) {
            failure=Failure.INVALID
            request?.let { completion=AutomationCompletion(it,AutomationStatus.ERROR,"invalid_selection") }
            return
        }
        if(!refresh && !selection.sequential && request==null) {
            val selected=selection.sources.single()
            history.firstOrNull { it.id==id && it.provider==selected && !selected.isCustom }?.let {
                updateTranscriptResult(it); queueManualCopy(it); enrichTitle(it); return
            }
        }
        failure=null
        attemptFailures=emptyList()
        busy=true
        activeAutomation=request
        if(!refresh) updateTranscriptResult(null)
        job=viewModelScope.launch {
            try {
                attemptTotal=selection.sources.size
                val execute: suspend () -> Transcript = {
                    fetchTranscript(
                        id, selection, client, history, refresh,
                        keyAvailable=::chainAvailable,
                        key={ source -> withContext(Dispatchers.IO) { storage.key(source) } },
                        custom=::customConfig,
                        onAttempt={ index,source -> attemptStartedMs=android.os.SystemClock.elapsedRealtime(); attempt=index+1 to source },
                        onFailure={ source,reason -> attemptFailures=attemptFailures+(source to reason) },
                        accepts={ item -> request?.accepts(item) ?: true }
                    )
                }
                val fetched=if(request?.timeout!=null) {
                    withTimeoutOrNull(request.timeout*1000L) { execute() } ?: throw TranscriptException(Failure.TIMEOUT)
                } else execute()
                ensureActive()
                val existing=history.firstOrNull { it.id==fetched.id && it.provider==fetched.provider }
                val item=if(existing!=null && existing.created>=fetched.created) existing
                    else HistoryArchive(history,trash).retrieved(fetched,storage.shareManualTitles)
                updateTranscriptResult(item)
                if(request?.saveHistory!=false) {
                    history=listOf(item)+history.filterNot { it.id==id && it.provider==item.provider }
                    persistHistory()
                }
                enrichTitle(item)
                attemptFailures=emptyList()
                if(request!=null) completion=AutomationCompletion(request,AutomationStatus.SUCCESS,request.render(item))
                else queueManualCopy(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranscriptException) {
                ensureActive()
                failure=e.reason
                if(request!=null) completion=AutomationCompletion(request,AutomationStatus.ERROR,e.reason.name.lowercase(java.util.Locale.ROOT))
            } catch (_: Exception) {
                ensureActive()
                failure=Failure.NETWORK
                if(request!=null) completion=AutomationCompletion(request,AutomationStatus.ERROR,"network")
            } finally {
                if(isActive) { activeAutomation=null; busy=false; attempt=null }
            }
        }
    }

    fun delete(item: Transcript? = null) {
        if (!ready || historyRetrying || historyReadFailed) return
        if (item == null || (busy && item.id == Video.parse(input) && (chainEnabled || item.provider == provider))) cancel()
        val next=HistoryArchive(history,trash).moveToTrash(item,System.currentTimeMillis())
        history=next.history; trash=next.trash
        if (item == null || (result?.id == item.id && result?.provider == item.provider)) updateTranscriptResult(null)
        persistHistory()
    }

    fun saveProviderKey(provider: Provider, value: String?) {
        if (!ready || (!provider.requiresKey && !provider.isCustom) || keyStatuses[provider] == KeyStatus.SAVING) return
        val key = value?.trim()
        if (key != null && !validApiKey(key)) {
            keyStatuses = keyStatuses + (provider to KeyStatus.ERROR)
            return
        }
        keyStatuses = keyStatuses + (provider to KeyStatus.SAVING)
        viewModelScope.launch {
            val ok = withContext(NonCancellable + Dispatchers.IO) { storage.saveKey(provider, key.orEmpty()) }
            storedKeys = storedKeys + (provider to storage.hasKey(provider))
            keyStatuses = keyStatuses + (provider to when {
                !ok -> KeyStatus.ERROR
                key == null -> KeyStatus.REMOVED
                else -> KeyStatus.SAVED
            })
        }
    }

    suspend fun testCustom(profile: CustomProvider, video: String, token: String): Transcript {
        val id = Video.parse(video) ?: throw TranscriptException(Failure.INVALID)
        val key = token.ifEmpty { if(profile.authHeader.isNotEmpty()) withContext(Dispatchers.IO) { storage.key(profile.provider) } else "" }
        return ProviderClient().get(profile.provider,id,key,(if(chainEnabled) chainTimeoutSeconds else singleProviderTimeout).toLong(),profile)
    }

    suspend fun saveCustom(profile: CustomProvider, token: String): Boolean = withContext(NonCancellable) {
        if(!ready || busy || keyStatuses[profile.provider]==KeyStatus.SAVING || (customConfig(profile.provider)==null && customProviders.size>=30)) return@withContext false
        val p=profile.provider
        val key=token.ifEmpty { if(profile.authHeader.isNotEmpty()) withContext(Dispatchers.IO) { storage.key(p) } else "" }
        if(runCatching { profile.request("dQw4w9WgXcQ",key) }.isFailure) return@withContext false
        if(token.isNotEmpty() && profile.authHeader.isNotEmpty() && !withContext(Dispatchers.IO) { storage.saveKey(p,token) }) return@withContext false
        val updated = customProviders.filterNot { it.id == profile.id } + profile
        customProviders=updated
        storage.customProviders=updated
        // Refresh labels and auth flags without changing stable persisted identities.
        val next=chainProfiles.copy(items=chainProfiles.items.map { chain ->
            chain.copy(entries=chain.entries.map { if(it.provider==p) it.copy(provider=p) else it })
        })
        chainProfiles=next
        storage.chainProfiles=next
        if(provider==p) provider=p
        storedKeys=storedKeys+(p to storage.hasKey(p))
        updateTranscriptResult(null)
        failure=null
        true
    }

    suspend fun deleteCustom(profile: CustomProvider): Boolean = withContext(NonCancellable) {
        if(!ready || busy || keyStatuses[profile.provider]==KeyStatus.SAVING) return@withContext false
        val p=profile.provider
        if(!withContext(Dispatchers.IO) { storage.saveKey(p,"") }) return@withContext false
        storedKeys=storedKeys-p
        keyStatuses=keyStatuses-p
        val next=chainProfiles.copy(items=chainProfiles.items.map { chain ->
            val entries=chain.entries.filterNot { it.provider==p }
            chain.copy(entries=if(entries.none { it.enabled }) listOf(ChainEntry(Provider.FREE)) else entries)
        })
        chainProfiles=next
        storage.chainProfiles=next
        customProviders=customProviders.filterNot { it.id==profile.id }
        storage.customProviders=customProviders
        if(provider==p) { provider=Provider.FREE; storage.provider=provider }
        // Explicit provider deletion removes its key; removing a chain entry does not.
        updateTranscriptResult(null)
        failure=null
        true
    }

    fun beginExport(item: Transcript, timed: Boolean): Boolean {
        if (pendingExport != null || state.get<String>("exportId") != null || exportStatus == ExportStatus.SAVING) return false
        pendingExport = if (timed) item.usableTimedText() ?: return false else item.plain
        state["exportId"] = item.id
        state["exportProvider"] = item.provider.name
        state["exportCreated"] = item.created
        state["exportTimed"] = timed
        return true
    }

    fun finishExport(uri: Uri?) {
        val id = state.get<String>("exportId")
        val source = state.get<String>("exportProvider")
        val created = state.get<Long>("exportCreated")
        val timed = state.get<Boolean>("exportTimed") == true
        val snapshot = pendingExport
        pendingExport = null
        state.remove<String>("exportId")
        state.remove<String>("exportProvider")
        state.remove<Long>("exportCreated")
        state.remove<Boolean>("exportTimed")
        if (uri == null) return
        exportStatus = ExportStatus.SAVING
        viewModelScope.launch {
            val saved = try {
                withContext(NonCancellable + Dispatchers.IO) {
                    val text = snapshot ?: storage.history().getOrNull()?.firstOrNull {
                        it.id == id && it.provider.name == source && it.created == created
                    }?.let { if (timed) it.usableTimedText() else it.plain }
                    text != null && (getApplication<Application>().contentResolver
                        .openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(text)
                            true
                        } ?: false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            exportStatus = if (saved) ExportStatus.SAVED else ExportStatus.ERROR
        }
    }

    fun resetExportStatus() { exportStatus = ExportStatus.IDLE }
}
