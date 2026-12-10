package io.github.lgg.youtubetranscript

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xmlpull.v1.XmlPullParser
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.Locale

private fun Failure.resource() = when(this) {
    Failure.INVALID -> R.string.invalid; Failure.KEY -> R.string.missing_key; Failure.KEY_STORAGE -> R.string.key_read_error; Failure.NETWORK -> R.string.network
    Failure.RESPONSE -> R.string.bad_response; Failure.AUTH -> R.string.unauthorized; Failure.QUOTA -> R.string.quota
    Failure.PAYMENT -> R.string.payment; Failure.MISSING -> R.string.no_captions; Failure.UNAVAILABLE -> R.string.unavailable
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptApp(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Unit,export: (Transcript, Boolean) -> Unit,share: (Transcript, Boolean) -> Unit) {
    val useDark = when(model.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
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
        var seenEntry by rememberSaveable { mutableIntStateOf(model.entryVersion) }
        LaunchedEffect(model.entryVersion) { if(seenEntry != model.entryVersion) { screen = "main"; seenEntry = model.entryVersion } }
        BackHandler(screen != "main") { screen = "main" }
        Scaffold(containerColor=MaterialTheme.colorScheme.background, topBar = {
            TopAppBar(colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background), title = { Text(stringResource(when(screen) {"settings" -> R.string.settings; "history" -> R.string.history; else -> R.string.app_name}),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis) },
                navigationIcon = { if(screen != "main") IconButton(onClick={screen="main"}) { Icon(painterResource(R.drawable.ic_back),stringResource(R.string.back)) } },
                actions = { if(screen=="main") {
                    IconButton(onClick={screen="history"}) { Icon(painterResource(R.drawable.ic_history),stringResource(R.string.history)) }
                    IconButton(onClick={screen="settings"}) { Icon(painterResource(R.drawable.ic_settings),stringResource(R.string.settings)) }
                } })
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),contentAlignment=Alignment.TopCenter) {
                val scroll = key(screen, model.entryVersion) { rememberScrollState() }
                Column(Modifier.widthIn(max=680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                    when(screen) {
                        "settings" -> Settings(model)
                        "history" -> History(model) { model.open(it); screen="main" }
                        else -> MainScreen(model,paste,copy,export,share,scroll) { screen="settings" }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun SupportingText(value: String) {
    Text(value,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainScreen(
    model: TranscriptModel,
    paste: () -> Unit,
    copy: (String) -> Unit,
    export: (Transcript, Boolean) -> Unit,
    share: (Transcript, Boolean) -> Unit,
    scroll: ScrollState,
    settings: () -> Unit
) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val videoId = remember(model.input) { Video.parse(model.input) }
    val savingKey = model.keyStatuses[model.provider] == KeyStatus.SAVING
    val canGet = model.ready && !model.busy && !savingKey && model.input.isNotBlank()
    val result = model.result
    var editSource by rememberSaveable(result?.id,result?.provider?.name,model.entryVersion) { mutableStateOf(result == null) }
    if (result == null || editSource) {
        if (result == null) Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.subtitle),modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.headlineMedium.copy(fontWeight=FontWeight.SemiBold))
            SupportingText(stringResource(R.string.input_help))
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value=model.input,onValueChange=model::setInputValue,label={Text(stringResource(R.string.url))},
                isError=model.failure==Failure.INVALID,
                singleLine=true,modifier=Modifier.fillMaxWidth(),
                trailingIcon={TextButton(onClick=paste) { Text(stringResource(R.string.paste)) }},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go),
                keyboardActions=KeyboardActions(onGo={ if(canGet) { focus.clearFocus(); model.get() } })
            )
            Text(stringResource(R.string.provider),style=MaterialTheme.typography.labelLarge)
            var expanded by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                    Text(model.provider.label,modifier=Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.choose_provider),style=MaterialTheme.typography.labelMedium)
                }
                DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                    Provider.entries.forEach { provider ->
                        DropdownMenuItem(
                            text={Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                Text(provider.label)
                                Text(stringResource(if(provider.requiresKey) R.string.api_key else R.string.experimental),style=MaterialTheme.typography.bodySmall)
                            }},
                            onClick={model.selectProvider(provider);expanded=false}
                        )
                    }
                }
            }
            SupportingText(stringResource(if(model.provider == Provider.TUBE) R.string.experimental else R.string.provider_hint))
            if (model.ready && model.provider.requiresKey && model.storedKeys[model.provider] != true && model.result == null) {
                TextButton(onClick=settings) { Text(stringResource(R.string.missing_key)) }
            }
            if(model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.loading),style=MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick=model::cancel,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.cancel)) }
            } else if (model.result == null) {
                Button(
                    onClick={focus.clearFocus(); model.get()},
                    modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=canGet
                ) { Text(stringResource(R.string.get)) }
            } else if (videoId != null) {
                TextButton(onClick={editSource=false;focus.clearFocus()},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.done_editing)) }
            }
        }
    }
    if (model.busy && result != null && !editSource) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick=model::cancel) { Text(stringResource(R.string.cancel)) }
    }
    model.failure?.let { failure ->
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(stringResource(failure.resource()),color=MaterialTheme.colorScheme.onErrorContainer)
                if(failure == Failure.KEY || failure == Failure.KEY_STORAGE || failure == Failure.AUTH) {
                    TextButton(onClick=settings) { Text(stringResource(R.string.settings)) }
                }
            }
        }
    }
    if(model.historyError) HistoryWarning(model)
    if(result != null) {
        var showTimed by rememberSaveable(result.id,result.provider.name,result.created) { mutableStateOf(false) }
        val timed = showTimed && result.timed != null
        val preview = if (timed) result.timed ?: result.plain else result.plain
        val pages = remember(preview) { transcriptPages(preview) }
        var page by rememberSaveable(result.id, result.provider.name, result.created, timed) { mutableIntStateOf(0) }
        val index = page.coerceIn(pages.indices)
        var readerTop by remember { mutableIntStateOf(0) }
        val selectPage: (Int) -> Unit = { next ->
            page = next
            scope.launch { scroll.scrollTo(readerTop.coerceIn(0,scroll.maxValue)) }
        }
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(result.title.ifBlank { result.id },modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.headlineSmall.copy(fontWeight=FontWeight.SemiBold))
            SupportingText(result.provider.label)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(!editSource) TextButton(onClick={editSource=true;scope.launch { scroll.scrollTo(0) }}) {
                    Text(stringResource(R.string.change_source))
                }
                TextButton(onClick={model.get(true)},enabled=!model.busy && !savingKey) {
                    Text(stringResource(R.string.refresh))
                }
            }
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if (result.timed != null) {
                Text(stringResource(R.string.text_format),style=MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected=!timed,onClick={showTimed=false},label={Text(stringResource(R.string.format_plain))})
                    FilterChip(selected=timed,onClick={showTimed=true},label={Text(stringResource(R.string.format_timed))})
                }
            } else SupportingText(stringResource(R.string.no_timing))
            Button(onClick={copy(preview)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(stringResource(if(timed) R.string.timed else R.string.plain))
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick={share(result,timed)},modifier=Modifier.heightIn(min=48.dp)) {
                    Text(stringResource(R.string.share))
                }
                OutlinedButton(onClick={export(result,timed)},modifier=Modifier.heightIn(min=48.dp),enabled=model.exportStatus != ExportStatus.SAVING) {
                    Text(stringResource(R.string.export))
                }
            }
        }
        if (pages.size > 1) {
            TranscriptPager(index,pages.size,selectPage,Modifier.onGloballyPositioned {
                readerTop = it.positionInParent().y.roundToInt().coerceAtLeast(0)
            })
        }
        Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
            SelectionContainer {
                Text(pages[index],modifier=Modifier.padding(18.dp),style=MaterialTheme.typography.bodyLarge.copy(lineHeight=26.sp))
            }
        }
        if (pages.size > 1) TranscriptPager(index,pages.size,selectPage)
    }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(model: TranscriptModel) {
    val context = LocalContext.current
    SectionCard {
        Text(stringResource(R.string.theme),style=MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("system" to R.string.system,"light" to R.string.light,"dark" to R.string.dark).forEach { (value,label) ->
                FilterChip(selected=model.theme==value,onClick={model.selectTheme(value)},label={Text(stringResource(label))})
            }
        }
        HorizontalDivider()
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
    }
    Text(stringResource(R.string.keys),modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.titleMedium)
    SupportingText(stringResource(R.string.keys_intro))
    Provider.entries.filter { it.requiresKey }.forEach { provider ->
        key(provider) { ProviderKeyCard(model,provider) }
    }
    Text(stringResource(R.string.quick_access),modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.titleMedium)
    SectionCard {
        Row(
            Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
                value=model.autoPaste,role=Role.Switch,onValueChange=model::selectAutoPaste
            ),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.auto_paste),style=MaterialTheme.typography.titleSmall)
                SupportingText(stringResource(R.string.auto_paste_hint))
            }
            Switch(checked=model.autoPaste,onCheckedChange=null)
        }
        HorizontalDivider()
        SupportingText(stringResource(R.string.tile_help))
        if(android.os.Build.VERSION.SDK_INT >= 33) OutlinedButton(
            onClick={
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
            },modifier=Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.add_tile),textAlign=TextAlign.Center) }
        val widgets = android.appwidget.AppWidgetManager.getInstance(context)
        if(widgets.isRequestPinAppWidgetSupported) OutlinedButton(onClick={
            val requested = runCatching { widgets.requestPinAppWidget(android.content.ComponentName(context,TranscriptWidget::class.java),null,null) }.getOrDefault(false)
            if (!requested) Toast.makeText(context,R.string.widget_not_added,Toast.LENGTH_SHORT).show()
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_widget),textAlign=TextAlign.Center) }
    }
    SectionCard {
        Text(stringResource(R.string.privacy_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.privacy))
        Text(stringResource(R.string.app_version,BuildConfig.VERSION_NAME),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderKeyCard(model: TranscriptModel,provider: Provider) {
    val context = LocalContext.current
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
        SupportingText(stringResource(if (stored) R.string.key_stored else R.string.key_not_stored))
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
            TextButton(onClick={
                val opened = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(provider.website))) }.isSuccess
                if (!opened) Toast.makeText(context,R.string.browser_error,Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.provider_website)) }
        }
    }
}

@Composable
private fun History(model: TranscriptModel,open: (Transcript) -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Transcript?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM,locale) }
    if(confirmClear) AlertDialog(
        onDismissRequest={confirmClear=false},title={Text(stringResource(R.string.confirm_clear))},
        confirmButton={TextButton(onClick={model.delete();confirmClear=false;search=""}) {Text(stringResource(R.string.delete))}},
        dismissButton={TextButton(onClick={confirmClear=false}) {Text(stringResource(R.string.cancel))}}
    )
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest={pendingDelete=null},title={Text(stringResource(R.string.confirm_delete_item))},
            text={Text(item.title.ifBlank { item.id })},
            confirmButton={TextButton(onClick={model.delete(item);pendingDelete=null}){Text(stringResource(R.string.delete))}},
            dismissButton={TextButton(onClick={pendingDelete=null}){Text(stringResource(R.string.cancel))}}
        )
    }
    if(model.historyError) HistoryWarning(model)
    if(!model.ready) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if(model.history.isEmpty()) {
        SectionCard {
            Text(stringResource(R.string.empty_history),style=MaterialTheme.typography.titleMedium)
            SupportingText(stringResource(R.string.history_hint))
        }
    } else {
        OutlinedTextField(
            value=search,onValueChange={search=it.take(120)},label={Text(stringResource(R.string.history_search))},
            singleLine=true,modifier=Modifier.fillMaxWidth(),
            trailingIcon={if(search.isNotEmpty()) TextButton(onClick={search=""}){Text(stringResource(R.string.clear_search))}}
        )
        val allItems = model.history
        val items by produceState(initialValue=allItems,allItems,search) {
            value = withContext(Dispatchers.Default) { filterHistory(allItems,search) }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.history_count,items.size,model.history.size),modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick={confirmClear=true}) { Text(stringResource(R.string.clear_history)) }
        }
        if(items.isEmpty()) SupportingText(stringResource(R.string.history_no_match))
        items.forEach { item ->
            key(item.id,item.provider) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier.weight(1f).clickable(role=Role.Button,onClickLabel=stringResource(R.string.open_transcript)) { open(item) }.padding(vertical=10.dp),
                        verticalArrangement=Arrangement.spacedBy(4.dp)
                    ) {
                        Text(item.title.ifBlank { item.id },style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(item.provider.label + " · " + dateFormat.format(Date(item.created)),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(item.plain.take(180),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                    }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick={menu=true}) {
                            Icon(painterResource(R.drawable.ic_more),stringResource(R.string.history_actions))
                        }
                        DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                            DropdownMenuItem(text={Text(stringResource(R.string.delete))},onClick={menu=false;pendingDelete=item})
                        }
                    }
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when(this) {
    is Activity -> this
    is ContextWrapper -> if(baseContext === this) null else baseContext.findActivity()
    else -> null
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
