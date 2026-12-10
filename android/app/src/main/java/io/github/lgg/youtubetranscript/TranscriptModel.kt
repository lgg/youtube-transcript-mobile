package io.github.lgg.youtubetranscript

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TranscriptModel(app: Application): AndroidViewModel(app) {
    val storage = Storage(app)
    private val client = ProviderClient()
    var input by mutableStateOf(""); private set
    var provider by mutableStateOf(storage.provider); private set
    var theme by mutableStateOf(storage.theme); private set
    var autoPaste by mutableStateOf(storage.autoPaste); private set
    var history by mutableStateOf<List<Transcript>>(emptyList()); private set
    var result by mutableStateOf<Transcript?>(null); private set
    var failure by mutableStateOf<Failure?>(null); private set
    var historyError by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    internal var pendingExport: String? = null
    private var job: Job? = null
    private val writes = Mutex()
    var ready by mutableStateOf(false); private set
    var entryVersion by mutableIntStateOf(0); private set
    fun newEntry() { entryVersion++ }
    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { storage.history() }
            history = boundedHistory(loaded.getOrDefault(emptyList()))
            historyError = loaded.isFailure
            ready = true
        }
    }
    private fun persistHistory() {
        val snapshot = history
        viewModelScope.launch {
            writes.withLock { historyError = !withContext(Dispatchers.IO) { storage.saveHistory(snapshot) } }
        }
    }
    fun setInputValue(value: String) {
        if(value == input) return
        cancel(); input = value.take(32768); result = null; failure = null
    }
    fun selectProvider(value: Provider) {
        if(provider == value) return
        cancel(); provider = value; storage.provider = value; result = null; failure = null
    }
    fun selectTheme(value: String) { theme = value; storage.theme = value }
    fun selectAutoPaste(value: Boolean) { autoPaste = value; storage.autoPaste = value }
    fun cancel() { job?.cancel(); job = null; busy = false }
    fun open(item: Transcript) {
        cancel(); provider = item.provider; storage.provider = provider; input = Video.url(item.id); result = item; failure = null
    }
    fun get(refresh: Boolean = false) {
        if(busy || !ready) return
        val id = Video.parse(input) ?: run { failure = Failure.INVALID; return }
        val selected = provider
        failure = null
        if(!refresh) history.firstOrNull { it.id == id && it.provider == selected }?.let { result = it; return }
        busy = true
        if (!refresh) result = null
        job = viewModelScope.launch {
            try {
                val key = withContext(Dispatchers.IO) { storage.key(selected) }
                val item = client.get(selected,id,key)
                result = item
                history = boundedHistory(listOf(item) + history.filterNot { it.id == id && it.provider == selected })
                persistHistory()
            } catch(e: CancellationException) { throw e }
            catch(e: TranscriptException) { failure = e.reason }
            catch(e: Exception) { failure = Failure.NETWORK }
            finally { if(isActive) busy = false }
        }
    }
    fun delete(item: Transcript? = null) {
        if (!ready) return
        if (item == null) cancel()
        history = if(item == null) emptyList() else history.filterNot { it.id == item.id && it.provider == item.provider }
        if (item == null || (result?.id == item.id && result?.provider == item.provider)) result = null
        persistHistory()
    }
}
