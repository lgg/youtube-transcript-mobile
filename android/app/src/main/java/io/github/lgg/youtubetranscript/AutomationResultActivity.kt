package io.github.lgg.youtubetranscript

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

/** Explicit startActivityForResult contract. The calling activity receives the result
 * and regains focus when this transient activity finishes. No task switching tricks. */
class AutomationResultActivity: AppCompatActivity() {
    private var job: Job?=null
    private var completed=false
    private var requestId: String?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage=Storage(this)
        val token=intent.getStringExtra("token")
        val raw=intent.getStringExtra("url") ?: intent.dataString.orEmpty()
        val request=AutomationRequest.parseExternal(raw)
        requestId=request?.requestId ?: UUID.randomUUID().toString()
        if(savedInstanceState!=null) { finishError("interrupted"); return }
        if(intent.action!="io.github.lgg.youtubetranscript.GET_TRANSCRIPT" || callingPackage==null || !storage.authorizedAutomationToken(token)) {
            finishError("unauthorized"); return
        }
        if(request==null || request.hasCallbacks || request.copy==true || request.auto==false) {
            finishError("invalid"); return
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.automation_activity_working))
                        TextButton(onClick={job?.cancel(); finishError("cancelled")}) { Text(stringResource(R.string.automation_activity_cancel)) }
                    }
                }
            }
        }
        job=lifecycleScope.launch {
            try {
                val (text,saved)=executeBackground(storage,request.copy(requestId=requestId)) { storage.authorizedAutomationToken(token) }
                ensureActive()
                val response=Intent().putExtra("status","success").putExtra("request_id",requestId)
                val bytes=text.toByteArray(Charsets.UTF_8)
                response.putExtra("size",bytes.size)
                if(saved!=null) response.putExtra("history_saved",saved)
                if(bytes.size<=64*1024 && text.length<=64*1024) response.putExtra("result",text)
                else {
                    val uri=withContext(Dispatchers.IO) {
                        val dir=File(cacheDir,"transcript-share/"+UUID.randomUUID())
                        check(dir.mkdirs())
                        val file=File(dir,"transcript.txt")
                        file.writeBytes(bytes)
                        FileProvider.getUriForFile(this@AutomationResultActivity,packageName+".files",file)
                    }
                    response.data=uri
                    response.clipData=ClipData.newRawUri("Transcript",uri)
                    response.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ensureActive()
                if(!storage.authorizedAutomationToken(token)) { finishError("unauthorized"); return@launch }
                completed=true
                setResult(Activity.RESULT_OK,response); finish()
            } catch(e: CancellationException) {
                if(!isFinishing && !isDestroyed) finishError("cancelled")
                throw e
            } catch(e: TranscriptException) { finishError(e.reason.name.lowercase(java.util.Locale.ROOT)) }
            catch(_: SecurityException) { finishError("unauthorized") }
            catch(_: Exception) { finishError("invalid_or_network") }
        }
    }
    private fun finishError(code: String) {
        if(completed) return
        completed=true
        setResult(Activity.RESULT_CANCELED,Intent().putExtra("status",if(code=="cancelled") "cancel" else "error").putExtra("error",code).putExtra("request_id",requestId))
        finish()
    }
    override fun onDestroy() { job?.cancel(); super.onDestroy() }
}
