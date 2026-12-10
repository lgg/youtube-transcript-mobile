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
    var provider by mutableStateOf(storage.provider); private set
    var theme by mutableStateOf(storage.theme); private set
    var autoPaste by mutableStateOf(storage.autoPaste); private set
    var history by mutableStateOf<List<Transcript>>(emptyList()); private set
    var result by mutableStateOf<Transcript?>(null); private set
    var failure by mutableStateOf<Failure?>(null); private set
    var historyError by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var entryVersion by mutableIntStateOf(0); private set
    var keyStatuses by mutableStateOf<Map<Provider, KeyStatus>>(emptyMap()); private set
    var storedKeys by mutableStateOf<Map<Provider, Boolean>>(emptyMap()); private set
    var exportStatus by mutableStateOf(ExportStatus.IDLE); private set
    private var pendingExport: String? = null
    private var job: Job? = null
    private var titleJob: Job? = null
    private val writes = Mutex()

    init {
        viewModelScope.launch {
            customIcon = withContext(Dispatchers.IO) { branding.load() }
            if (brandIcon == BrandIcon.CUSTOM && customIcon == null) {
                brandIcon = BrandIcon.DARK
                storage.brandIcon = BrandIcon.DARK
            }
            val loaded = withContext(Dispatchers.IO) { storage.history() }
            history = boundedHistory(loaded.getOrDefault(emptyList()))
            historyError = loaded.isFailure
            storedKeys = Provider.entries.filter { it.requiresKey }.associateWith(storage::hasKey)
            val restored = state.get<String>("resultId")
            val restoredProvider = state.get<String>("resultProvider")
            result = history.firstOrNull {
                it.id == restored && it.id == Video.parse(input) &&
                    it.provider.name == restoredProvider && it.provider == provider
            }
            ready = true
            result?.let(::enrichTitle)
        }
    }

    private fun updateTranscriptResult(value: Transcript?) {
        result = value
        state["resultId"] = value?.id
        state["resultProvider"] = value?.provider?.name
    }

    private fun persistHistory() {
        val snapshot = history
        viewModelScope.launch {
            withContext(NonCancellable) {
                writes.withLock {
                    historyError = !withContext(Dispatchers.IO) { storage.saveHistory(snapshot) }
                }
            }
        }
    }

    fun retryHistory() {
        if (ready) persistHistory()
    }

    fun newEntry() { entryVersion++ }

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
        if (brandingBusy || (value == BrandIcon.CUSTOM && customIcon == null)) return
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
        if (brandingBusy) return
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
        viewModelScope.launch(Dispatchers.IO) { runCatching { branding.refreshEntries() } }
    }
    fun selectAutoPaste(value: Boolean) { autoPaste = value; storage.autoPaste = value }

    fun cancel() {
        job?.cancel()
        titleJob?.cancel()
        job = null
        busy = false
    }

    fun open(item: Transcript) {
        cancel()
        provider = item.provider
        storage.provider = provider
        input = Video.url(item.id)
        state["input"] = input
        updateTranscriptResult(item)
        failure = null
        enrichTitle(item)
    }

    private fun enrichTitle(item: Transcript) {
        if (normalizedVideoTitle(item.title,item.id) != null) return
        titleJob?.cancel()
        titleJob = viewModelScope.launch {
            val title = client.title(item.id) ?: return@launch
            val updated = item.copy(title=title)
            if (result?.id == item.id && result?.provider == item.provider && result?.created == item.created) updateTranscriptResult(updated)
            if (history.any { it.id == item.id && it.provider == item.provider && it.created == item.created }) {
                history = boundedHistory(history.map { if(it.id == item.id && it.provider == item.provider && it.created == item.created) updated else it })
                persistHistory()
            }
        }
    }

    fun get(refresh: Boolean = false) {
        if (busy || !ready || keyStatuses[provider] == KeyStatus.SAVING) return
        val id = Video.parse(input) ?: run { failure = Failure.INVALID; return }
        val selected = provider
        failure = null
        if (!refresh) {
            history.firstOrNull { it.id == id && it.provider == selected }?.let {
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
                val key = withContext(Dispatchers.IO) { storage.key(selected) }
                val item = client.get(selected, id, key)
                updateTranscriptResult(item)
                history = boundedHistory(listOf(item) + history.filterNot {
                    it.id == id && it.provider == selected
                })
                persistHistory()
                enrichTitle(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranscriptException) {
                failure = e.reason
            } catch (_: Exception) {
                failure = Failure.NETWORK
            } finally {
                if (isActive) busy = false
            }
        }
    }

    fun delete(item: Transcript? = null) {
        if (!ready) return
        if (item == null || (busy && item.id == Video.parse(input) && item.provider == provider)) cancel()
        history = if (item == null) emptyList() else history.filterNot {
            it.id == item.id && it.provider == item.provider
        }
        if (item == null || (result?.id == item.id && result?.provider == item.provider)) updateTranscriptResult(null)
        persistHistory()
    }

    fun saveProviderKey(provider: Provider, value: String?) {
        if (!ready || !provider.requiresKey || keyStatuses[provider] == KeyStatus.SAVING) return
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
