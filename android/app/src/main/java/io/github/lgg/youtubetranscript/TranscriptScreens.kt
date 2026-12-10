package io.github.lgg.youtubetranscript

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xmlpull.v1.XmlPullParser
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Locale

private fun Failure.resource() = when(this) {
    Failure.INVALID -> R.string.invalid; Failure.KEY -> R.string.missing_key; Failure.KEY_STORAGE -> R.string.key_read_error; Failure.NETWORK -> R.string.network
    Failure.RESPONSE -> R.string.bad_response; Failure.AUTH -> R.string.unauthorized; Failure.QUOTA -> R.string.quota
    Failure.PAYMENT -> R.string.payment; Failure.MISSING -> R.string.no_captions; Failure.UNAVAILABLE -> R.string.unavailable
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptApp(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Unit,export: (Transcript, Boolean) -> Unit) {
    val useDark = when(model.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val context = LocalContext.current
    val activity = context as? Activity
    LaunchedEffect(model.exportStatus) {
        val message = when (model.exportStatus) {
            ExportStatus.SAVED -> R.string.export_saved
            ExportStatus.ERROR -> R.string.export_error
            else -> null
        }
        if (message != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            model.resetExportStatus()
        }
    }
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }
    MaterialTheme(colorScheme=if(useDark) dark else light, shapes=appShapes) {
        var screen by rememberSaveable { mutableStateOf("main") }
        var seenEntry by remember { mutableIntStateOf(model.entryVersion) }
        LaunchedEffect(model.entryVersion) { if(seenEntry != model.entryVersion) { screen = "main"; seenEntry = model.entryVersion } }
        BackHandler(screen != "main") { screen = "main" }
        Scaffold(containerColor=MaterialTheme.colorScheme.background, topBar = {
            TopAppBar(title = { Text(stringResource(when(screen) {"settings" -> R.string.settings; "history" -> R.string.history; else -> R.string.app_name}),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis) },
                navigationIcon = { if(screen != "main") IconButton(onClick={screen="main"}) { Icon(painterResource(R.drawable.ic_back),stringResource(R.string.back)) } },
                actions = { if(screen=="main") {
                    IconButton(onClick={screen="history"}) { Icon(painterResource(R.drawable.ic_history),stringResource(R.string.history)) }
                    IconButton(onClick={screen="settings"}) { Icon(painterResource(R.drawable.ic_settings),stringResource(R.string.settings)) }
                } })
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),contentAlignment=Alignment.TopCenter) {
                val scroll = key(screen, model.entryVersion) { rememberScrollState() }
                Column(Modifier.widthIn(max=760.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    when(screen) {
                        "settings" -> Settings(model)
                        "history" -> History(model) { model.open(it); screen="main" }
                        else -> MainScreen(model,paste,copy,export,scroll) { screen="settings" }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Unit,export: (Transcript, Boolean) -> Unit,scroll: ScrollState,settings: () -> Unit) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.subtitle),style=MaterialTheme.typography.headlineMedium.copy(fontWeight=FontWeight.SemiBold, letterSpacing=(-0.6).sp))
    Text(stringResource(R.string.input_help),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(value=model.input,onValueChange=model::setInputValue,label={Text(stringResource(R.string.url))},singleLine=true,
        modifier=Modifier.fillMaxWidth(),trailingIcon={TextButton(onClick=paste) { Text(stringResource(R.string.paste)) }},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go),keyboardActions=KeyboardActions(onGo={ if(model.ready && !model.busy && Video.parse(model.input)!=null) { focus.clearFocus(); model.get() } }))
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.provider),style=MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(model.provider.label,modifier=Modifier.weight(1f)); Text(stringResource(R.string.choose_provider)) }
            DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) { Provider.entries.forEach { p -> DropdownMenuItem(text={Text(p.label)},onClick={model.selectProvider(p); expanded=false}) } }
        }
        Text(stringResource(if(model.provider == Provider.TUBE) R.string.experimental else R.string.provider_hint),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if(model.busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick=model::cancel,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
        Text(stringResource(R.string.loading))
    } else if (model.result == null) {
        Button(onClick={focus.clearFocus(); model.get()},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=model.ready && Video.parse(model.input)!=null) { Text(stringResource(R.string.get)) }
    }
    model.failure?.let { failure ->
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(failure.resource()),color=MaterialTheme.colorScheme.onErrorContainer)
                if(failure == Failure.KEY || failure == Failure.KEY_STORAGE || failure == Failure.AUTH) TextButton(onClick=settings) { Text(stringResource(R.string.settings)) }
            }
        }
    }
    if(model.historyError) HistoryWarning(model)
    val result = model.result
    if(result != null) {
        var showTimed by rememberSaveable(result.id,result.provider.name,result.created) { mutableStateOf(false) }
        HorizontalDivider()
        Text(result.provider.label,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        Text(result.title.ifBlank { stringResource(R.string.result) },style=MaterialTheme.typography.titleLarge.copy(fontWeight=FontWeight.SemiBold))
        Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()) {
            Button(onClick={copy(result.plain)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.plain)) }
            OutlinedButton(onClick={result.timed?.let(copy)},enabled=result.timed!=null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.timed)) }
        }
        if(result.timed != null) Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.preview_timed),modifier=Modifier.weight(1f)); Switch(checked=showTimed,onCheckedChange={showTimed=it})
        } else Text(stringResource(R.string.no_timing),style=MaterialTheme.typography.bodySmall)
        val preview = if (showTimed) result.timed ?: result.plain else result.plain
        val pages = remember(preview) { transcriptPages(preview) }
        var page by rememberSaveable(result.id, result.provider.name, result.created, showTimed) { mutableIntStateOf(0) }
        val index = page.coerceIn(pages.indices)
        var pagerTop by remember { mutableIntStateOf(0) }
        val selectPage: (Int) -> Unit = { next ->
            page = next
            scope.launch { scroll.scrollTo(pagerTop.coerceIn(0,scroll.maxValue)) }
        }
        if (pages.size > 1) {
            TranscriptPager(index,pages.size,selectPage,Modifier.onGloballyPositioned {
                pagerTop = it.positionInParent().y.roundToInt().coerceAtLeast(0)
            })
        }
        Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
            SelectionContainer { Text(pages[index],modifier=Modifier.padding(16.dp),style=MaterialTheme.typography.bodyLarge.copy(lineHeight=25.sp)) }
        }
        if (pages.size > 1) TranscriptPager(index,pages.size,selectPage)
        TextButton(onClick={export(result,showTimed && result.timed != null)},enabled=model.exportStatus != ExportStatus.SAVING) { Text(stringResource(R.string.export)) }
        TextButton(onClick={model.get(true)},enabled=!model.busy) { Text(stringResource(R.string.refresh)) }
    } else if(!model.busy && model.failure == null) {
        HorizontalDivider()
        Text(stringResource(R.string.empty),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TranscriptPager(index: Int, count: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { select(index - 1) }, enabled = index > 0) { Text(stringResource(R.string.previous_page)) }
        Text(stringResource(R.string.page_count,index + 1,count),style=MaterialTheme.typography.labelMedium)
        TextButton(onClick = { select(index + 1) }, enabled = index < count - 1) { Text(stringResource(R.string.next_page)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(model: TranscriptModel) {
    val context = LocalContext.current
    Text(stringResource(R.string.theme),style=MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf("system" to R.string.system,"light" to R.string.light,"dark" to R.string.dark).forEach { (value,label) ->
            FilterChip(selected=model.theme==value,onClick={model.selectTheme(value)},label={Text(stringResource(label))})
        }
    }
    Text(stringResource(R.string.language),style=MaterialTheme.typography.titleMedium)
    val locale = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languages = remember(context) { supportedLanguages(context) }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(selected=locale.isEmpty(),onClick={AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())},label={Text(stringResource(R.string.system))})
        languages.forEach { value ->
            val language = Locale.forLanguageTag(value)
            FilterChip(selected=locale==value,onClick={AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(value))},label={Text(language.getDisplayName(language).replaceFirstChar { it.titlecase(language) })})
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.keys),style=MaterialTheme.typography.titleMedium)
    Provider.entries.filter { it.requiresKey }.forEach { provider ->
        var key by remember(provider) { mutableStateOf("") }
        var confirmRemove by remember(provider) { mutableStateOf(false) }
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
        Text(provider.label,style=MaterialTheme.typography.titleSmall)
        Text(stringResource(if (stored) R.string.key_stored else R.string.key_not_stored),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value=key,onValueChange={key=it.take(4096)},label={Text(stringResource(R.string.api_key))},
            visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth(),
            enabled=model.ready && !saving,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        if (status == KeyStatus.ERROR) Text(stringResource(R.string.key_error),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        if (status == KeyStatus.SAVED || status == KeyStatus.REMOVED) Text(stringResource(if (status == KeyStatus.SAVED) R.string.saved else R.string.key_removed),style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={model.saveProviderKey(provider,key)},enabled=model.ready && !saving && validApiKey(key.trim())) { Text(stringResource(R.string.save)) }
            if (stored) TextButton(onClick={confirmRemove=true},enabled=!saving) { Text(stringResource(R.string.delete)) }
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.quick_access),style=MaterialTheme.typography.titleMedium)
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.auto_paste),modifier=Modifier.weight(1f)); Switch(checked=model.autoPaste,onCheckedChange=model::selectAutoPaste)
    }
    Text(stringResource(R.string.tile_help),style=MaterialTheme.typography.bodyMedium)
    if(android.os.Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick={
        val status = context.getSystemService(android.app.StatusBarManager::class.java)
        try {
            status.requestAddTileService(android.content.ComponentName(context,TranscriptTile::class.java),context.getString(R.string.app_name),android.graphics.drawable.Icon.createWithResource(context,R.drawable.ic_tile),context.mainExecutor) { result ->
                val message = when (result) {
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.tile_added
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.tile_already_added
                    else -> R.string.tile_not_added
                }
                Toast.makeText(context,message,Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context,R.string.tile_not_added,Toast.LENGTH_SHORT).show()
        }
    }) { Text(stringResource(R.string.add_tile)) }
    val widgets = android.appwidget.AppWidgetManager.getInstance(context)
    if(widgets.isRequestPinAppWidgetSupported) OutlinedButton(onClick={
        val requested = runCatching { widgets.requestPinAppWidget(android.content.ComponentName(context,TranscriptWidget::class.java),null,null) }.getOrDefault(false)
        if (!requested) Toast.makeText(context,R.string.widget_not_added,Toast.LENGTH_SHORT).show()
    }) { Text(stringResource(R.string.add_widget)) }
    Text(stringResource(R.string.privacy),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun History(model: TranscriptModel,open: (Transcript) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(stringResource(R.string.confirm_clear))},confirmButton={TextButton(onClick={model.delete(); confirm=false}) {Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={confirm=false}) {Text(stringResource(R.string.cancel))}})
    if(model.historyError) HistoryWarning(model)
    if(!model.ready) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if(model.history.isEmpty() && !model.historyError) Text(stringResource(R.string.empty_history)) else {
        TextButton(onClick={confirm=true}) { Text(stringResource(R.string.clear_history)) }
        model.history.forEach { item ->
            OutlinedCard(onClick={open(item)},modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(item.title.ifBlank { item.id },style=MaterialTheme.typography.titleMedium)
                    Text(item.provider.label,style=MaterialTheme.typography.labelMedium)
                    Text(item.plain.take(140),style=MaterialTheme.typography.bodySmall,maxLines=2)
                    TextButton(onClick={model.delete(item)}) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}

private fun supportedLanguages(context: Context): List<String> {
    val result = mutableListOf<String>()
    context.resources.getXml(R.xml.locales).use { parser ->
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")?.let(result::add)
            }
            parser.next()
        }
    }
    return result
}

@Composable
private fun HistoryWarning(model: TranscriptModel) {
    Text(stringResource(R.string.history_error),color=MaterialTheme.colorScheme.error)
    TextButton(onClick=model::retryHistory,enabled=model.ready) { Text(stringResource(R.string.retry_history)) }
}
