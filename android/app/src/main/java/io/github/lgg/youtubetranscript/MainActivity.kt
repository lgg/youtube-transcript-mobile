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
    private var suppressNextObservation = false
    private var copying = false
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener { if(!copying) suggest() }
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
            LaunchedEffect(model.ready,model.autoPaste) { if(model.ready) suggest() }
            LaunchedEffect(model.completion,resumed) { if(resumed) deliverCompletion() }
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
        val copied=event.status==AutomationStatus.SUCCESS && request.copy==true && model.automationCopy && copy(event.payload)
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
        clipboard.addPrimaryClipChangedListener(clipboardListener)
        model.expireTrash()
        suggest()
    }
    override fun onPause() {
        resumed=false
        clipboard.removePrimaryClipChangedListener(clipboardListener)
        super.onPause()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        observation.last?.let { outState.putString("clipId",it.video); outState.putLong("clipTimestamp",it.timestamp) }
    }
    private fun mainVisibilityChanged(visible: Boolean) {
        mainVisible=visible
        if(visible) suggest()
    }
    private fun suppressClipboard() {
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
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) suggest() }
    private fun suggest() {
        if(!resumed || !mainVisible || !model.ready || !hasWindowFocus() || !model.autoPaste || copying || model.busy || model.completion!=null) return
        val timestamp=runCatching { clipboard.primaryClipDescription?.timestamp }.getOrNull()
        if(!suppressNextObservation && timestamp!=null && timestamp>0 && observation.last?.timestamp==timestamp) return
        val clip=readClipboard() ?: return
        if(suppressNextObservation) {
            observation.suppress(clip); suppressNextObservation=false; return
        }
        observation.observe(clip,model.input)?.let(model::acceptClipboard)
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
        val name = transcriptFileName(item.id,timed)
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
        val text = if (timed) item.timed ?: return else item.plain
        preparingShare = true
        lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    pruneSharedFiles()
                    val directory = File(cacheDir, "transcript-share/" + UUID.randomUUID())
                    check(directory.mkdirs())
                    val file = File(directory, transcriptFileName(item.id,timed))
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
        copying=true
        val ok = try { text.length <= 400_000 && runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.result),text)); suppressClipboard() }.isSuccess } finally { copying=false }
        if(!ok || android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this,if(ok) R.string.copied else R.string.copy_error,Toast.LENGTH_SHORT).show()
        return ok
    }
}
