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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.appcompat.app.AppCompatActivity

class MainActivity: AppCompatActivity() {
    private val model: TranscriptModel by viewModels()
    private var suggestClipboard = true
    private var explicitQuickEntry = false
    private val saveTranscript = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = model.pendingExport
        model.pendingExport = null
        if (uri != null) lifecycleScope.launch {
            val saved = try {
                text != null && withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text); true } ?: false
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            Toast.makeText(this@MainActivity, if (saved) R.string.export_saved else R.string.export_error, Toast.LENGTH_SHORT).show()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suggestClipboard = savedInstanceState == null
        enableEdgeToEdge()
        if(savedInstanceState == null) handle(intent)
        setContent { TranscriptApp(model,::paste,::copy,::export) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }
    private fun handle(intent: Intent) {
        if(intent.action == Intent.ACTION_SEND) {
            suggestClipboard = false
            model.newEntry()
            val shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            model.setInputValue(Video.parse(shared)?.let(Video::url) ?: shared)
        } else {
            model.newEntry()
            explicitQuickEntry = intent.action == ACTION_OPEN_TRANSCRIPT
            suggestClipboard = true
            if(hasWindowFocus()) suggest()
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) suggest() }
    private fun suggest() {
        if(!suggestClipboard) return
        suggestClipboard = false
        val accept = explicitQuickEntry || model.input.isBlank() || model.result != null
        explicitQuickEntry = false
        if(model.autoPaste && !model.busy && accept) readClipboard()?.let { id ->
            if (Video.parse(model.input) != id) model.setInputValue(Video.url(id))
        }
    }
    private fun readClipboard(): String? = runCatching {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return null
        if(clip.itemCount == 0) null else Video.parse(clip.getItemAt(0).text?.toString().orEmpty())
    }.getOrNull()
    private fun paste() {
        val id = readClipboard()
        if(id != null) model.setInputValue(Video.url(id)) else Toast.makeText(this,R.string.no_clip,Toast.LENGTH_SHORT).show()
    }
    private fun export(name: String, text: String) {
        if (model.pendingExport != null) return
        model.pendingExport = text
        try { saveTranscript.launch(name) }
        catch (_: Exception) {
            model.pendingExport = null
            Toast.makeText(this, R.string.export_error, Toast.LENGTH_SHORT).show()
        }
    }
    private fun copy(text: String) {
        val ok = runCatching { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.result),text)) }.isSuccess
        if(!ok || android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this,if(ok) R.string.copied else R.string.copy_error,Toast.LENGTH_SHORT).show()
    }
}
