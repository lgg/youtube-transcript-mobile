package io.github.lgg.youtubetranscript

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.*
import java.io.File

/**
 * On-demand local IPC. No listening socket, started service, or permanent job.
 * A caller binds explicitly, supplies its configured token and receives a reply.
 * Result files are sent as read-only descriptors, not large Binder strings.
 */
class AutomationService : Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var storage: Storage
    private var running: Job?=null
    private var ownerUid=-1
    private var ownerRequest: String?=null

    private val messenger=Messenger(object: Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val reply=msg.replyTo ?: return
            val data=msg.data
            val token=data.getString("token")
            val requestId=data.getString("request_id")?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) }
            if(msg.sendingUid<0 || !storage.authorizedAutomationToken(token)) {
                respond(reply,requestId,"error","unauthorized"); return
            }
            if(msg.what==CANCEL) {
                if(ownerUid==msg.sendingUid && ownerRequest==requestId && requestId!=null) running?.cancel()
                else respond(reply,requestId,"error","not_found")
                return
            }
            if(msg.what!=FETCH || requestId==null) { respond(reply,requestId,"error","invalid"); return }
            if(running?.isActive==true) { respond(reply,requestId,"error","busy"); return }
            val raw=data.getString("url").orEmpty()
            val request=if(raw.startsWith("youtubetranscript:")) AutomationRequest.parse(raw)
                else Video.parse(raw.take(32768))?.let { AutomationRequest(it) }
            if(request==null || raw.length>32768 || request.hasCallbacks || request.copy==true ||
                (request.requestId!=null && request.requestId!=requestId)) {
                respond(reply,requestId,"error","invalid"); return
            }
            ownerUid=msg.sendingUid; ownerRequest=requestId
            running=scope.launch {
                try {
                    val result=execute(request.copy(requestId=requestId))
                    ensureActive()
                    if(storage.authorizedAutomationToken(token)) deliver(reply,requestId,result.first,result.second)
                    else respond(reply,requestId,"error","unauthorized")
                } catch(e: CancellationException) {
                    respond(reply,requestId,"cancel","cancelled")
                    throw e
                } catch(e: TranscriptException) {
                    respond(reply,requestId,"error",e.reason.name.lowercase(java.util.Locale.ROOT))
                } catch(_: IllegalArgumentException) {
                    respond(reply,requestId,"error","invalid")
                } catch(_: Exception) {
                    respond(reply,requestId,"error","network")
                } finally { ownerUid=-1; ownerRequest=null }
            }
        }
    })

    override fun onCreate() { super.onCreate(); storage=Storage(this) }
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onUnbind(intent: Intent?): Boolean { running?.cancel(); return false }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private suspend fun execute(request: AutomationRequest): Pair<String,Boolean?> {
        val config=withContext(Dispatchers.IO) { storage.customProviders }
        val selection=resolveFetchSelection(request,storage.provider,storage.chainEnabled,storage.chainProfiles,
            orderedProviders+config.map { it.provider })
        val cache=withContext(Dispatchers.IO) {
            mergeHistory(storage.history().getOrDefault(emptyList()),storage.pendingExternal().getOrDefault(emptyList()))
        }
        val item=withTimeoutOrNull((request.timeout ?: 90)*1000L) {
            fetchTranscript(request.video,selection,AutomationRuntime.client,cache,false,
                keyAvailable=storage::hasKey,key={ withContext(Dispatchers.IO) { storage.key(it) } },
                custom={ p -> config.firstOrNull { it.provider==p } })
        } ?: throw TranscriptException(Failure.TIMEOUT)
        val output=request.render(item)
        currentCoroutineContext().ensureActive()
        val saved=if(request.saveHistory!=false) withContext(Dispatchers.IO) { storage.appendExternal(item) } else null
        if(saved==true) AutomationRuntime.historyRevision.value=AutomationRuntime.historyRevision.value+1
        return output to saved
    }

    private fun respond(reply: Messenger,id: String?,status: String,error: String) {
        val message=Message.obtain(null,RESULT).apply { data=Bundle().apply {
            putString("request_id",id); putString("status",status); putString("error",error)
        } }
        runCatching { reply.send(message) }
    }

    private suspend fun deliver(reply: Messenger,id: String,text: String,saved: Boolean?) {
        val bytes=text.toByteArray(Charsets.UTF_8)
        val message=Message.obtain(null,RESULT)
        val bundle=Bundle().apply {
            putString("request_id",id); putString("status","success")
            if(saved!=null) putBoolean("history_saved",saved)
            putInt("size",bytes.size)
        }
        if(bytes.size<=64*1024 && text.length<=64*1024) {
            bundle.putString("result",text); message.data=bundle
            reply.send(message); return
        }
        val fd=withContext(Dispatchers.IO) {
            val file=File.createTempFile("automation-", ".txt",cacheDir)
            try {
                file.writeBytes(bytes)
                ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
            } finally { file.delete() }
        }
        fd.use { descriptor ->
            bundle.putParcelable("file",descriptor); message.data=bundle; reply.send(message)
        }
    }

    companion object {
        const val FETCH=1
        const val CANCEL=2
        const val RESULT=3
    }
}
