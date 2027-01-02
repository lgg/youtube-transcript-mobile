package io.github.lgg.youtubetranscript

import android.net.Uri
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class,ExperimentalMaterial3Api::class)
@Composable
internal fun MainScreen(
    model: TranscriptModel,
    paste: () -> Unit,
    copy: (String) -> Boolean,
    export: (Transcript, Boolean) -> Unit,
    share: (Transcript, Boolean) -> Unit,
    scroll: ScrollState,
    clearInput: () -> Unit,
    openCopySettings: () -> Unit,
    settings: () -> Unit
) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // A title-only update must not dismiss the keyboard in the title editor.
    val displayedRetrieval=model.result?.let { Triple(it.id,it.provider,it.created) }
    LaunchedEffect(displayedRetrieval,model.busy) { if(displayedRetrieval != null || model.busy) { focus.clearFocus(); keyboard?.hide() } }
    val savingKey = !model.chainEnabled && model.keyStatuses[model.provider] == KeyStatus.SAVING
    val canGet = model.ready && !model.busy && !savingKey && model.input.isNotBlank()
    val result = model.result
    run {
        if (result == null) Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) { Icon(painterResource(R.drawable.ic_transcript),null,modifier=Modifier.size(26.dp)); Text(model.displayTitle,modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.headlineSmall.copy(fontWeight=FontWeight.SemiBold),textAlign=TextAlign.Center) }
            Text(stringResource(R.string.input_help),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value=model.input,onValueChange=model::editInputValue,label={Text(stringResource(R.string.url))},
                isError=model.failure==Failure.INVALID,
                supportingText=if(model.failure==Failure.INVALID) ({ Text(stringResource(R.string.invalid)) }) else null,
                singleLine=true,modifier=Modifier.fillMaxWidth(),
                trailingIcon={ Row(verticalAlignment=Alignment.CenterVertically) {
                    if(model.input.isNotEmpty()) IconButton(onClick={clearInput(); focus.clearFocus(); keyboard?.hide()}) { Icon(painterResource(R.drawable.ic_clear),stringResource(R.string.clear_input)) }
                    VerticalDivider(Modifier.height(28.dp),color=MaterialTheme.colorScheme.outlineVariant)
                    IconButton(onClick={paste();focus.clearFocus();keyboard?.hide()},modifier=Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_paste),stringResource(R.string.paste),modifier=Modifier.size(24.dp))
                    }
                } },
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go),
                keyboardActions=KeyboardActions(onGo={ if(canGet) { focus.clearFocus(); keyboard?.hide(); model.get() } })
            )
            if (model.chainEnabled) {
                TextButton(onClick=settings,modifier=Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.chain_count,model.chain.size),style=MaterialTheme.typography.labelMedium)
                }
            } else {
            Text(stringResource(R.string.provider),modifier=Modifier.align(Alignment.CenterHorizontally),style=MaterialTheme.typography.labelLarge)
            var expanded by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                    Text(model.provider.label,modifier=Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    VerticalDivider(Modifier.height(28.dp),color=MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.choose_provider),style=MaterialTheme.typography.labelMedium)
                }
                DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                    model.providerGroups.forEachIndexed { groupIndex, group ->
                        if(group.isNotEmpty()) ProviderGroupLabel(groupIndex)
                        group.forEach { provider ->
                        DropdownMenuItem(
                            text={Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                Text(provider.label)
                                Text(stringResource(if(provider.requiresKey) R.string.api_key else if(provider.isCustom) R.string.custom_providers else if(provider.probeFailed) R.string.experimental_unavailable else if(provider==Provider.COPYARCHIVE) R.string.archive_only_short else R.string.experimental),style=MaterialTheme.typography.bodySmall)
                            }},
                            onClick={model.selectProvider(provider);expanded=false}
                        )
                        }
                    }
                }
            }
            Text(stringResource(if(model.provider.isCustom) R.string.custom_providers else if(model.provider.probeFailed) R.string.experimental_unavailable else if(model.provider==Provider.COPYARCHIVE) R.string.archive_only else if(!model.provider.requiresKey) R.string.experimental else R.string.provider_hint),modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
            if (model.ready && model.provider.requiresKey && model.storedKeys[model.provider] != true && model.result == null) {
                TextButton(onClick=settings) { Text(stringResource(R.string.missing_key)) }
            }
            }
            if(model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                AttemptProgress(model)
                OutlinedButton(onClick=model::cancel,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.cancel)) }
            } else if (model.result == null) {
                Button(
                    onClick={focus.clearFocus(); keyboard?.hide(); model.get()},
                    modifier=Modifier.align(Alignment.CenterHorizontally).padding(top=12.dp).fillMaxWidth(0.76f).heightIn(min=56.dp),enabled=canGet
                ) { Text(stringResource(R.string.get)) }
                val linkLabel=stringResource(R.string.copy_hint_settings)
                val hint=stringResource(if(model.automationCopy) R.string.copy_hint_on else R.string.copy_hint_off,linkLabel)
                val linkStart=hint.lastIndexOf(linkLabel)
                val linkColor=MaterialTheme.colorScheme.primary
                val annotated=buildAnnotatedString {
                    append(hint)
                    if(!model.automationCopy && linkStart>=0) addLink(LinkAnnotation.Clickable("copy_settings",TextLinkStyles(style=SpanStyle(color=linkColor,textDecoration=androidx.compose.ui.text.style.TextDecoration.Underline))) { openCopySettings() },linkStart,linkStart+linkLabel.length)
                }
                Text(annotated,modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
            }
        }
    }
    model.failure?.takeUnless { it == Failure.INVALID }?.let { failure ->
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(stringResource(failure.resource()),color=MaterialTheme.colorScheme.onErrorContainer)
                if (failure == Failure.EXHAUSTED) {
                    model.attemptFailures.forEach { (source,reason) -> Text(source.label + ": " + stringResource(reason.resource())) }
                    TextButton(onClick=settings) { Text(stringResource(R.string.edit_chain)) }
                    TextButton(onClick={model.get(true)}) { Text(stringResource(R.string.refresh)) }
                }
                if(failure == Failure.KEY || failure == Failure.KEY_STORAGE || failure == Failure.AUTH) {
                    TextButton(onClick=settings) { Text(stringResource(R.string.settings)) }
                }
            }
        }
    }
    if(model.historyError) HistoryWarning(model)
    if(result != null) {
        var showTimed by rememberSaveable(result.id,result.provider.name,result.created) { mutableStateOf(false) }
        val timedText=remember(result) { result.usableTimedText() }
        val timingAvailable=timedText!=null
        val timingUnknown=!timingAvailable && !result.timingAbsent
        val timed=showTimed && (timingAvailable || timingUnknown)
        val preview=if(timed) timedText else result.plain
        val pages=remember(preview) { preview?.let {transcriptPages(it)} ?: listOf("") }
        var page by rememberSaveable(result.id, result.provider.name, result.created, timed) { mutableIntStateOf(0) }
        val index = page.coerceIn(pages.indices)
        var readerTop by remember { mutableIntStateOf(0) }
        val selectPage: (Int) -> Unit = { next ->
            page = next
            scope.launch { scroll.scrollTo(readerTop.coerceIn(0,scroll.maxValue)) }
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            var editing by remember(result.id,result.provider.name) { mutableStateOf(false) }
            var draft by remember(result.id,result.provider.name) { mutableStateOf("") }
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={draft=result.displayTitle;editing=true},enabled=!model.historyReadFailed) {
                    Icon(painterResource(R.drawable.ic_edit),stringResource(R.string.edit_video_title),modifier=Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(displayVideoTitle(result),modifier=Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.headlineSmall.copy(fontWeight=FontWeight.SemiBold))
            }
            if(editing) AlertDialog(onDismissRequest={editing=false},
                title={Text(stringResource(R.string.edit_video_title))},
                text={Column { OutlinedTextField(draft,{draft=it.take(500)},label={Text(stringResource(R.string.video_title))},modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={model.editTitle(result,null); editing=false}) {Text(stringResource(R.string.reset_video_title))} }},
                confirmButton={TextButton(onClick={model.editTitle(result,draft);editing=false},enabled=draft.isNotBlank()) {Text(stringResource(R.string.save))}},
                dismissButton={TextButton(onClick={editing=false}) {Text(stringResource(R.string.cancel))}})
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    SupportingText(result.provider.label + (result.language?.let { " · " + it } ?: ""))
                    historyTimestamp(result.created)?.let { SupportingText(stringResource(R.string.retrieved_date,it)) }
                }
                TextButton(onClick={model.get(true)},enabled=!model.busy && !savingKey) {
                    Icon(painterResource(R.drawable.ic_refresh),null,modifier=Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp));Text(stringResource(R.string.refresh))
                }
            }
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected=!timed,onClick={showTimed=false},shape=SegmentedButtonDefaults.itemShape(0,2)) {
                    Text(stringResource(R.string.format_plain),textAlign=TextAlign.Center)
                }
                SegmentedButton(selected=timed,onClick={showTimed=true},enabled=timingAvailable || timingUnknown,shape=SegmentedButtonDefaults.itemShape(1,2)) {
                    Text(stringResource(R.string.format_timed),textAlign=TextAlign.Center)
                }
            }
            if(!timingAvailable) SupportingText(stringResource(if(timingUnknown) R.string.timing_unknown else R.string.no_usable_timing))
            val canOutput=!model.busy && !preview.isNullOrBlank()
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                val copyTarget=result.copyTarget(timed,preview)
                key(copyTarget,model.busy) {
                    TranscriptCopyButton(copyTarget,copy,canOutput,Modifier.weight(1f).heightIn(min=48.dp))
                }
                OutlinedButton(onClick={export(result,timed)},modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=canOutput && model.exportStatus != ExportStatus.SAVING,contentPadding=PaddingValues(horizontal=6.dp,vertical=8.dp)) {
                    Text(stringResource(R.string.save),textAlign=TextAlign.Center)
                }
                OutlinedButton(onClick={share(result,timed)},modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=canOutput,contentPadding=PaddingValues(horizontal=6.dp,vertical=8.dp)) {
                    Text(stringResource(R.string.share_action),textAlign=TextAlign.Center)
                }
            }
        }
        if (pages.size > 1) {
            TranscriptPager(index,pages.size,selectPage,Modifier.onGloballyPositioned {
                readerTop = it.positionInParent().y.roundToInt().coerceAtLeast(0)
            })
        }
        if(preview==null) SupportingText(stringResource(R.string.timing_inspection_empty))
        else Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
            SelectionContainer {
                val timestampColor = MaterialTheme.colorScheme.onSurfaceVariant
                val pageText = pages[index]
                val styled = remember(pageText,timed,timestampColor) {
                    buildAnnotatedString {
                        append(pageText)
                        if (timed) timestampPrefix.findAll(pageText).forEach { match ->
                            addStyle(SpanStyle(color=timestampColor,fontFamily=FontFamily.Monospace,fontSize=13.sp,fontWeight=FontWeight.Medium),match.range.first,match.range.last+1)
                        }
                    }
                }
                Text(styled,modifier=Modifier.padding(16.dp),style=MaterialTheme.typography.bodyLarge.copy(lineHeight=25.sp))
            }
        }
        if (pages.size > 1) TranscriptPager(index,pages.size,selectPage)
    }
}

/** Feedback belongs to this result/format only; leaving the screen cancels its reset. */
@Composable
private fun TranscriptCopyButton(target: CopyTarget, copy: (String) -> Boolean, enabled: Boolean, modifier: Modifier) {
    var feedback by remember { mutableStateOf(CopyFeedback<CopyTarget>()) }
    val copied = feedback.target==target
    val token = feedback.generation
    val copyLabel = stringResource(R.string.copy_action)
    val copiedLabel = stringResource(R.string.copied)
    LaunchedEffect(token,copied) {
        if (copied) {
            delay(1400)
            feedback=feedback.expire(token)
        }
    }
    Button(
        onClick = { feedback=feedback.record(target,target.text?.let(copy)==true) },
        enabled = enabled,
        modifier = modifier.semantics {
            contentDescription = copyLabel
            if (copied) stateDescription = copiedLabel
            liveRegion = LiveRegionMode.Polite
        },
        contentPadding = PaddingValues(horizontal=6.dp,vertical=8.dp)
    ) {
        // Keep the text's normal footprint even while the checkmark is visible.
        Box(contentAlignment = Alignment.Center) {
            Text(copyLabel,textAlign=TextAlign.Center,modifier=Modifier.alpha(0f).clearAndSetSemantics {})
            Crossfade(targetState=copied,animationSpec=tween(180),label="copyFeedback",modifier=Modifier.clearAndSetSemantics {}) { success ->
                if (success) Icon(painterResource(R.drawable.ic_check),null,modifier=Modifier.size(18.dp))
                else Text(copyLabel,textAlign=TextAlign.Center)
            }
        }
    }
}

@Composable
private fun AttemptProgress(model: TranscriptModel) {
    val attempt = model.attempt
    if (attempt == null) {
        SupportingText(stringResource(R.string.loading))
        return
    }
    var elapsed by remember(attempt,model.attemptStartedMs) { mutableIntStateOf(0) }
    LaunchedEffect(attempt,model.attemptStartedMs) {
        while (true) {
            elapsed = ((android.os.SystemClock.elapsedRealtime()-model.attemptStartedMs)/1000).coerceAtLeast(0).toInt()
            delay(1000)
        }
    }
    SupportingText(stringResource(R.string.chain_attempt,attempt.first,model.attemptTotal,attempt.second.label))
    SupportingText(stringResource(R.string.attempt_elapsed,elapsed))
}

@Composable
private fun TranscriptPager(index: Int, count: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(stringResource(R.string.page_count,index + 1,count),style=MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { select(index - 1) }, enabled = index > 0,modifier=Modifier.weight(1f)) {
                Text(stringResource(R.string.previous_page),textAlign=TextAlign.Center)
            }
            OutlinedButton(onClick = { select(index + 1) }, enabled = index < count - 1,modifier=Modifier.weight(1f)) {
                Text(stringResource(R.string.next_page),textAlign=TextAlign.Center)
            }
        }
    }
}
