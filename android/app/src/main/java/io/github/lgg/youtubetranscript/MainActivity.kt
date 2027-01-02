package io.github.lgg.youtubetranscript

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity: AppCompatActivity() {
    private val model: TranscriptModel by viewModels()
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val observation = ClipboardObservation()
    private var mainVisible = false
    private var resumed by androidx.compose.runtime.mutableStateOf(false)
    private var windowFocused by androidx.compose.runtime.mutableStateOf(false)
    private var suppressNextObservation = false
    private var copying = false
    private var clipboardJob: kotlinx.coroutines.Job? = null
    private var deferredClipboardCheck=false
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener { if(!copying) scheduleClipboard() }
    private var preparingShare = false
    private val saveTranscript = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        model.finishExport(uri)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState?.containsKey("clipTimestamp")==true) observation.last=ClipRevision(savedInstanceState.getLong("clipTimestamp"),savedInstanceState.getString("clipId"))
        enableEdgeToEdge()
        if(savedInstanceState == null) handle(intent)
        setContent {
            LaunchedEffect(model.ready,model.autoPaste) { if(model.ready) scheduleClipboard() }
            LaunchedEffect(model.busy,model.completion) {
                if(!model.busy && model.completion==null && deferredClipboardCheck) scheduleClipboard()
            }
            LaunchedEffect(model.completion,resumed,windowFocused,model.automationCopy) {
                val event=model.completion
                val needsClipboard=event!=null && event.status==AutomationStatus.SUCCESS && event.request.copy==true && model.automationCopy
                if(!resumed) return@LaunchedEffect
                // Allow foreground clipboard access to become available, without blocking callbacks
                // indefinitely in multi-window mode. A denied read never confirms a clipboard result.
                if(needsClipboard && !windowFocused) delay(500L)
                deliverCompletion()
            }
            LaunchedEffect(model.manualCopyResult,resumed,windowFocused,model.automationCopy) {
                if(!resumed || model.manualCopyResult==null) return@LaunchedEffect
                if(model.automationCopy && !windowFocused) delay(500L)
                model.takeManualCopyResult()?.let { if(model.automationCopy) copyAutomatically(it) }
            }
            TranscriptApp(model,::paste,::copy,::export,::share,::mainVisibilityChanged,::clearInput,::suppressClipboard)
        }
        lifecycleScope.launch(Dispatchers.IO) { pruneSharedFiles() }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while(true) { model.expireTrash(); delay(60_000) } } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }
    private fun handle(intent: Intent) {
        if(intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_VIEW) {
            model.newEntry()
            if(intent.action==Intent.ACTION_VIEW && intent.dataString=="youtubetranscript://launch") { suggest(); return }
            suppressClipboard()
            val request=if(intent.action==Intent.ACTION_VIEW) AutomationRequest.parse(intent.dataString.orEmpty())
                else Video.parse(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())?.let { AutomationRequest(it) }
            if(request!=null) model.acceptAutomation(request,intent.action==Intent.ACTION_SEND)
            else if(!model.busy) model.acceptShared("")
        } else if(intent.action==ACTION_OPEN_TRANSCRIPT) {
            model.newEntry()
            suggest()
        }
    }
    private fun deliverCompletion() {
        val event=model.takeCompletion() ?: return
        val request=event.request
        val destination=when(event.status) {
            AutomationStatus.SUCCESS -> request.success
            AutomationStatus.ERROR -> request.error
            AutomationStatus.CANCEL -> request.cancel
        }
        val copied=event.status==AutomationStatus.SUCCESS && request.copy==true && model.automationCopy && copyAutomatically(event.payload)
        if(destination==null || !model.automationCallbacks || destination !in model.trustedCallbacks.lineSequence().map(String::trim).toSet()) {
            if(request.returnFocus==true && event.status==AutomationStatus.SUCCESS && copied && destination==null) finish()
            return
        }
        val callback=request.callbackUrl(event.status,event.payload) ?: if(copied) request.callbackUrl(event.status,clipboard=true) else null
        if(callback==null) {
            Toast.makeText(this,R.string.automation_callback_too_large,Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(callback)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: Exception) {
            Toast.makeText(this,R.string.automation_callback_failed,Toast.LENGTH_LONG).show()
        }
    }
    override fun onResume() {
        super.onResume()
        resumed=true
        windowFocused=hasWindowFocus()
        clipboard.addPrimaryClipChangedListener(clipboardListener)
        model.refreshHistory()
        model.expireTrash()
        scheduleClipboard()
    }
    override fun onPause() {
        resumed=false
        windowFocused=false
        clipboardJob?.cancel()
        suppressNextObservation=false
        clipboard.removePrimaryClipChangedListener(clipboardListener)
        super.onPause()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        observation.last?.let { outState.putString("clipId",it.video); outState.putLong("clipTimestamp",it.timestamp) }
    }
    private fun mainVisibilityChanged(visible: Boolean) {
        mainVisible=visible
        if(visible) scheduleClipboard() else clipboardJob?.cancel()
    }
    private fun suppressClipboard() {
        if(!model.autoPaste) { suppressNextObservation=false; return }
        if(hasWindowFocus()) {
            val current=readClipboard()
            if(current!=null) { observation.suppress(current); suppressNextObservation=false }
            else suppressNextObservation=true
        } else suppressNextObservation=true
    }
    private fun clearInput() {
        suppressClipboard()
        model.setInputValue("")
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        windowFocused=hasFocus
        if(hasFocus) scheduleClipboard() else clipboardJob?.cancel()
    }
    private fun scheduleClipboard() {
        clipboardJob?.cancel()
        if(!resumed || !mainVisible || !model.autoPaste) return
        clipboardJob=lifecycleScope.launch {
            // Some Android/MIUI windows report focus before clipboard access is granted.
            // Only retry an unavailable read on this foreground event; never poll in background.
            for (wait in listOf(0L,120L,300L)) {
                if(wait>0) delay(wait)
                if(suggest()) break
            }
        }
    }
    private fun suggest(): Boolean {
        if(!resumed || !mainVisible || !model.ready || !hasWindowFocus() || !model.autoPaste || copying) return true
        if(model.busy || model.completion!=null) {deferredClipboardCheck=true;return true}
        deferredClipboardCheck=false
        // Description timestamps can be stale on warm resume. Deduplicate the full revision.
        val clip=readClipboard() ?: return false
        if(suppressNextObservation) {
            observation.suppress(clip); suppressNextObservation=false; return true
        }
        observation.observe(clip,model.input,model.manualDraft)?.let(model::acceptClipboard)
        return true
    }
    private fun readClipboard(): ClipRevision? = runCatching {
        val clip=clipboard.primaryClip ?: return null
        ClipRevision(clip.description.timestamp,if(clip.itemCount==0) null else Video.parse(clip.getItemAt(0).text?.toString().orEmpty()))
    }.getOrNull()
    private fun paste() {
        val revision=readClipboard()
        if(revision!=null) observation.suppress(revision)
        suppressNextObservation=false
        val id=revision?.video
        if(id!=null) model.acceptClipboard(id) else Toast.makeText(this,R.string.no_clip,Toast.LENGTH_SHORT).show()
    }
    private fun export(item: Transcript, timed: Boolean) {
        if (!model.beginExport(item, timed)) return
        val name = transcriptFileName(item.id,timed,item.displayTitle)
        try {
            saveTranscript.launch(name)
        } catch (_: Exception) {
            model.finishExport(null)
            Toast.makeText(this, R.string.export_error, Toast.LENGTH_SHORT).show()
        }
    }
    private fun pruneSharedFiles() {
        val root = File(cacheDir, "transcript-share")
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        root.listFiles()?.filter { it.isDirectory && it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
    }

    private fun share(item: Transcript, timed: Boolean) {
        if (preparingShare) return
        val text = if (timed) item.usableTimedText() ?: return else item.plain
        preparingShare = true
        lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    pruneSharedFiles()
                    val directory = File(cacheDir, "transcript-share/" + UUID.randomUUID())
                    check(directory.mkdirs())
                    val file = File(directory, transcriptFileName(item.id,timed,item.displayTitle))
                    file.writeText(text, Charsets.UTF_8)
                    FileProvider.getUriForFile(this@MainActivity, packageName + ".files", file)
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(getString(R.string.result), uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send,getString(R.string.share)))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity,R.string.share_error,Toast.LENGTH_SHORT).show()
            } finally {
                preparingShare = false
            }
        }
    }

    private fun copy(text: String): Boolean {
        // A later explicit action takes precedence over a queued automatic result copy.
        model.takeManualCopyResult()
        return copyToClipboard(text,automatic=false)
    }

    private fun copyAutomatically(text: String): Boolean = copyToClipboard(text,automatic=true)

    private fun copyToClipboard(text: String, automatic: Boolean): Boolean {
        copying=true
        val ok = try {
            writeVerifiedClipboard(text,write={ value ->
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.result),value))
            },read={
                clipboard.primaryClip?.takeIf { it.itemCount==1 }?.getItemAt(0)?.text?.toString()
            }).also {
                // In particular, prevent an unverified write that actually succeeded from being auto-pasted.
                if(text.isNotEmpty() && text.length<=400_000) suppressClipboard()
            }
        } finally { copying=false }
        if(!ok) Toast.makeText(this,R.string.copy_error,Toast.LENGTH_SHORT).show()
        else if(showAutomaticCopyConfirmation(automatic,android.os.Build.VERSION.SDK_INT,ok))
            Toast.makeText(this,R.string.copied,Toast.LENGTH_SHORT).show()
        return ok
    }
}
