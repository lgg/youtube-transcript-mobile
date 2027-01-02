package io.github.lgg.youtubetranscript

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
private fun chainProfileLabel(profile: ChainProfile): String =
    if(profile.name.isBlank()) stringResource(R.string.default_chain) else profile.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProviderSettings(model: TranscriptModel,anchor: @Composable (String)->Modifier = {Modifier},open: (Provider) -> Unit) {
    var profileMenu by remember { mutableStateOf(false) }
    var nameDialog by rememberSaveable { mutableStateOf("") }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var nameError by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var customEditor by remember { mutableStateOf<CustomProvider?>(null) }
    customEditor?.let { profile -> CustomProviderDialog(model,profile) { customEditor=null } }
    val editable = model.ready && !model.busy
    val profile = model.activeChain
    if(nameDialog.isNotEmpty()) AlertDialog(
        onDismissRequest={nameDialog=""},
        title={Text(stringResource(if(nameDialog=="new") R.string.new_chain else R.string.rename_chain))},
        text={OutlinedTextField(value=nameInput,onValueChange={nameInput=it.take(MAX_CHAIN_NAME);nameError=false},
            label={Text(stringResource(R.string.chain_name))},singleLine=true,isError=nameError,
            supportingText=if(nameError) ({Text(stringResource(R.string.chain_name_invalid))}) else null)},
        confirmButton={TextButton(enabled=editable && nameInput.isNotBlank(),onClick={
            val ok=if(nameDialog=="new") model.addChainProfile(nameInput) else model.renameChainProfile(nameInput)
            if(ok) nameDialog="" else nameError=true
        }) { Text(stringResource(R.string.save)) }},
        dismissButton={TextButton(onClick={nameDialog=""}) {Text(stringResource(R.string.cancel))}}
    )
    if(confirmRemove) AlertDialog(
        onDismissRequest={confirmRemove=false},
        title={Text(stringResource(R.string.delete_chain))},
        text={Text(chainProfileLabel(profile))},
        confirmButton={TextButton(enabled=editable,onClick={model.removeChainProfile();confirmRemove=false}){Text(stringResource(R.string.delete))}},
        dismissButton={TextButton(onClick={confirmRemove=false}){Text(stringResource(R.string.cancel))}}
    )
    SettingsHeading(R.string.preset_label,anchor("profiles"))
    SectionCard {
        Box {
            TextButton(enabled=editable,onClick={profileMenu=true},modifier=Modifier.fillMaxWidth()) {
                Text(chainProfileLabel(profile),modifier=Modifier.weight(1f),textAlign=TextAlign.Start)
                Icon(painterResource(R.drawable.ic_chevron),null,modifier=Modifier.size(18.dp))
            }
            DropdownMenu(expanded=profileMenu,onDismissRequest={profileMenu=false}) {
                model.chainProfiles.items.forEach { candidate ->
                    DropdownMenuItem(text={Text(chainProfileLabel(candidate))},onClick={profileMenu=false;model.selectChainProfile(candidate.id)})
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton(modifier=Modifier.weight(1f),enabled=editable && model.chainProfiles.items.size<MAX_CHAIN_PROFILES,onClick={nameInput="";nameError=false;nameDialog="new"}) {Text(stringResource(R.string.new_chain),textAlign=TextAlign.Center,style=MaterialTheme.typography.labelMedium)}
            TextButton(modifier=Modifier.weight(1f),enabled=editable,onClick={nameInput=profile.name;nameError=false;nameDialog="rename"}) {Text(stringResource(R.string.rename_chain),textAlign=TextAlign.Center,style=MaterialTheme.typography.labelMedium)}
            TextButton(modifier=Modifier.weight(1f),enabled=editable && model.chainProfiles.items.size>1,onClick={confirmRemove=true}) {Text(stringResource(R.string.delete_chain),color=if(editable && model.chainProfiles.items.size>1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center,style=MaterialTheme.typography.labelMedium)}
        }
        val recommendedLabel=stringResource(R.string.recommended_chain)
        val matchingRecommended=model.chainProfiles.recommendedProfile()
        TextButton(enabled=editable && matchingRecommended?.id!=profile.id && (matchingRecommended!=null || model.chainProfiles.items.size<MAX_CHAIN_PROFILES),
            onClick={model.useRecommendedChain(recommendedLabel)},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.use_recommended_chain))}
    }
    SettingsHeading(R.string.providers,anchor("chain"))
    SectionCard {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.chain_enable),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
            Switch(checked=model.chainEnabled,onCheckedChange=model::selectChainMode,colors=SwitchDefaults.colors(checkedTrackColor=Color(0xFF21874A),checkedThumbColor=Color.White),enabled=editable)
        }
        HorizontalDivider()
        val timeout=if(model.chainEnabled) model.chainTimeoutSeconds else model.singleProviderTimeout
        Text(stringResource(if(model.chainEnabled) R.string.chain_timeout_choice else R.string.single_timeout,timeout),style=MaterialTheme.typography.bodyMedium)
        Slider(value=chainTimeoutChoices.indexOf(timeout).coerceAtLeast(0).toFloat(),onValueChange={
            val value=chainTimeoutChoices[it.roundToInt().coerceIn(chainTimeoutChoices.indices)]
            if(model.chainEnabled) model.selectChainTimeout(value) else model.selectSingleProviderTimeout(value)
        },valueRange=0f..chainTimeoutChoices.lastIndex.toFloat(),steps=chainTimeoutChoices.size-2,enabled=editable)
        SupportingText(stringResource(if(model.chainEnabled) R.string.chain_privacy else R.string.single_timeout_hint).removeSuffix("."))
    }
    Row(anchor("order").fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.active_chain),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f))
        Text("${profile.entries.size}/$MAX_CHAIN_ENTRIES",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal=8.dp)) {
            profile.entries.forEachIndexed { index,entry -> key(entry.provider) {
                val source=entry.provider
                if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("${index+1}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.width(20.dp))
                    Column(Modifier.weight(1f).clickable { if(source.isCustom) customEditor=model.customConfig(source) else open(source) }.padding(vertical=8.dp)) {
                        Text(source.label,style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                        if(source.requiresKey) Text(stringResource(if(model.chainAvailable(source)) R.string.key_stored else R.string.key_not_stored),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val label=stringResource(R.string.chain_toggle_source,source.label)
                    Checkbox(checked=entry.enabled,enabled=editable && (!entry.enabled || profile.enabledProviders.size>1),
                        modifier=Modifier.size(40.dp).semantics { contentDescription=label },
                        onCheckedChange={enabled->model.setChainEntries(profile.entries.map { if(it.provider==source) it.copy(enabled=enabled) else it })})
                    CompactIcon(R.drawable.ic_up,R.string.move_up,editable && index>0) {
                        model.setChainEntries(profile.entries.toMutableList().apply { add(index-1,removeAt(index)) })
                    }
                    CompactIcon(R.drawable.ic_down,R.string.move_down,editable && index<profile.entries.lastIndex) {
                        model.setChainEntries(profile.entries.toMutableList().apply { add(index+1,removeAt(index)) })
                    }
                    CompactIcon(R.drawable.ic_minus,R.string.delete,editable && profile.entries.size>1 && (!entry.enabled || profile.enabledProviders.size>1),MaterialTheme.colorScheme.error) {
                        model.setChainEntries(profile.entries.filterNot { it.provider==source })
                    }
                }
            }}
        }
    }
    SettingsHeading(R.string.available_providers)
    Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal=12.dp)) {
            val available=model.catalog.filter { it !in profile.providers && !it.isCustom }
            if(available.isEmpty()) SupportingText(stringResource(R.string.no_available_providers))
            available.forEachIndexed { index,source ->
                if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { open(source) }.padding(vertical=8.dp)) {
                        Text(source.label,style=MaterialTheme.typography.bodyMedium)
                        val detail=when {
                            source.requiresKey -> if(model.chainAvailable(source)) R.string.key_stored else R.string.key_not_stored
                            source.probeFailed -> R.string.experimental_unavailable
                            source==Provider.COPYARCHIVE -> R.string.archive_only_short
                            source !in defaultChainProviders -> R.string.experimental
                            else -> R.string.recommended_keyless
                        }
                        Text(stringResource(detail),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    CompactIcon(R.drawable.ic_plus,R.string.add_chain_provider,editable && profile.entries.size<MAX_CHAIN_ENTRIES,Color(0xFF21874A)) {
                        if(model.chainAvailable(source)) model.setChainEntries(profile.entries+ChainEntry(source)) else open(source)
                    }
                }
            }
        }
    }
    SettingsHeading(R.string.custom_providers,anchor("custom"))
    SectionCard {
        model.customProviders.forEach { custom ->
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable {customEditor=custom}) {
                    Text(custom.name,style=MaterialTheme.typography.bodyMedium)
                    Text(custom.endpoint,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(custom.provider !in profile.providers) CompactIcon(R.drawable.ic_plus,R.string.add_chain_provider,editable && profile.entries.size<MAX_CHAIN_ENTRIES,Color(0xFF21874A)) {
                    if(model.chainAvailable(custom.provider)) model.setChainEntries(profile.entries+ChainEntry(custom.provider)) else customEditor=custom
                }
                CompactIcon(R.drawable.ic_chevron,R.string.edit_provider,editable) {customEditor=custom}
            }
        }
        TextButton(enabled=editable && model.customProviders.size<30,onClick={customEditor=CustomProvider()},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_custom_provider)) }
    }
    SettingsHeading(R.string.keys,anchor("keys"))
    Text(stringResource(R.string.keys_intro),modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    model.catalog.filter { it.requiresKey && !it.isCustom }.forEach { provider -> key(provider.name) { ProviderKeyCard(model,provider) } }
}

@Composable
internal fun ProviderGroupLabel(index: Int) {
    Text(stringResource(when(index) {
        0 -> R.string.recommended_keyless
        1 -> R.string.additional_keyless
        2 -> R.string.personal_key_providers
        else -> R.string.custom_providers
    }),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant,
        modifier=Modifier.padding(horizontal=16.dp,vertical=10.dp).semantics { heading() })
}

private fun providerExtraInfo(provider: Provider): Int? = when(provider) {
    Provider.CLEAN -> R.string.clean_limit
    Provider.NOTE, Provider.CO, Provider.YOUTU -> R.string.observed_contract
    Provider.CHATZAM -> R.string.chatzam_language
    Provider.SCRIBECUE, Provider.TUBESCRIBE, Provider.YTTOOLS, Provider.TRANSCRIPTWEB -> R.string.short_probe_only
    Provider.COPYARCHIVE -> R.string.archive_only
    else -> null
}

@Composable
internal fun ProviderDetail(model: TranscriptModel,provider: Provider) {
    if(provider.requiresKey) {
        SupportingText(stringResource(R.string.keys_intro).removeSuffix("."))
        ProviderKeyCard(model,provider)
    } else {
        SupportingText(stringResource(if(provider.probeFailed) R.string.experimental_unavailable else R.string.experimental).removeSuffix("."))
        if(provider==Provider.TRANSCRIPTION) SupportingText(stringResource(R.string.transcription_limit).removeSuffix("."))
        if(provider==Provider.TRANSCRIBE) SupportingText(stringResource(R.string.transcribe_limit).removeSuffix("."))
        if(provider==Provider.FREE) SupportingText(stringResource(R.string.free_limit).removeSuffix("."))
        if(provider==Provider.DIGUARDIA) SupportingText(stringResource(R.string.diguardia_privacy).removeSuffix("."))
        providerExtraInfo(provider)?.let { SupportingText(stringResource(it).removeSuffix(".")) }
        ProviderWebsite(provider)
    }
}

@Composable
private fun ProviderWebsite(provider: Provider) {
    val context = LocalContext.current
    TextButton(onClick={
        val opened = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(provider.website))) }.isSuccess
        if (!opened) Toast.makeText(context,R.string.browser_error,Toast.LENGTH_SHORT).show()
    }) { Text(stringResource(R.string.provider_website)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderKeyCard(model: TranscriptModel,provider: Provider) {
    var key by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf(false) }
    val status = model.keyStatuses[provider] ?: KeyStatus.IDLE
    val stored = model.storedKeys[provider] == true
    val saving = status == KeyStatus.SAVING
    LaunchedEffect(status) {
        if (status == KeyStatus.SAVED || status == KeyStatus.REMOVED) key = ""
    }
    if (confirmRemove) {
        AlertDialog(onDismissRequest={confirmRemove=false},
            title={Text(stringResource(R.string.confirm_remove_key,provider.label))},
            confirmButton={TextButton(onClick={confirmRemove=false;model.saveProviderKey(provider,null)}){Text(stringResource(R.string.delete))}},
            dismissButton={TextButton(onClick={confirmRemove=false}){Text(stringResource(R.string.cancel))}})
    }
    SectionCard {
        Text(provider.label,style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(if (stored) R.string.key_stored else R.string.key_not_stored).removeSuffix("."))
        OutlinedTextField(
            value=key,onValueChange={key=it.take(4096)},
            label={Text(stringResource(if(stored) R.string.replace_key else R.string.api_key))},
            visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth(),
            enabled=model.ready && !saving,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
            isError=status == KeyStatus.ERROR
        )
        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status == KeyStatus.ERROR) Text(stringResource(R.string.key_error),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        if (status == KeyStatus.SAVED || status == KeyStatus.REMOVED) SupportingText(stringResource(if (status == KeyStatus.SAVED) R.string.saved else R.string.key_removed))
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={model.saveProviderKey(provider,key)},enabled=model.ready && !saving && validApiKey(key.trim())) { Text(stringResource(R.string.save)) }
            if (stored) TextButton(onClick={confirmRemove=true},enabled=!saving) { Text(stringResource(R.string.delete)) }
            ProviderWebsite(provider)
        }
    }
}
