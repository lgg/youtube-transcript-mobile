package io.github.lgg.youtubetranscript

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun CustomProviderDialog(model: TranscriptModel, initial: CustomProvider, close: () -> Unit) {
    var profile by remember(initial.id) { mutableStateOf(initial) }
    var token by remember(initial.id) { mutableStateOf("") }
    var video by remember(initial.id) { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var count by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf<Job?>(null) }
    val scope=rememberCoroutineScope()
    val existing=model.customProviders.any { it.id==profile.id }
    val keySaved=model.storedKeys[profile.provider]==true
    val enabled=!busy
    fun runOperation(save: Boolean) {
        if(busy) return
        busy=true; testing=!save; message=null; count=null
        val snapshot=profile
        val credential=token
        operation=scope.launch {
            try {
                if(save) {
                    if(model.saveCustom(snapshot,credential)) { token=""; close() }
                    else message=R.string.custom_invalid
                } else {
                    count=model.testCustom(snapshot,video,credential).plain.length
                    message=R.string.custom_test_ok
                }
            } catch(e: CancellationException) { throw e }
            catch(e: TranscriptException) { message=when(e.reason) {
                Failure.KEY -> R.string.missing_key
                Failure.KEY_STORAGE -> R.string.key_read_error
                Failure.TIMEOUT -> R.string.provider_timeout
                Failure.INVALID -> R.string.custom_invalid
                else -> R.string.bad_response
            } }
            catch(_: Exception) { message=R.string.network }
            finally { busy=false; testing=false }
        }
    }
    AlertDialog(
        onDismissRequest={ if(!busy) close() },
        title={ Text(stringResource(R.string.custom_providers)) },
        text={
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                CustomField(enabled,profile.name,R.string.custom_name,80) { profile=profile.copy(name=it) }
                CustomField(enabled,profile.endpoint,R.string.custom_endpoint,2048) { profile=profile.copy(endpoint=it) }
                Text(stringResource(R.string.custom_https))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf("GET","POST").forEach { method -> FilterChip(selected=profile.method==method,enabled=enabled,onClick={profile=profile.copy(method=method)},label={Text(method)}) }
                }
                CustomField(enabled,profile.parameter,R.string.custom_parameter,80) { profile=profile.copy(parameter=it) }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(stringResource(R.string.custom_send_id),Modifier.weight(1f))
                    Switch(checked=profile.sendId,onCheckedChange={profile=profile.copy(sendId=it)},enabled=enabled)
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected=profile.format=="json",enabled=enabled,onClick={profile=profile.copy(format="json")},label={Text("JSON")})
                    FilterChip(selected=profile.format=="text",enabled=enabled,onClick={profile=profile.copy(format="text")},label={Text(stringResource(R.string.format_plain))})
                }
                if(profile.format=="json") {
                    CustomField(enabled,profile.responsePath,R.string.custom_path) { profile=profile.copy(responsePath=it) }
                    CustomField(enabled,profile.textField,R.string.custom_text_field) { profile=profile.copy(textField=it) }
                    CustomField(enabled,profile.startField,R.string.custom_start_field) { profile=profile.copy(startField=it) }
                }
                CustomField(enabled,profile.authHeader,R.string.custom_header,80) { profile=profile.copy(authHeader=it) }
                if(profile.authHeader.isNotEmpty()) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(stringResource(R.string.custom_bearer),Modifier.weight(1f))
                        Switch(checked=profile.bearer,onCheckedChange={profile=profile.copy(bearer=it)},enabled=enabled)
                    }
                    OutlinedTextField(value=token,onValueChange={token=it.take(4096)},visualTransformation=PasswordVisualTransformation(),
                        label={Text(stringResource(if(keySaved) R.string.key_stored else R.string.api_key))},
                        enabled=enabled,singleLine=true,modifier=Modifier.fillMaxWidth())
                }
                if(keySaved) TextButton(enabled=enabled && model.keyStatuses[profile.provider]!=KeyStatus.SAVING,onClick={model.saveProviderKey(profile.provider,null);token=""}) {Text(stringResource(R.string.custom_delete_key))}
                HorizontalDivider()
                CustomField(enabled,video,R.string.url,2048) {video=it}
                OutlinedButton(enabled=enabled && Video.parse(video)!=null,onClick={runOperation(false)},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.custom_test))}
                if(busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); if(testing) TextButton(onClick={operation?.cancel()}) {Text(stringResource(R.string.cancel))} }
                message?.let { Text(stringResource(it) + (count?.let { n -> " · $n" } ?: "")) }
                if(existing) {
                    if(deleting) {
                        Text(stringResource(R.string.custom_confirm_delete))
                        TextButton(enabled=enabled,onClick={
                            busy=true; testing=false; message=null
                            operation=scope.launch {
                                try { if(model.deleteCustom(initial)) close() else message=R.string.custom_invalid }
                                finally {busy=false}
                            }
                        }) {Text(stringResource(R.string.delete))}
                        TextButton(onClick={deleting=false}) {Text(stringResource(R.string.cancel))}
                    } else TextButton(enabled=enabled,onClick={deleting=true}) {Text(stringResource(R.string.custom_delete))}
                }
            }
        },
        confirmButton={ TextButton(enabled=enabled && profile.name.isNotBlank() && profile.endpoint.isNotBlank(),onClick={runOperation(true)}) {Text(stringResource(R.string.save))} },
        dismissButton={TextButton(enabled=enabled,onClick=close){Text(stringResource(R.string.cancel))}}
    )
}

@Composable
private fun CustomField(enabled: Boolean, value: String, label: Int, limit: Int=160, update: (String)->Unit) {
    OutlinedTextField(value=value,onValueChange={update(it.take(limit))},label={Text(stringResource(label))},
        enabled=enabled,singleLine=true,modifier=Modifier.fillMaxWidth())
}
