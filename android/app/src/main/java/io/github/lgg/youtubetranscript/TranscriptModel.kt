package io.github.lgg.youtubetranscript

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class KeyStatus { IDLE, SAVING, SAVED, REMOVED, ERROR }
enum class ExportStatus { IDLE, SAVING, SAVED, ERROR }

class TranscriptModel(app: Application, private val state: SavedStateHandle) : AndroidViewModel(app) {
    private val storage = Storage(app)
    private val client = ProviderClient()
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
    var attemptStartedMs by mutableStateOf(0L); private set
    private fun updateProfiles(value: ChainProfiles): Boolean {
        if (!ready || busy || !value.isValid()) return false
        if (value==chainProfiles) return true
        cancel()
        chainProfiles=value
        storage.chainProfiles=value
        if(chainEnabled) updateTranscriptResult(null)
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
        updateTranscriptResult(null); failure = null
    }
    fun chainAvailable(value: Provider) = !value.requiresKey || (storedKeys[value] == true && keyStatuses[value] != KeyStatus.SAVING)
    var theme by mutableStateOf(storage.theme); private set
    var autoPaste by mutableStateOf(storage.autoPaste); private set
    var autoFetch by mutableStateOf(storage.autoFetch); private set
    var trashRetention by mutableIntStateOf(storage.trashRetention); private set
    var history by mutableStateOf<List<Transcript>>(emptyList()); private set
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
    private var titleJob: Job? = null
    private val writes = Mutex()
    private val brandingWrites = Mutex()

    init {
        viewModelScope.launch {
            customIcon = withContext(Dispatchers.IO) { branding.load() }
            if (brandIcon == BrandIcon.CUSTOM && customIcon == null) {
                brandIcon = BrandIcon.DARK
                storage.brandIcon = BrandIcon.DARK
            }
            val loaded = withContext(Dispatchers.IO) { storage.archive() }
            history = loaded.getOrDefault(HistoryArchive()).history
            trash = loaded.getOrDefault(HistoryArchive()).trash
            historyReadFailed = loaded.isFailure
            historyError = loaded.isFailure
            storedKeys = catalog.associateWith(storage::hasKey)
            val restored = state.get<String>("resultId")
            val restoredProvider = state.get<String>("resultProvider")
            result = history.firstOrNull {
                it.id == restored && it.id == Video.parse(input) &&
                    it.provider.name == restoredProvider && (it.provider == provider || (chainEnabled && it.provider in chain))
            }
            ready = true
            expireTrash()
            result?.let(::enrichTitle)
        }
    }

    private fun updateTranscriptResult(value: Transcript?) {
        result = value
        state["resultId"] = value?.id
        state["resultProvider"] = value?.provider?.name
    }

    private fun persistHistory() {
        // Never replace an unreadable on-disk history with an empty/session-only snapshot.
        if (historyReadFailed) { historyError = true; return }
        viewModelScope.launch {
            withContext(NonCancellable) {
                writes.withLock {
                    if (!historyReadFailed) {
                        val snapshot = HistoryArchive(history,trash)
                        historyError = !withContext(Dispatchers.IO) { storage.saveArchive(snapshot) }
                    }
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
                    history=(history+saved.history).distinctBy { it.id to it.provider }.sortedByDescending { it.created }
                    trash=(trash+saved.trash).distinctBy { it.id }
                    historyReadFailed = false
                    expireTrash()
                    persistHistory()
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

    fun setInputValue(value: String) {
        val bounded = value.take(32768)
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
        updateTranscriptResult(null)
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
        if (!ready || Video.parse(id)!=id || Video.parse(input)==id) return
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
        job?.cancel()
        titleJob?.cancel()
        job = null
        busy = false
        attempt = null
        attemptFailures = emptyList()
    }

    fun open(item: Transcript) {
        val current = history.firstOrNull { it.id == item.id && it.provider == item.provider } ?: return
        cancel()
        provider = catalog.firstOrNull { it == current.provider } ?: Provider.TUBE
        storage.provider = provider
        input = Video.url(current.id)
        state["input"] = input
        updateTranscriptResult(current)
        failure = null
        enrichTitle(current)
    }

    private fun enrichTitle(item: Transcript) {
        titleJob?.cancel()
        titleJob = viewModelScope.launch {
            val title = normalizedVideoTitle(item.title,item.id)
                ?: knownVideoTitle(history,item.id)
                ?: client.title(item.id) ?: return@launch
            val current = result
            if (current != null && current.id == item.id && normalizedVideoTitle(current.title,current.id) == null)
                updateTranscriptResult(current.copy(title=title))
            val updated = applyKnownTitle(history,item.id,title)
            if (updated != history) {
                history = updated
                persistHistory()
            }
        }
    }

    fun get(refresh: Boolean = false) {
        if (busy || !ready || (!chainEnabled && keyStatuses[provider] == KeyStatus.SAVING)) return
        val id = Video.parse(input) ?: run { failure = Failure.INVALID; return }
        val selected = provider
        val sequential = chainEnabled
        val sources = if (sequential) activeChain.enabledProviders else listOf(selected)
        val timeout = chainTimeoutSeconds.toLong()
        failure = null
        attemptFailures = emptyList()
        if (!refresh && !sequential) {
            history.firstOrNull { it.id == id && it.provider == selected && !selected.isCustom }?.let {
                updateTranscriptResult(it)
                enrichTitle(it)
                return
            }
        }
        titleJob?.cancel()
        busy = true
        if (!refresh) updateTranscriptResult(null)
        job = viewModelScope.launch {
            try {
                attemptTotal = sources.size
                val fetched = if (sequential) {
                    firstSuccessful(sources, onAttempt = { index, source -> attemptStartedMs = android.os.SystemClock.elapsedRealtime(); attempt = index + 1 to source },
                        onFailure = { source, reason -> attemptFailures = attemptFailures + (source to reason) }) { source ->
                        // Cache is considered only when this source's turn is reached.
                        val cached = if (!refresh) history.firstOrNull { it.id == id && it.provider == source && !source.isCustom } else null
                        if (cached != null) cached else {
                            if (!chainAvailable(source)) throw TranscriptException(Failure.KEY)
                            val key = if (source.requiresKey) withContext(Dispatchers.IO) { storage.key(source) } else ""
                            client.get(source,id,key,timeout,customConfig(source))
                        }
                    } ?: throw TranscriptException(Failure.EXHAUSTED)
                } else {
                    val key = if (selected.requiresKey) withContext(Dispatchers.IO) { storage.key(selected) } else ""
                    client.get(selected,id,key,custom=customConfig(selected))
                }
                ensureActive()
                attemptFailures = emptyList()
                val item = if (normalizedVideoTitle(fetched.title,id) == null) fetched.copy(title=knownVideoTitle(history,id).orEmpty()) else fetched
                updateTranscriptResult(item)
                history = listOf(item) + history.filterNot {
                    it.id == id && it.provider == item.provider
                }
                persistHistory()
                enrichTitle(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranscriptException) {
                ensureActive()
                failure = e.reason
            } catch (_: Exception) {
                ensureActive()
                failure = Failure.NETWORK
            } finally {
                if (isActive) { busy = false; attempt = null }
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
        return ProviderClient().get(profile.provider,id,key,chainTimeoutSeconds.toLong(),profile)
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
        pendingExport = if (timed) item.timed ?: return false else item.plain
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
                    }?.let { if (timed) it.timed else it.plain }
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
