package io.github.lgg.youtubetranscript

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun History(model: TranscriptModel,copy: (String)->Boolean,open: (Transcript) -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var feedback by remember { mutableStateOf(CopyFeedback<CopyTarget>()) }
    val token=feedback.generation
    val active=feedback.target!=null
    val copiedLabel=stringResource(R.string.copied)
    val copyLabel=stringResource(R.string.copy_transcript)
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM,locale) }
    LaunchedEffect(token,active) { if(active) {delay(1400);feedback=feedback.expire(token)} }
    if(confirmClear) AlertDialog(
        onDismissRequest={confirmClear=false},title={Text(stringResource(R.string.move_all_trash))},
        text={Text(stringResource(R.string.trash_restore_hint))},
        confirmButton={TextButton(onClick={model.delete();confirmClear=false;search=""}) {Text(stringResource(R.string.move_to_trash))}},
        dismissButton={TextButton(onClick={confirmClear=false}) {Text(stringResource(R.string.cancel))}}
    )
    val allItems=model.history
    val filteredItems by key(allItems,search) {
        produceState<List<Transcript>?>(initialValue=null) {
            value=withContext(Dispatchers.Default){filterHistory(allItems,search)}
        }
    }
    LazyColumn(Modifier.widthIn(max=680.dp).fillMaxWidth().fillMaxHeight(),contentPadding=PaddingValues(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(model.historyError) item { Column { HistoryWarning(model) } }
        if(!model.ready) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if(allItems.isEmpty()) item { SupportingText(stringResource(R.string.empty_history)) }
        else {
            item {
                OutlinedTextField(value=search,onValueChange={search=it.take(120)},label={Text(stringResource(R.string.history_search))},
                    singleLine=true,modifier=Modifier.fillMaxWidth(),
                    trailingIcon={if(search.isNotEmpty()) CompactIcon(R.drawable.ic_clear,R.string.clear_search){search=""}})
            }
            item {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(stringResource(R.string.history_count,filteredItems?.size ?: 0,allItems.size),modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick={confirmClear=true},enabled=!model.historyReadFailed && !model.historyRetrying) { Text(stringResource(R.string.move_all_trash)) }
                }
            }
            if(filteredItems==null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if(filteredItems.orEmpty().isEmpty()) item { SupportingText(stringResource(R.string.history_no_match)) }
        }
        items(filteredItems.orEmpty(),key={it.id+"|"+it.provider.name}) { item ->
            val target=item.copyTarget(false,item.plain)
            val copied=feedback.target==target
            val state=rememberSwipeToDismissBoxState(confirmValueChange={ value ->
                if(value==SwipeToDismissBoxValue.EndToStart && !model.historyReadFailed && !model.historyRetrying) model.delete(item)
                false
            })
            SwipeToDismissBox(state=state,enableDismissFromStartToEnd=false,enableDismissFromEndToStart=!model.historyReadFailed && !model.historyRetrying,
                backgroundContent={
                    Box(Modifier.fillMaxSize().background(if(state.dismissDirection==SwipeToDismissBoxValue.EndToStart) Color(0xFFD9333E) else Color.Transparent,MaterialTheme.shapes.medium).padding(horizontal=20.dp),contentAlignment=Alignment.CenterEnd) {
                        if(state.dismissDirection==SwipeToDismissBoxValue.EndToStart) Icon(painterResource(R.drawable.ic_trash),stringResource(R.string.move_to_trash),tint=Color.White)
                    }
                }) {
                Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Surface(color=MaterialTheme.colorScheme.surfaceContainerHigh,shape=MaterialTheme.shapes.medium) {
                            IconButton(onClick={feedback=feedback.record(target,copy(item.plain))},
                                modifier=Modifier.semantics {
                                    contentDescription=copyLabel
                                    if(copied) stateDescription=copiedLabel
                                    liveRegion=LiveRegionMode.Polite
                                }) {
                                // Keep one fixed icon footprint; Compose transitions use the system motion duration scale.
                                Crossfade(targetState=copied,animationSpec=tween(180),label="historyCopyFeedback") { success ->
                                    Icon(painterResource(if(success) R.drawable.ic_check else R.drawable.ic_copy),null,modifier=Modifier.size(24.dp),tint=if(success) Color(0xFF21874A) else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                        Column(Modifier.weight(1f).clickable {open(item)}.padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(displayVideoTitle(item),style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(item.plain.take(180),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(item.provider.label+" · "+dateFormat.format(Date(item.created)),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        CompactIcon(R.drawable.ic_trash,R.string.move_to_trash,!model.historyReadFailed && !model.historyRetrying,MaterialTheme.colorScheme.error) {model.delete(item)}
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrashScreen(model: TranscriptModel) {
    var confirmEmpty by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<DeletedTranscript?>(null) }
    val locale=LocalConfiguration.current.locales[0]
    val dates=remember(locale){DateFormat.getDateInstance(DateFormat.MEDIUM,locale)}
    LaunchedEffect(Unit){model.expireTrash()}
    if(confirmEmpty || pending!=null) AlertDialog(onDismissRequest={confirmEmpty=false;pending=null},
        title={Text(stringResource(if(confirmEmpty) R.string.empty_trash_confirm else R.string.permanent_delete))},
        text={Text(stringResource(R.string.irreversible))},
        confirmButton={TextButton(onClick={model.removeTrash(if(confirmEmpty) null else pending?.id);confirmEmpty=false;pending=null}){Text(stringResource(R.string.delete),color=MaterialTheme.colorScheme.error)}},
        dismissButton={TextButton(onClick={confirmEmpty=false;pending=null}){Text(stringResource(R.string.cancel))}})
    LazyColumn(Modifier.widthIn(max=680.dp).fillMaxWidth().fillMaxHeight(),contentPadding=PaddingValues(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(model.historyError) item { Column {HistoryWarning(model)} }
        if(model.trash.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(32.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_trash),null,modifier=Modifier.size(42.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.trash_empty),style=MaterialTheme.typography.titleMedium)
            }
        } else {
            item { TextButton(onClick={confirmEmpty=true},enabled=!model.historyReadFailed && !model.historyRetrying,modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.empty_trash),color=MaterialTheme.colorScheme.error)} }
            items(model.trash,key={it.id}) { entry ->
                SectionCard {
                    Text(displayVideoTitle(entry.transcript),style=MaterialTheme.typography.titleSmall)
                    Text(entry.transcript.plain.take(180),maxLines=2,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.deleted_date,dates.format(Date(entry.deletedAt))),style=MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={model.restoreTrash(entry.id)},enabled=!model.historyReadFailed && !model.historyRetrying) { Text(stringResource(R.string.restore)) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick={pending=entry},enabled=!model.historyReadFailed && !model.historyRetrying) { Text(stringResource(R.string.permanent_delete),color=MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        item {SupportingText(stringResource(R.string.trash_retention_hint))}
    }
}
