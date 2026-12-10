package io.github.lgg.youtubetranscript

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.core.view.WindowCompat
import android.app.Activity
import org.xmlpull.v1.XmlPullParser
import java.util.Locale
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity: AppCompatActivity() {
    private val model: TranscriptModel by viewModels()
    private var suggestClipboard = true
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suggestClipboard = savedInstanceState == null
        enableEdgeToEdge()
        if(savedInstanceState == null) handle(intent)
        setContent { TranscriptApp(model,::paste,::copy) }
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
            suggestClipboard = true
            if(hasWindowFocus()) suggest()
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) suggest() }
    private fun suggest() {
        if(!suggestClipboard) return
        suggestClipboard = false
        if(model.autoPaste && !model.busy) readClipboard()?.let { id ->
            if(model.input.isBlank()) model.setInputValue(Video.url(id))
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
    private fun copy(text: String) {
        val ok = runCatching { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.result),text)) }.isSuccess
        if(!ok || android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this,if(ok) R.string.copied else R.string.copy_error,Toast.LENGTH_SHORT).show()
    }
}

private val light = lightColorScheme(
    primary = Color(0xFF245A9A), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FC), onPrimaryContainer = Color(0xFF12385F),
    secondary = Color(0xFF4F627B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E9F2), onSecondaryContainer = Color(0xFF263B53),
    background = Color(0xFFF7F9FC), onBackground = Color(0xFF172331),
    surface = Color(0xFFF7F9FC), onSurface = Color(0xFF172331),
    surfaceVariant = Color(0xFFE4EAF2), onSurfaceVariant = Color(0xFF47566A),
    surfaceContainer = Color(0xFFEDF1F6), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE4EAF2), outline = Color(0xFF718096),
    outlineVariant = Color(0xFFC9D2DF)
)
private val dark = darkColorScheme(
    primary = Color(0xFFA8CBFF), onPrimary = Color(0xFF10355E),
    primaryContainer = Color(0xFF213F62), onPrimaryContainer = Color(0xFFDCE9FC),
    secondary = Color(0xFFB6C7DE), onSecondary = Color(0xFF23374D),
    secondaryContainer = Color(0xFF304257), onSecondaryContainer = Color(0xFFE0EAF9),
    background = Color(0xFF111923), onBackground = Color(0xFFE2E9F2),
    surface = Color(0xFF111923), onSurface = Color(0xFFE2E9F2),
    surfaceVariant = Color(0xFF293747), onSurfaceVariant = Color(0xFFBAC7D7),
    surfaceContainer = Color(0xFF1C2835), surfaceContainerLow = Color(0xFF17212D),
    surfaceContainerHigh = Color(0xFF253342), outline = Color(0xFF8A9BB0),
    outlineVariant = Color(0xFF3C4B5D)
)
private val appShapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp))
private fun Failure.resource() = when(this) {
    Failure.INVALID -> R.string.invalid; Failure.KEY -> R.string.missing_key; Failure.NETWORK -> R.string.network
    Failure.RESPONSE -> R.string.bad_response; Failure.AUTH -> R.string.unauthorized; Failure.QUOTA -> R.string.quota
    Failure.PAYMENT -> R.string.payment; Failure.MISSING -> R.string.no_captions; Failure.UNAVAILABLE -> R.string.unavailable
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptApp(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Unit) {
    val useDark = when(model.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val activity = LocalContext.current as? Activity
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
            TopAppBar(title = { Text(stringResource(when(screen) {"settings" -> R.string.settings; "history" -> R.string.history; else -> R.string.app_name}),style=MaterialTheme.typography.titleLarge) },
                navigationIcon = { if(screen != "main") TextButton(onClick={screen="main"}) { Text(stringResource(R.string.back)) } },
                actions = { if(screen=="main") {
                    TextButton(onClick={screen="history"}) { Text(stringResource(R.string.history), maxLines=1) }
                    TextButton(onClick={screen="settings"}) { Text(stringResource(R.string.settings), maxLines=1) }
                } })
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    when(screen) {
                        "settings" -> Settings(model)
                        "history" -> History(model) { model.open(it); screen="main" }
                        else -> MainScreen(model,paste,copy) { screen="settings" }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Unit,settings: () -> Unit) {
    val focus = LocalFocusManager.current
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
    } else {
        Button(onClick={focus.clearFocus(); model.get()},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=model.ready && Video.parse(model.input)!=null) { Text(stringResource(R.string.get)) }
    }
    model.failure?.let { failure ->
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(failure.resource()),color=MaterialTheme.colorScheme.onErrorContainer)
                if(failure == Failure.KEY || failure == Failure.AUTH) TextButton(onClick=settings) { Text(stringResource(R.string.settings)) }
            }
        }
    }
    if(model.historyError) Text(stringResource(R.string.history_error),color=MaterialTheme.colorScheme.error)
    val result = model.result
    if(result != null) {
        var showTimed by rememberSaveable(result.id,result.provider.name) { mutableStateOf(false) }
        HorizontalDivider()
        Text(result.provider.label,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        Text(result.title.ifBlank { stringResource(R.string.result) },style=MaterialTheme.typography.titleLarge.copy(fontWeight=FontWeight.SemiBold))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()) {
            Button(onClick={copy(result.plain)},modifier=Modifier.weight(1f).heightIn(min=48.dp)) { Text(stringResource(R.string.plain)) }
            OutlinedButton(onClick={result.timed?.let(copy)},enabled=result.timed!=null,modifier=Modifier.weight(1f).heightIn(min=48.dp)) { Text(stringResource(R.string.timed)) }
        }
        if(result.timed != null) Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.preview_timed),modifier=Modifier.weight(1f)); Switch(checked=showTimed,onCheckedChange={showTimed=it})
        } else Text(stringResource(R.string.no_timing),style=MaterialTheme.typography.bodySmall)
        Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
            val preview = if(showTimed) result.timed ?: result.plain else result.plain
            SelectionContainer { Text(preview.take(40000),modifier=Modifier.padding(16.dp),style=MaterialTheme.typography.bodyLarge.copy(lineHeight=25.sp)) }
            if(preview.length > 40000) Text(stringResource(R.string.preview_limit),modifier=Modifier.padding(16.dp),style=MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick={model.get(true)}) { Text(stringResource(R.string.refresh)) }
    } else if(!model.busy && model.failure == null) {
        HorizontalDivider()
        Text(stringResource(R.string.empty),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(model: TranscriptModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
        var saving by remember(provider) { mutableStateOf(false) }
        var loaded by remember(provider) { mutableStateOf(false) }
        LaunchedEffect(provider) { key = withContext(Dispatchers.IO) { model.storage.key(provider) }; loaded = true }
        OutlinedTextField(value=key,onValueChange={key=it},label={Text(provider.label)},placeholder={Text(stringResource(R.string.api_key))},
            visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=loaded && !saving,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        OutlinedButton(onClick={ saving=true; scope.launch {
            val value=key.trim()
            val ok=withContext(Dispatchers.IO) { model.storage.saveKey(provider,value) }
            Toast.makeText(context,if(ok) R.string.saved else R.string.key_error,Toast.LENGTH_SHORT).show(); saving=false
        } },enabled=loaded && !saving) { Text(stringResource(R.string.save)) }
    }
    HorizontalDivider()
    Text(stringResource(R.string.quick_access),style=MaterialTheme.typography.titleMedium)
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.auto_paste),modifier=Modifier.weight(1f)); Switch(checked=model.autoPaste,onCheckedChange=model::selectAutoPaste)
    }
    Text(stringResource(R.string.tile_help),style=MaterialTheme.typography.bodyMedium)
    if(android.os.Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick={
        val status = context.getSystemService(android.app.StatusBarManager::class.java)
        status.requestAddTileService(android.content.ComponentName(context,TranscriptTile::class.java),context.getString(R.string.app_name),android.graphics.drawable.Icon.createWithResource(context,R.drawable.ic_tile),context.mainExecutor) { }
    }) { Text(stringResource(R.string.add_tile)) }
    val widgets = android.appwidget.AppWidgetManager.getInstance(context)
    if(widgets.isRequestPinAppWidgetSupported) OutlinedButton(onClick={widgets.requestPinAppWidget(android.content.ComponentName(context,TranscriptWidget::class.java),null,null)}) { Text(stringResource(R.string.add_widget)) }
    Text(stringResource(R.string.privacy),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun History(model: TranscriptModel,open: (Transcript) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(stringResource(R.string.confirm_clear))},confirmButton={TextButton(onClick={model.delete(); confirm=false}) {Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={confirm=false}) {Text(stringResource(R.string.cancel))}})
    if(model.historyError) Text(stringResource(R.string.history_error),color=MaterialTheme.colorScheme.error)
    if(!model.ready) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if(model.history.isEmpty()) Text(stringResource(R.string.empty_history)) else {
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
