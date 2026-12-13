package io.github.lgg.youtubetranscript

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

/**
 * Interoperability with the documented Locale / Tasker action wire protocol.
 * No Tasker SDK dependency or copied library implementation.
 */
internal object AutomationPlugin {
    val HOSTS=setOf("net.dinglisch.android.taskerm","com.arlosoft.macrodroid")
    const val EDIT="com.twofortyfouram.locale.intent.action.EDIT_SETTING"
    const val FIRE="com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    const val BUNDLE="com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val BLURB="com.twofortyfouram.locale.intent.extra.BLURB"
    private const val PREFIX="net.dinglisch.android.tasker.extras."
    private const val SERVICE_PREFIX="net.dinglisch.android.taskerm.EXTRA_CALL_SERVICE"
    const val PENDING=Activity.RESULT_FIRST_USER+2
    const val FAILED=Activity.RESULT_FIRST_USER+1
    const val URL="url"
    const val HOST="host"
    const val TOKEN="token"

    fun config(context: Context,host: String,token: String,url: String): Intent {
        val data=Bundle().apply {
            putString(HOST,host); putString(TOKEN,token); putString(URL,url)
            putString(PREFIX+"VARIABLE_REPLACE_KEYS",URL)
        }
        return Intent().putExtra(BUNDLE,data)
            .putExtra(BLURB,context.getString(R.string.automation_plugin_title))
            .putExtra(PREFIX+"REQUESTED_TIMEOUT",95_000)
            .putExtra("net.dinglisch.android.tasker.RELEVANT_VARIABLES",arrayOf(
                "%transcript\n"+context.getString(R.string.automation_plugin_text),
                "%transcript_uri\n"+context.getString(R.string.automation_plugin_uri),
                "%transcript_size\n"+context.getString(R.string.automation_plugin_size)))
    }

    data class Call(val host: String,val token: String,val request: AutomationRequest,val completion: Intent,val service: Boolean,val foreground: Boolean)
    fun parse(context: Context,intent: Intent?): Call? = runCatching {
        require(intent?.action==FIRE)
        val data=intent!!.getBundleExtra(BUNDLE) ?: error("bundle")
        val host=data.getString(HOST).orEmpty()
        val token=data.getString(TOKEN).orEmpty()
        require(Storage(context).authorizedPlugin(host,token))
        val raw=data.getString(URL).orEmpty()
        require(raw.length in 1..32768)
        val request=if(raw.startsWith("youtubetranscript:")) AutomationRequest.parse(raw) else Video.parse(raw)?.let { AutomationRequest(it) }
        require(request!=null && !request.hasCallbacks && request.copy!=true)
        val callback=Intent.parseUri(intent.getStringExtra(PREFIX+"COMPLETION_INTENT") ?: error("completion"),Intent.URI_INTENT_SCHEME)
        require(callback.selector==null && callback.clipData==null && (callback.component?.packageName ?: host)==host && (callback.`package` ?: host)==host)
        val servicePackage=callback.getStringExtra(SERVICE_PREFIX+"_PACKAGE")
        val serviceClass=callback.getStringExtra(SERVICE_PREFIX)
        val service=servicePackage!=null || serviceClass!=null
        if(service) {
            require(servicePackage==host && !serviceClass.isNullOrBlank())
            callback.component=ComponentName(host,serviceClass!!)
        }
        callback.setPackage(host)
        callback.flags=0
        val hint=intent.getBundleExtra(PREFIX+"HINTS")?.getInt(".hints.TIMEOUT",-1) ?: -1
        val seconds=if(hint>=1000) ((hint-500)/1000).coerceIn(1,900) else 90
        Call(host,token,request.copy(timeout=minOf(request.timeout ?: 90,seconds)),callback,service,
            callback.getBooleanExtra(SERVICE_PREFIX+"_FOREGROUND",false))
    }.getOrNull()

    fun finish(context: Context,call: Call,error: String?=null,text: String?=null,historySaved: Boolean?=null) {
        val vars=Bundle()
        var code=error
        val storage=Storage(context)
        if(code==null && !storage.authorizedPlugin(call.host,call.token)) code="unauthorized"
        if(code==null && text!=null) {
            val bytes=text.toByteArray(Charsets.UTF_8)
            vars.putString("%transcript_size",bytes.size.toString())
            historySaved?.let { vars.putString("%transcript_history_saved",it.toString()) }
            if(bytes.size<=64*1024 && text.length<=64*1024) {
                vars.putString("%transcript",text); vars.putString("%transcript_uri","")
            } else {
                try {
                    val root=File(context.cacheDir,"transcript-share")
                    val cutoff=System.currentTimeMillis()-24*60*60*1000L
                    root.listFiles()?.filter { it.isDirectory && it.lastModified()<cutoff }?.forEach { it.deleteRecursively() }
                    val dir=File(root,UUID.randomUUID().toString())
                    check(dir.mkdirs())
                    val file=File(dir,"transcript.txt")
                    file.writeBytes(bytes)
                    val uri=FileProvider.getUriForFile(context,context.packageName+".files",file)
                    context.grantUriPermission(call.host,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    vars.putString("%transcript",""); vars.putString("%transcript_uri",uri.toString())
                } catch(_: Exception) { code="result_file_failed" }
            }
        }
        if(code!=null) { vars.clear(); vars.putString("%errmsg",code) }
        val reply=Intent(call.completion).putExtra(PREFIX+"RESULT_CODE",if(code==null) Activity.RESULT_OK else FAILED)
            .putExtra(PREFIX+"VARIABLES",vars)
        runCatching {
            if(call.service) {
                if(call.foreground) context.startForegroundService(reply) else context.startService(reply)
            } else context.sendBroadcast(reply)
        }
    }
}

class AutomationPluginConfig: AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host=callingPackage
        val storage=Storage(this)
        if(intent.action!=AutomationPlugin.EDIT || host==null || host !in AutomationPlugin.HOSTS || !storage.automationPlugins) {
            Toast.makeText(this,R.string.automation_plugin_disabled,Toast.LENGTH_LONG).show()
            setResult(Activity.RESULT_CANCELED); finish(); return
        }
        val trustedHost=host
        val prior=intent.getBundleExtra(AutomationPlugin.BUNDLE)?.getString(AutomationPlugin.URL).orEmpty()
        setContent {
            MaterialTheme {
                var url by remember { mutableStateOf(prior) }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        Text(stringResource(R.string.automation_plugin_title),style=MaterialTheme.typography.headlineSmall)
                        Text(trustedHost,style=MaterialTheme.typography.labelMedium)
                        Text(stringResource(R.string.automation_plugin_consent))
                        OutlinedTextField(value=url,onValueChange={url=it.take(32768)},label={Text(stringResource(R.string.automation_plugin_url))},modifier=Modifier.fillMaxWidth())
                        Button(enabled=url.isNotBlank(),onClick={
                            try {
                                if(!storage.automationPlugins) throw SecurityException()
                                setResult(Activity.RESULT_OK,AutomationPlugin.config(this@AutomationPluginConfig,trustedHost,storage.pluginToken(trustedHost),url.trim()))
                            } catch(_: Exception) { setResult(Activity.RESULT_CANCELED) }
                            finish()
                        }) { Text(stringResource(R.string.automation_plugin_save)) }
                        TextButton(onClick={setResult(Activity.RESULT_CANCELED);finish()}) { Text(android.R.string.cancel.let{stringResource(it)}) }
                    }
                }
            }
        }
    }
}

class AutomationPluginReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        val call=AutomationPlugin.parse(context,intent)
        if(call==null) { if(isOrderedBroadcast) resultCode=AutomationPlugin.FAILED; return }
        if(isOrderedBroadcast) resultCode=AutomationPlugin.PENDING
        try {
            context.startForegroundService(Intent(intent).setComponent(ComponentName(context,AutomationPluginService::class.java)))
        } catch(_: Exception) {
            if(isOrderedBroadcast) resultCode=AutomationPlugin.FAILED
            AutomationPlugin.finish(context,call,error="background_start_denied")
        }
    }
}

class AutomationPluginService: Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var running: Job?=null
    override fun onBind(intent: Intent?): IBinder?=null
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        val call=AutomationPlugin.parse(this,intent)
        // A host may start the service using startForegroundService even for an invalid action.
        // Satisfy the platform deadline before stopping it.
        if(running?.isActive!=true) {
            try {
                val manager=getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel("transcript_automation",getString(R.string.automation_plugin_title),NotificationManager.IMPORTANCE_LOW))
                val notification=Notification.Builder(this,"transcript_automation")
                    .setContentTitle(getString(R.string.automation_plugin_notification)).setSmallIcon(R.drawable.ic_tile)
                    .setOngoing(true).setOnlyAlertOnce(true).build()
                startForeground(6201,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } catch(_: Exception) {
                if(call!=null) AutomationPlugin.finish(this,call,error="foreground_start_denied")
                stopSelf(); return START_NOT_STICKY
            }
        }
        if(call==null) { if(running?.isActive!=true) stopSelf(); return START_NOT_STICKY }
        if(running?.isActive==true) { AutomationPlugin.finish(this,call,error="busy"); return START_NOT_STICKY }
        val storage=Storage(this)
        running=scope.launch {
            try {
                val (text,saved)=executeBackground(storage,call.request) { storage.authorizedPlugin(call.host,call.token) }
                ensureActive()
                withContext(Dispatchers.IO) { AutomationPlugin.finish(this@AutomationPluginService,call,text=text,historySaved=saved) }
            } catch(e: CancellationException) {
                AutomationPlugin.finish(this@AutomationPluginService,call,error="cancelled")
                throw e
            } catch(e: TranscriptException) {
                AutomationPlugin.finish(this@AutomationPluginService,call,error=e.reason.name.lowercase(java.util.Locale.ROOT))
            } catch(_: SecurityException) {
                AutomationPlugin.finish(this@AutomationPluginService,call,error="unauthorized")
            } catch(_: Exception) {
                AutomationPlugin.finish(this@AutomationPluginService,call,error="invalid_or_network")
            } finally { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
