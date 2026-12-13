package io.github.lgg.youtubetranscript

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity: AppCompatActivity() {
    private val model: TranscriptModel by viewModels()
    private var suggestClipboard = true
    private var lastClipboardId: String? = null
    private var previousClipboardTimestamp: Long? = null
    private var explicitQuickEntry = false
    private var mainVisible = true
    private var suppressResumePaste = false
    private var preparingShare = false
    private val saveTranscript = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        model.finishExport(uri)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suggestClipboard = savedInstanceState == null
        lastClipboardId = savedInstanceState?.getString("clipId")
        previousClipboardTimestamp = savedInstanceState?.getLong("clipTimestamp")?.takeIf { it>0 }
        enableEdgeToEdge()
        if(savedInstanceState == null) handle(intent)
        setContent { TranscriptApp(model,::paste,::copy,::export,::share,::mainVisibilityChanged,::clearInput) }
        lifecycleScope.launch(Dispatchers.IO) { pruneSharedFiles() }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }
    private fun handle(intent: Intent) {
        if(intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_VIEW) {
            suppressResumePaste = true
            suggestClipboard = false
            explicitQuickEntry = false
            model.newEntry()
            val shared = if(intent.action == Intent.ACTION_VIEW) {
                val raw=intent.dataString.orEmpty()
                if(raw=="youtubetranscript://launch") { model.newEntry(); suggestClipboard=model.input.isBlank(); return }
                Video.launchLink(raw)?.let(Video::url).orEmpty()
            } else intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            model.acceptShared(shared)
        } else {
            explicitQuickEntry = intent.action == ACTION_OPEN_TRANSCRIPT
            if (explicitQuickEntry) model.newEntry()
            suggestClipboard = explicitQuickEntry || model.input.isBlank()
            if(hasWindowFocus()) suggest()
        }
    }
    override fun onResume() {
        super.onResume()
        if(!suppressResumePaste && mainVisible) suggestClipboard = explicitQuickEntry || model.input.isBlank()
        suppressResumePaste=false
        if(hasWindowFocus()) suggest()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("clipId",lastClipboardId)
        previousClipboardTimestamp?.let { outState.putLong("clipTimestamp",it) }
    }
    private fun mainVisibilityChanged(visible: Boolean) {
        mainVisible=visible
        if(visible && model.input.isBlank() && model.failure==null) { suggestClipboard = true; if(hasWindowFocus()) suggest() }
    }
    private fun clearInput() {
        // Remember the current clip even when manually clearing a pasted URL.
        if(model.autoPaste) readClipboard()
        model.setInputValue("")
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) suggest() }
    private fun suggest() {
        if(!suggestClipboard || (!mainVisible && !explicitQuickEntry)) return
        suggestClipboard = false
        val accept = explicitQuickEntry || model.input.isBlank()
        val quick = explicitQuickEntry
        explicitQuickEntry = false
        if(model.autoPaste && !model.busy && accept && (quick || model.failure==null)) {
            val priorId = lastClipboardId
            val priorTime = previousClipboardTimestamp
            readClipboard()?.let { id ->
                if ((quick || id != priorId || previousClipboardTimestamp != priorTime) && Video.parse(model.input) != id) model.setInputValue(Video.url(id))
            }
        }
    }
    private fun readClipboard(): String? = runCatching {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return null
        previousClipboardTimestamp = clip.description.timestamp
        val id = if(clip.itemCount == 0) null else Video.parse(clip.getItemAt(0).text?.toString().orEmpty())
        lastClipboardId = id
        id
    }.getOrNull()
    private fun paste() {
        val id = readClipboard()
        if(id != null) model.setInputValue(Video.url(id)) else Toast.makeText(this,R.string.no_clip,Toast.LENGTH_SHORT).show()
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

    private fun copy(text: String) {
        val ok = text.length <= 400_000 && runCatching { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.result),text)) }.isSuccess
        if(!ok || android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this,if(ok) R.string.copied else R.string.copy_error,Toast.LENGTH_SHORT).show()
    }
}
