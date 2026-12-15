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
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.Locale

private fun Failure.resource() = when(this) {
    Failure.INVALID -> R.string.invalid; Failure.KEY -> R.string.missing_key; Failure.KEY_STORAGE -> R.string.key_read_error; Failure.NETWORK -> R.string.network
    Failure.RESPONSE -> R.string.bad_response; Failure.AUTH -> R.string.unauthorized; Failure.QUOTA -> R.string.quota
    Failure.PAYMENT -> R.string.payment; Failure.MISSING -> R.string.no_captions; Failure.UNAVAILABLE -> R.string.unavailable
    Failure.TIMEOUT -> R.string.provider_timeout; Failure.EXHAUSTED -> R.string.chain_exhausted
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptApp(model: TranscriptModel,paste: () -> Unit,copy: (String) -> Boolean,export: (Transcript, Boolean) -> Unit,share: (Transcript, Boolean) -> Unit, onMain: (Boolean) -> Unit, clearInput: () -> Unit, suppressClipboard: () -> Unit) {
    val useDark = when(model.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val mainFocus = LocalFocusManager.current
    val mainKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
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
        val screenState=rememberSaveableStateHolder()
        var screen by rememberSaveable { mutableStateOf("main") }
        var guideReturn by rememberSaveable { mutableStateOf("main") }
        var seenEntry by rememberSaveable { mutableIntStateOf(model.entryVersion) }
        LaunchedEffect(model.entryVersion) { if(seenEntry != model.entryVersion) { screen = "main"; seenEntry = model.entryVersion } }
        LaunchedEffect(screen,model.ready) { onMain(screen == "main") }
        val roots=defaultNavigationOrder
        val navigation=model.navigation
        val tabRoutes=navigation.tabs
        val destinations=listOf(Triple("guide",R.string.setup_guide,R.drawable.ic_guide),Triple("main",R.string.transcript_tab,R.drawable.ic_transcript),Triple("history",R.string.history,R.drawable.ic_history),Triple("settings",R.string.settings,R.drawable.ic_settings))
        var providerReturn by rememberSaveable { mutableStateOf("settings") }
        var permissionsReturn by rememberSaveable { mutableStateOf("settings") }
        var requestedSetting by rememberSaveable { mutableStateOf<String?>(null) }
        val back = {
            screen = when {
                screen == "name" || screen == "icon" -> "settings"
                screen.startsWith("provider/") -> if(providerReturn=="settings") "settings" else "providers"
                screen == "providers" -> providerReturn
                screen == "permissions" -> permissionsReturn
                screen == "trash" -> "history"
                screen == "install" -> "guide"
                screen == "guide" -> guideReturn
                screen in listOf("appearance","quick","about") -> "settings"
                else -> "main"
            }
        }
        BackHandler(screen != "main",onBack=back)
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(model.brandingMessage) {
            model.brandingMessage?.let { message ->
                snackbar.showSnackbar(context.getString(message))
                model.clearBrandingMessage()
            }
        }
        val selectedTab=when {
            screen in roots -> screen
            screen=="trash" -> "history"
            screen=="install" || (screen=="permissions" && permissionsReturn=="guide") -> "guide"
            screen.startsWith("provider/") || screen=="providers" -> if(providerReturn=="main") "main" else "settings"
            else -> "settings"
        }
        Scaffold(containerColor=MaterialTheme.colorScheme.background,snackbarHost={SnackbarHost(snackbar)}, bottomBar={
            if(tabRoutes.isNotEmpty() && WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)==0) {
                Surface(color=MaterialTheme.colorScheme.surface) {
                    Column {
                        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(containerColor=MaterialTheme.colorScheme.surface,tonalElevation=0.dp,modifier=Modifier.heightIn(min=64.dp)) {
                            tabRoutes.mapNotNull { route -> destinations.firstOrNull { it.first==route } }.forEach { (route,label,icon) ->
                                NavigationBarItem(selected=selectedTab==route,onClick={
                                    mainFocus.clearFocus();mainKeyboard?.hide()
                                    if(route=="settings") providerReturn="settings"
                                    if(route=="guide") guideReturn="main"
                                    screen=route
                                },icon={Icon(painterResource(icon),if(navigation.showLabels) null else stringResource(label),modifier=Modifier.size(24.dp))},
                                    label=if(navigation.showLabels) ({Text(stringResource(label),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)}) else null,
                                    alwaysShowLabel=navigation.showLabels,colors=NavigationBarItemDefaults.colors(indicatorColor=MaterialTheme.colorScheme.surfaceContainerHigh))
                            }
                        }
                    }
                }
            }
        }, topBar = {
            CenterAlignedTopAppBar(colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background), title = {
                Text(if(screen=="main") stringResource(R.string.transcript_tab)
                    else if(screen.startsWith("provider/")) model.catalog.firstOrNull { it.name == screen.substringAfter("/") }?.label ?: stringResource(R.string.providers)
                    else stringResource(when(screen) {"settings" -> R.string.settings; "history" -> R.string.history; "trash" -> R.string.trash; "appearance" -> R.string.appearance; "name" -> R.string.display_title; "icon" -> R.string.app_icon; "permissions" -> R.string.permissions; "quick" -> R.string.quick_access; "guide" -> R.string.setup_guide; "install" -> R.string.guide_install_title; "providers" -> R.string.providers; "about" -> R.string.about; else -> R.string.app_name}),
                    style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            },navigationIcon={if(screen !in roots) IconButton(onClick=back) {Icon(painterResource(R.drawable.ic_back),stringResource(R.string.back))}},
            actions={
                if(screen=="history") IconButton(onClick={screen="trash"}) {Icon(painterResource(R.drawable.ic_trash),stringResource(R.string.trash))}
                navigation.headerRoutes(screen).forEach { route ->
                    val (_,label,icon)=destinations.first {it.first==route}
                    IconButton(onClick={mainFocus.clearFocus();mainKeyboard?.hide();if(route=="settings") providerReturn="settings";screen=route}) {
                        Icon(painterResource(icon),stringResource(label))
                    }
                }
            })
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().then(
                if(screen=="main" && model.result==null) Modifier.pointerInput(Unit) { detectTapGestures { mainFocus.clearFocus(); mainKeyboard?.hide() } } else Modifier
            ),contentAlignment=if(screen=="main" && model.result==null && !model.busy && model.failure==null) Alignment.Center else Alignment.TopCenter) {
                val scroll = key(screen, model.entryVersion) { rememberScrollState() }
                LaunchedEffect(scroll.isScrollInProgress) { if(screen=="main" && scroll.isScrollInProgress) { mainFocus.clearFocus(); mainKeyboard?.hide() } }
                if(screen=="history") History(model,copy) { suppressClipboard(); model.open(it); screen="main" }
                else if(screen=="trash") TrashScreen(model)
                else if(screen=="settings") screenState.SaveableStateProvider("settings") {
                    SettingsHome(model,requestedSetting=requestedSetting,consumeRequest={requestedSetting=null},open={providerReturn="settings"; permissionsReturn="settings"; if(it=="guide") guideReturn="settings"; screen=it},openProvider={providerReturn="settings"; screen="provider/"+it.name})
                }
                else key(screen) { Column(Modifier.widthIn(max=if(screen=="main" && model.result==null) 540.dp else 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    when(screen) {
                        "appearance" -> AppearanceSettings(model) { screen=it }
                        "name" -> NameSettings(model)
                        "icon" -> IconSettings(model)
                        "permissions" -> PermissionsScreen(model)
                        "quick" -> QuickSettings(model,{ permissionsReturn="quick"; screen="permissions" })
                        "guide" -> SetupGuide(model,openInstall={screen="install"}) { permissionsReturn="guide"; screen="permissions" }
                        "install" -> InstallationGuide()
                        "providers" -> ProviderSettings(model) { screen="provider/" + it.name }
                        "about" -> AboutSettings()
                        else -> if(screen.startsWith("provider/")) {
                            model.catalog.firstOrNull { it.name == screen.substringAfter("/") }?.let { ProviderDetail(model,it) }
                        } else MainScreen(model,paste,copy,export,share,scroll,clearInput,openCopySettings={
                            mainFocus.clearFocus(); mainKeyboard?.hide(); providerReturn="settings"; requestedSetting="copy"; screen="settings"
                        }) { providerReturn="main"; screen="providers" }
                    }
                } }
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

@OptIn(ExperimentalLayoutApi::class,ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(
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
    LaunchedEffect(model.result,model.busy) { if(model.result != null || model.busy) { focus.clearFocus(); keyboard?.hide() } }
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
                    TextButton(onClick={paste();focus.clearFocus();keyboard?.hide()},contentPadding=PaddingValues(horizontal=10.dp)) {
                        Icon(painterResource(R.drawable.ic_paste),null,modifier=Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.paste))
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
            Text(displayVideoTitle(result),modifier=Modifier.semantics { heading() },style=MaterialTheme.typography.headlineSmall.copy(fontWeight=FontWeight.SemiBold))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { SupportingText(result.provider.label + (result.language?.let { " · " + it } ?: "")) }
                TextButton(onClick={model.get(true)},enabled=!model.busy && !savingKey) {
                    Icon(painterResource(R.drawable.ic_refresh),null,modifier=Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp));Text(stringResource(R.string.refresh))
                }
            }
        }
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.text_format),style=MaterialTheme.typography.labelLarge)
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
                Button(onClick={preview?.let(copy)},enabled=canOutput,modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=6.dp,vertical=8.dp)) {
                    Text(stringResource(R.string.copy_action),textAlign=TextAlign.Center)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHome(model: TranscriptModel, requestedSetting:String?, consumeRequest:()->Unit, open: (String) -> Unit, openProvider: (Provider) -> Unit) {
    val context=LocalContext.current
    val configuration=LocalConfiguration.current
    val focus=LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val tabs=listOf(R.string.settings_general,R.string.settings_appearance,R.string.settings_features,R.string.providers)
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val holder=rememberSaveableStateHolder()
    LaunchedEffect(requestedSetting) {
        if(requestedSetting=="copy") { selected=2; query=""; target="copy"; consumeRequest() }
    }
    val systemLocales=(if(android.os.Build.VERSION.SDK_INT>=33) context.getSystemService(android.app.LocaleManager::class.java)?.systemLocales else null)
        ?: android.content.res.Resources.getSystem().configuration.locales
    val eligible=remember(context,configuration,systemLocales.toLanguageTags()) {
        val supported=supportedLanguages(context)
        val script:(Locale)->String={locale -> android.icu.util.ULocale.addLikelySubtags(android.icu.util.ULocale.forLocale(locale)).script}
        val activeTag=(0 until configuration.locales.size()).firstNotNullOfOrNull {index ->
            resolveSettingsLocale(supported,configuration.locales[index],script)
        } ?: supported.firstOrNull() ?: "en"
        eligibleSettingsLocales(supported,(0 until systemLocales.size()).map { systemLocales[it] },Locale.forLanguageTag(activeTag),script)
    }
    val catalog=model.catalog
    val index=remember(context,eligible,configuration,catalog) {
        val localContexts=eligible.map { tag ->
            context.createConfigurationContext(android.content.res.Configuration(configuration).apply {setLocale(Locale.forLanguageTag(tag))})
        }
        settingsEntries.map { entry ->
            val terms=localContexts.flatMap { localized ->
                (listOf(entry.label)+entry.keywords+tabs[entry.tab]).map { localized.getString(it) }
            }
            SearchDocument(entry.id,entry.tab,terms)
        } + catalog.map { provider -> SearchDocument("provider/"+provider.name,3,listOf(provider.label)) }
    }
    val matches=remember(query,selected,index) { rankSettings(query,selected,index) }
    BackHandler(query.isNotEmpty()) { query=""; focus.clearFocus(); keyboard?.hide() }
    Column(Modifier.widthIn(max=680.dp).fillMaxSize()) {
        OutlinedTextField(value=query,onValueChange={query=it.take(160)},label={Text(stringResource(R.string.settings_search))},
            modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp),singleLine=true,
            trailingIcon={if(query.isNotEmpty()) IconButton(onClick={query="";focus.clearFocus();keyboard?.hide()}){Icon(painterResource(R.drawable.ic_clear),stringResource(R.string.clear_search))}})
        ScrollableTabRow(selectedTabIndex=selected,edgePadding=12.dp) {
            tabs.forEachIndexed { index,label ->
                Tab(selected=selected==index,onClick={if(selected!=index) { target=null; selected=index }},text={Text(stringResource(label),maxLines=1)})
            }
        }
        if(query.isNotBlank()) {
            val resultScroll=rememberScrollState()
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(resultScroll).padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(matches.isEmpty()) SupportingText(stringResource(R.string.settings_no_results))
                matches.forEach { id ->
                    if(id.startsWith("provider/")) {
                        val provider=catalog.firstOrNull { "provider/"+it.name==id }
                        if(provider!=null) SettingsRow(provider.label,stringResource(R.string.providers)) {
                            query="";selected=3;focus.clearFocus();keyboard?.hide()
                            if(provider.isCustom) target="custom" else openProvider(provider)
                        }
                        return@forEach
                    }
                    val entry=settingsEntries.first { it.id==id }
                    val toggle=settingToggle(model,entry.id)
                    if(toggle!=null) {
                        Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(entry.label),style=MaterialTheme.typography.bodyLarge)
                                SupportingText(stringResource(tabs[entry.tab]))
                            }
                            val label=stringResource(entry.label)
                            Switch(checked=toggle.checked,onCheckedChange=toggle.update,enabled=toggle.enabled,modifier=Modifier.semantics {contentDescription=label})
                        }
                    } else SettingsRow(stringResource(entry.label),stringResource(tabs[entry.tab])) {
                        selected=entry.tab;target=entry.section;query="";focus.clearFocus();keyboard?.hide()
                        when(entry.id) { "guide" -> {target=null;open("guide")}; "diagnostics" -> {target=null;open("permissions")} }
                    }
                    HorizontalDivider()
                }
            }
        } else key(selected) { holder.SaveableStateProvider(selected) {
            val scroll=rememberScrollState()
            var targetY by remember(target) { mutableStateOf<Int?>(null) }
            var viewportY by remember { mutableStateOf<Float?>(null) }
            var copyY by remember { mutableStateOf<Float?>(null) }
            var pulseCopy by remember { mutableStateOf(false) }
            val topInset=with(LocalDensity.current) { 8.dp.toPx() }
            LaunchedEffect(target) {
                pulseCopy=false
                if(target=="copy") {
                    val y=snapshotFlow { val row=copyY; val top=viewportY; if(row!=null && top!=null) (row-top+scroll.value-topInset).roundToInt() else null }.first { it!=null }!!
                    scroll.animateScrollTo(y.coerceIn(0,scroll.maxValue),animationSpec=tween(450))
                    pulseCopy=true
                }
            }
            LaunchedEffect(target,targetY) {
                val y=targetY
                if(target!=null && y!=null) {
                    scroll.animateScrollTo(y.coerceIn(0,scroll.maxValue))
                    delay(1100)
                    target=null
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(MaterialTheme.colorScheme.background).onGloballyPositioned { viewportY=it.localToRoot(Offset.Zero).y }.verticalScroll(scroll).padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                val section: @Composable (String, @Composable ColumnScope.() -> Unit) -> Unit = { id,content ->
                    Column(Modifier.fillMaxWidth().onGloballyPositioned { if(target==id) targetY=it.positionInParent().y.roundToInt() }
                        .then(if(target==id) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh,MaterialTheme.shapes.large) else Modifier),
                        verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
                }
                when(selected) {
                    0 -> {
                        section("language") { SettingsHeading(R.string.language); LanguageSettings() }
                        section("guide") { SettingsHeading(R.string.setup_guide); SectionCard {
                            SettingsRow(stringResource(R.string.open_guide),"") {open("guide")}
                        } }
                        section("diagnostics") { SettingsHeading(R.string.permissions); SectionCard {
                            SettingsRow(stringResource(R.string.permissions_hint),"") {open("permissions")}
                        } }
                        section("history") { SettingsHeading(R.string.history); HistoryRetentionSettings(model) }
                        section("about") { SettingsHeading(R.string.about); SectionCard { AboutSettings() } }
                    }
                    1 -> {
                        section("theme") { SettingsHeading(R.string.settings_theme); ThemeSettings(model) }
                        section("name") { SettingsHeading(R.string.display_title); SectionCard { NameSettings(model) } }
                        section("icon") { SettingsHeading(R.string.app_icon); SectionCard { IconSettings(model) } }
                        section("navigation") { SettingsHeading(R.string.navigation); NavigationSettings(model) }
                    }
                    2 -> {
                        section("diagnostics") { SettingsHeading(R.string.permissions); SectionCard {
                            SettingsRow(stringResource(R.string.permissions_hint),"") {open("permissions")}
                        } }
                        section("automation") { SettingsHeading(R.string.settings_automation); SectionCard { AutomationSettings(model,highlightCopy=target=="copy",pulseCopy=pulseCopy,copyAnchor={copyY=it},onCopyChanged={target=null}) } }
                        section("integrations") { SettingsHeading(R.string.quick_access); QuickSettings(model,{open("permissions")},includeAutomation=false,showPermissions=false) }
                    }
                    3 -> ProviderSettings(model,anchor={id -> Modifier.onGloballyPositioned { if(target==id) targetY=it.positionInParent().y.roundToInt() }
                        .then(if(target==id) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh,MaterialTheme.shapes.medium) else Modifier)},open=openProvider)
                }
            }
        } }
    }
}

private data class SettingToggle(val checked:Boolean,val update:(Boolean)->Unit,val enabled:Boolean=true)
private fun settingToggle(model:TranscriptModel,id:String):SettingToggle? = when(id) {
    "paste" -> SettingToggle(model.autoPaste,model::selectAutoPaste)
    "fetch" -> SettingToggle(model.autoFetch,model::selectAutoFetch,model.autoPaste)
    "links" -> SettingToggle(model.automationLinks,model::selectAutomationLinks)
    "shares" -> SettingToggle(model.automationShares,model::selectAutomationShares)
    "copy" -> SettingToggle(model.automationCopy,model::selectAutomationCopy)
    "callbacks" -> SettingToggle(model.automationCallbacks,model::selectAutomationCallbacks)
    "background" -> SettingToggle(model.automationBackground,model::selectAutomationBackground)
    "plugins" -> SettingToggle(model.automationPlugins,model::selectAutomationPlugins)
    "labels" -> SettingToggle(model.navigation.showLabels,{model.selectNavigation(model.navigation.copy(showLabels=it))})
    "bar" -> SettingToggle(model.navigation.showBar,{model.selectNavigation(model.navigation.copy(showBar=it))})
    "chain" -> SettingToggle(model.chainEnabled,model::selectChainMode,model.ready && !model.busy)
    else -> null
}

private data class SettingEntry(val id:String,val tab:Int,val section:String,val label:Int,val keywords:List<Int> = emptyList())
private val settingsEntries=listOf(
    SettingEntry("language",0,"language",R.string.language,listOf(R.string.system,R.string.choose_language,R.string.settings_language_keywords)),
    SettingEntry("guide",0,"guide",R.string.setup_guide,listOf(R.string.open_guide,R.string.guide_install_title,R.string.guide_share_title)),
    SettingEntry("diagnostics",0,"diagnostics",R.string.permissions,listOf(R.string.permissions_hint,R.string.miui_permissions,R.string.internet_access,R.string.open_app_permissions)),
    SettingEntry("retention",0,"history",R.string.trash_retention,listOf(R.string.history,R.string.trash,R.string.trash_retention_hint)),
    SettingEntry("about",0,"about",R.string.about,listOf(R.string.version_label,R.string.star_github)),
    SettingEntry("privacy",0,"about",R.string.privacy_title,listOf(R.string.privacy)),
    SettingEntry("theme",1,"theme",R.string.settings_theme,listOf(R.string.light,R.string.dark,R.string.system,R.string.settings_theme_keywords)),
    SettingEntry("name",1,"name",R.string.display_title,listOf(R.string.custom_title,R.string.title_hint)),
    SettingEntry("icon",1,"icon",R.string.app_icon,listOf(R.string.import_icon,R.string.icon_hint,R.string.pin_shortcut)),
    SettingEntry("nav",1,"navigation",R.string.navigation,listOf(R.string.navigation_order,R.string.navigation_reset,R.string.navigation_minimum)),
    SettingEntry("labels",1,"navigation",R.string.navigation_labels),
    SettingEntry("bar",1,"navigation",R.string.navigation_bar),
    SettingEntry("paste",2,"automation",R.string.auto_paste,listOf(R.string.auto_paste_hint,R.string.paste,R.string.settings_clipboard_keywords)),
    SettingEntry("fetch",2,"automation",R.string.auto_fetch,listOf(R.string.auto_fetch_hint)),
    SettingEntry("links",2,"automation",R.string.automation_links,listOf(R.string.automation_links_hint)),
    SettingEntry("shares",2,"automation",R.string.automation_shares,listOf(R.string.automation_shares_hint)),
    SettingEntry("copy",2,"automation",R.string.automation_copy,listOf(R.string.automation_copy_hint,R.string.settings_clipboard_keywords)),
    SettingEntry("callbacks",2,"automation",R.string.automation_callbacks,listOf(R.string.automation_trusted_hint,R.string.automation_callbacks_hint)),
    SettingEntry("trusted",2,"automation",R.string.automation_trusted),
    SettingEntry("background",2,"automation",R.string.automation_background,listOf(R.string.automation_token_hint,R.string.automation_background_hint)),
    SettingEntry("token",2,"automation",R.string.automation_rotate_token,listOf(R.string.automation_show_token)),
    SettingEntry("plugins",2,"automation",R.string.automation_plugins,listOf(R.string.automation_plugin_hint,R.string.automation_actions_hint)),
    SettingEntry("revoke",2,"automation",R.string.automation_plugin_revoke),
    SettingEntry("tile",2,"integrations",R.string.add_tile,listOf(R.string.quick_actions_hint)),
    SettingEntry("widget",2,"integrations",R.string.add_widget,listOf(R.string.widget_manual)),
    SettingEntry("shortcut",2,"integrations",R.string.pin_shortcut),
    SettingEntry("profiles",3,"profiles",R.string.preset_label,listOf(R.string.new_chain,R.string.rename_chain,R.string.delete_chain,R.string.recommended_chain,R.string.settings_profile_keywords)),
    SettingEntry("chain",3,"chain",R.string.chain_enable,listOf(R.string.chain_title,R.string.chain_privacy)),
    SettingEntry("timeout",3,"chain",R.string.settings_timeout,listOf(R.string.single_timeout)),
    SettingEntry("order",3,"order",R.string.active_chain,listOf(R.string.available_providers,R.string.add_chain_provider,R.string.move_up,R.string.move_down)),
    SettingEntry("keys",3,"keys",R.string.keys,listOf(R.string.api_key,R.string.replace_key,R.string.keys_intro)),
    SettingEntry("custom",3,"custom",R.string.custom_providers,listOf(R.string.add_custom_provider,R.string.custom_endpoint,R.string.custom_parameter,R.string.custom_path,R.string.custom_name,R.string.custom_https,R.string.custom_send_id,R.string.custom_text_field,R.string.custom_start_field,R.string.custom_header,R.string.custom_bearer,R.string.custom_delete_key,R.string.custom_test,R.string.custom_delete))
)

@Composable
private fun HistoryRetentionSettings(model: TranscriptModel) {
    SectionCard {
        var expanded by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.trash_retention),modifier=Modifier.weight(1f))
                Text(retentionLabel(model.trashRetention))
                Icon(painterResource(R.drawable.ic_chevron),null,modifier=Modifier.size(18.dp))
            }
            DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                trashRetentionChoices.forEach { days -> DropdownMenuItem(text={Text(retentionLabel(days))},onClick={model.selectTrashRetention(days);expanded=false}) }
            }
        }
        SupportingText(stringResource(R.string.trash_retention_hint))
    }
}

@Composable
private fun NavigationSettings(model:TranscriptModel) {
    val prefs=model.navigation
    val destinations=mapOf("guide" to R.string.setup_guide,"main" to R.string.transcript_tab,"history" to R.string.history,"settings" to R.string.settings)
    SectionCard {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.navigation_bar),Modifier.weight(1f))
            Switch(prefs.showBar,{model.selectNavigation(prefs.copy(showBar=it))})
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.navigation_labels),Modifier.weight(1f))
            Switch(prefs.showLabels,{model.selectNavigation(prefs.copy(showLabels=it))})
        }
        HorizontalDivider()
        Text(stringResource(R.string.navigation_order),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.navigation_minimum))
        val rowHeight=with(LocalDensity.current){56.dp.toPx()}
        prefs.order.forEachIndexed { index,route -> key(route) {
            val label=stringResource(destinations.getValue(route))
            val currentModel by rememberUpdatedState(model)
            Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_drag_handle),stringResource(R.string.navigation_drag),Modifier.size(40.dp).pointerInput(route,rowHeight) {
                    var offset=0f
                    detectDragGesturesAfterLongPress(onDragStart={offset=0f},onDragEnd={offset=0f},onDragCancel={offset=0f}) { change,amount ->
                        change.consume()
                        offset+=amount.y
                        if(kotlin.math.abs(offset)>=rowHeight) {
                            val value=currentModel.navigation
                            val from=value.order.indexOf(route)
                            val next=(from+if(offset>0) 1 else -1).coerceIn(value.order.indices)
                            currentModel.selectNavigation(value.move(route,next))
                            offset=0f
                        }
                    }
                })
                Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                val visible=route in prefs.visible
                Checkbox(checked=visible,enabled=!visible || prefs.visible.size>2,
                    modifier=Modifier.semantics {contentDescription=label},onCheckedChange={model.selectNavigation(prefs.toggle(route,it))})
                CompactIcon(R.drawable.ic_up,R.string.move_up,index>0){model.selectNavigation(prefs.move(route,index-1))}
                CompactIcon(R.drawable.ic_down,R.string.move_down,index<prefs.order.lastIndex){model.selectNavigation(prefs.move(route,index+1))}
            }
        }}
        OutlinedButton(onClick={model.selectNavigation(NavigationPreferences())},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.navigation_reset))}
    }
}

@Composable
private fun SettingsHeading(title: Int, modifier:Modifier=Modifier) {
    Text(stringResource(title),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=modifier.padding(start=12.dp).semantics { heading() })
}

@Composable
private fun retentionLabel(days: Int): String = if(days==0) stringResource(R.string.never) else stringResource(R.string.retention_days,days)

@Composable
private fun AutomationSettings(model: TranscriptModel, highlightCopy:Boolean=false, pulseCopy:Boolean=false, copyAnchor:(Float)->Unit={}, onCopyChanged:()->Unit={}) {
    val pulse=remember { Animatable(0f) }
    LaunchedEffect(highlightCopy,pulseCopy) {
        pulse.snapTo(0f)
        if(highlightCopy && pulseCopy) repeat(3) {
            pulse.animateTo(1f,tween(350)); pulse.animateTo(0f,tween(350))
        }
    }
    val green=SwitchDefaults.colors(checkedTrackColor=Color(0xFF21874A),checkedThumbColor=Color.White)
    @Composable fun ToggleRow(label:Int,detail:Int,value:Boolean,update:(Boolean)->Unit,enabled:Boolean=true,modifier:Modifier=Modifier) {
        val name=stringResource(label)
        Row(modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(name,style=MaterialTheme.typography.bodyMedium)
                SupportingText(stringResource(detail))
            }
            Switch(checked=value,onCheckedChange=update,enabled=enabled,colors=green,modifier=Modifier.semantics { contentDescription=name })
        }
    }
    ToggleRow(R.string.auto_paste,R.string.auto_paste_hint,model.autoPaste,model::selectAutoPaste)
    HorizontalDivider()
    ToggleRow(R.string.auto_fetch,R.string.auto_fetch_hint,model.autoFetch,model::selectAutoFetch,enabled=model.autoPaste)
    val options=listOf(
        Triple(R.string.automation_links,model.automationLinks,model::selectAutomationLinks),
        Triple(R.string.automation_shares,model.automationShares,model::selectAutomationShares),
        Triple(R.string.automation_copy,model.automationCopy,model::selectAutomationCopy),
        Triple(R.string.automation_callbacks,model.automationCallbacks,model::selectAutomationCallbacks),
        Triple(R.string.automation_background,model.automationBackground,model::selectAutomationBackground),
        Triple(R.string.automation_plugins,model.automationPlugins,model::selectAutomationPlugins)
    )
    for((label,value,update) in options) {
        HorizontalDivider()
        val isCopy=label==R.string.automation_copy
        val detail=when(label) {
            R.string.automation_links -> R.string.automation_links_hint
            R.string.automation_shares -> R.string.automation_shares_hint
            R.string.automation_copy -> R.string.automation_copy_hint
            R.string.automation_callbacks -> R.string.automation_callbacks_hint
            R.string.automation_background -> R.string.automation_background_hint
            else -> R.string.automation_actions_hint
        }
        val highlight=if(isCopy && highlightCopy) Modifier.background(lerp(MaterialTheme.colorScheme.surfaceContainerHigh,MaterialTheme.colorScheme.primaryContainer,pulse.value),MaterialTheme.shapes.medium)
            .border(2.dp,MaterialTheme.colorScheme.primary.copy(alpha=0.65f+0.35f*pulse.value),MaterialTheme.shapes.medium).padding(8.dp) else Modifier
        ToggleRow(label,detail,value,{update(it); if(isCopy) onCopyChanged()},modifier=(if(isCopy) Modifier.onGloballyPositioned {copyAnchor(it.localToRoot(Offset.Zero).y)} else Modifier).then(highlight))
    }
    if(model.automationPlugins) {
        SupportingText(stringResource(R.string.automation_plugin_hint))
        TextButton(onClick=model::revokePlugins) { Text(stringResource(R.string.automation_plugin_revoke)) }
    }
    if(model.automationBackground) {
        var reveal by remember { mutableStateOf(false) }
        TextButton(onClick={reveal=!reveal}) { Text(stringResource(if(reveal) R.string.automation_hide_token else R.string.automation_show_token)) }
        if(reveal) SelectionContainer { Text(model.automationToken,style=MaterialTheme.typography.bodySmall) }
        TextButton(onClick={model.rotateAutomationToken(); reveal=false}) { Text(stringResource(R.string.automation_rotate_token)) }
        SupportingText(stringResource(R.string.automation_token_hint))
    }
    if(model.automationCallbacks) {
        OutlinedTextField(value=model.trustedCallbacks,onValueChange=model::updateTrustedCallbacks,
            modifier=Modifier.fillMaxWidth(),label={Text(stringResource(R.string.automation_trusted))},minLines=2,maxLines=5)
        SupportingText(stringResource(R.string.automation_trusted_hint))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeSettings(model:TranscriptModel) {
    SectionCard {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("system" to R.string.system,"light" to R.string.light,"dark" to R.string.dark).forEach { (value,label) ->
                FilterChip(selected=model.theme==value,onClick={model.selectTheme(value)},label={Text(stringResource(label))})
            }
        }
    }
}

@Composable
private fun LanguageSettings() {
    val context=LocalContext.current
    val current=AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languages=remember(context){supportedLanguages(context).distinct().sortedBy { Locale.forLanguageTag(it).getDisplayName(Locale.forLanguageTag(it)).lowercase(Locale.ROOT) }}
    var dialog by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun name(tag:String):String { val locale=Locale.forLanguageTag(tag); return locale.getDisplayName(locale).replaceFirstChar {it.titlecase(locale)} }
    SectionCard {
        ChoiceRow(stringResource(R.string.system),current.isEmpty()) {AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())}
        HorizontalDivider()
        SettingsRow(stringResource(R.string.choose_language),if(current.isEmpty()) "" else name(current)) {query="";dialog=true}
    }
    if(dialog) {
        val uiLocale=LocalConfiguration.current.locales[0]
        val term=query.trim()
        val filtered=languages.filter { tag -> val locale=Locale.forLanguageTag(tag); term.isEmpty() || name(tag).contains(term,true) || locale.getDisplayName(uiLocale).contains(term,true) || locale.getDisplayName(Locale.ENGLISH).contains(term,true) || tag.contains(term,true) }
        AlertDialog(onDismissRequest={dialog=false},title={Text(stringResource(R.string.choose_language))},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value=query,onValueChange={query=it.take(100)},label={Text(stringResource(R.string.search_languages))},singleLine=true,modifier=Modifier.fillMaxWidth())
                if(filtered.isEmpty()) SupportingText(stringResource(R.string.no_languages))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max=340.dp)) {
                    items(filtered,key={it}) { tag -> ChoiceRow(name(tag),current==tag) {
                        dialog=false; AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    } }
                }
            }
        },confirmButton={TextButton(onClick={dialog=false}) {Text(stringResource(R.string.cancel))}})
    }
}

@Composable
private fun AppearanceSettings(model:TranscriptModel,open:(String)->Unit) {
    ThemeSettings(model)
    LanguageSettings()
    SettingsRow(stringResource(R.string.display_title),model.displayTitle) {open("name")}
    SettingsRow(stringResource(R.string.app_icon),stringResource(model.brandIcon.title)) {open("icon")}
}

@Composable
private fun SettingsRow(title: String, detail: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=64.dp).clickable(role=Role.Button,onClick=open).padding(vertical=10.dp),
        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium)
            if(detail.isNotBlank()) SupportingText(detail)
        }
        Icon(painterResource(R.drawable.ic_chevron),null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NameSettings(model: TranscriptModel) {
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                val bitmap = model.customIcon
                if(model.brandIcon == BrandIcon.CUSTOM && bitmap != null) Image(bitmap.asImageBitmap(),null,modifier=Modifier.size(40.dp))
                else Image(painterResource(model.brandIcon.badge),null,modifier=Modifier.size(40.dp))
                Text(model.displayTitle,style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            }
        }
        listOf(DEFAULT_TITLE,FULL_TITLE,SHORT_TITLE).forEach { title ->
            ChoiceRow(title,model.displayTitle == title) { model.selectTitle(title) }
        }
        var custom by rememberSaveable(model.displayTitle) { mutableStateOf(if(model.displayTitle in listOf(DEFAULT_TITLE,FULL_TITLE,SHORT_TITLE)) "" else model.displayTitle) }
        OutlinedTextField(custom,{ custom=it.take(MAX_TITLE_LENGTH) },label={Text(stringResource(R.string.custom_title))},singleLine=true,modifier=Modifier.fillMaxWidth(),supportingText={ Text(stringResource(R.string.title_hint)) })
        OutlinedButton(onClick={model.selectTitle(custom)},enabled=custom.isNotBlank() && cleanTitle(custom)!=model.displayTitle) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
private fun IconSettings(model: TranscriptModel) {
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(model::importIcon) }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        var pending by remember { mutableStateOf<BrandIcon?>(null) }
        pending?.let { icon -> AlertDialog(onDismissRequest={pending=null},title={Text(stringResource(R.string.change_icon))},text={Text(stringResource(R.string.icon_restart_hint))},confirmButton={TextButton(onClick={pending=null;model.selectIcon(icon)}){Text(stringResource(R.string.apply_change))}},dismissButton={TextButton(onClick={pending=null}){Text(stringResource(R.string.cancel))}}) }
        BrandIcon.entries.forEach { icon ->
            if(icon != BrandIcon.CUSTOM || model.customIcon != null) {
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp).selectable(selected=model.brandIcon==icon,enabled=model.ready && !model.brandingBusy,role=Role.RadioButton,onClick={if(icon != model.brandIcon) pending=icon}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    val bitmap = model.customIcon
                    if(icon == BrandIcon.CUSTOM && bitmap != null) {
                        Image(bitmap.asImageBitmap(),null,modifier=Modifier.size(44.dp))
                    } else {
                        Image(painterResource(icon.badge),null,modifier=Modifier.size(44.dp))
                    }
                    Text(stringResource(icon.title),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                    RadioButton(selected=model.brandIcon==icon,onClick=null)
                }
            }
        }
        if(model.brandingBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick={chooser.launch("image/*")},enabled=model.ready && !model.brandingBusy,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_icon)) }
        SupportingText(stringResource(R.string.icon_hint))
        OutlinedButton(onClick=model::pinPersonalShortcut,modifier=Modifier.fillMaxWidth(),enabled=!model.brandingBusy) { Text(stringResource(R.string.pin_shortcut)) }
    }
}

@Composable
private fun ChoiceRow(label: String,selected: Boolean,onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=selected,role=Role.RadioButton,onClick=onClick),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
        RadioButton(selected=selected,onClick=null)
    }
}

@Composable
private fun QuickSettings(model: TranscriptModel, openPermissions: () -> Unit, includeAutomation: Boolean = true, showPermissions:Boolean=true) {
    val context = LocalContext.current
    SectionCard {
        if(includeAutomation) { AutomationSettings(model); HorizontalDivider() }
        SupportingText(stringResource(R.string.quick_actions_hint))
        OutlinedButton(onClick={
            requestTranscriptTile(context,model.displayTitle) { Toast.makeText(context,it,Toast.LENGTH_SHORT).show() }
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_tile),textAlign=TextAlign.Center) }
        val widgets = android.appwidget.AppWidgetManager.getInstance(context)
        OutlinedButton(enabled=widgets.isRequestPinAppWidgetSupported,onClick={
            if(!requestTranscriptWidget(context)) Toast.makeText(context,R.string.widget_not_added,Toast.LENGTH_SHORT).show()
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_widget),textAlign=TextAlign.Center) }
        if (!widgets.isRequestPinAppWidgetSupported) SupportingText(stringResource(R.string.widget_manual))
        OutlinedButton(onClick=model::pinPersonalShortcut,modifier=Modifier.fillMaxWidth(),enabled=accessSnapshot(context).shortcuts==true) { Text(stringResource(R.string.pin_shortcut)) }
    }
    if(showPermissions) SectionCard { SettingsRow(stringResource(R.string.permissions),stringResource(R.string.permissions_hint),openPermissions) }
}

@Composable
private fun SetupGuide(model: TranscriptModel, openInstall:()->Unit, openPermissions: () -> Unit) {
    val context = LocalContext.current
    SectionCard {
        Text(stringResource(R.string.guide_install_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_install_steps))
        OutlinedButton(onClick=openInstall,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_install_title)) }
    }
    SectionCard {
        Text(stringResource(R.string.guide_share_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_share_steps))
        OutlinedButton(onClick={
            val intent=Intent(Intent.ACTION_SEND).apply { type="text/plain"; putExtra(Intent.EXTRA_TEXT,Video.url("dQw4w9WgXcQ")) }
            context.startActivity(Intent.createChooser(intent,context.getString(R.string.share)))
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_test_share)) }
        OutlinedButton(onClick={
            val uri=Uri.Builder().scheme("youtubetranscript").authority("transcript").appendQueryParameter("url",Video.url("dQw4w9WgXcQ")).build()
            context.startActivity(Intent(Intent.ACTION_VIEW,uri,context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_test_link)) }
    }
    SectionCard {
        Text(stringResource(R.string.guide_quick_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.guide_quick_steps))
    }
    QuickSettings(model,openPermissions,includeAutomation=false)
}

@Composable
private fun InstallationGuide() {
    val context=LocalContext.current
    fun open(url:String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show() } }
    SectionCard {
        Text(stringResource(R.string.install_obtainium_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_obtainium_steps))
        SelectionContainer { Text("https://github.com/lgg/youtube-transcript-mobile",style=MaterialTheme.typography.bodySmall) }
        SelectionContainer { Text(stringResource(R.string.install_filters),style=MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick={open("https://lgg.github.io/youtube-transcript-mobile/?install=obtainium")},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.install_obtainium_action))}
    }
    SectionCard {
        Text(stringResource(R.string.install_manual_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_manual_steps))
        OutlinedButton(onClick={open("https://github.com/lgg/youtube-transcript-mobile/releases")},modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.install_releases_action))}
    }
    SectionCard {
        Text(stringResource(R.string.install_update_title),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.install_update_steps))
        Text(stringResource(R.string.version_label)+" · "+BuildConfig.VERSION_NAME,style=MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun chainProfileLabel(profile: ChainProfile): String =
    if(profile.name.isBlank()) stringResource(R.string.default_chain) else profile.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderSettings(model: TranscriptModel,anchor: @Composable (String)->Modifier = {Modifier},open: (Provider) -> Unit) {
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
        SupportingText(stringResource(if(model.chainEnabled) R.string.chain_privacy else R.string.single_timeout_hint))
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
private fun CompactIcon(drawable: Int,label: Int,enabled: Boolean=true,tint: Color=Color.Unspecified,action: ()->Unit) {
    IconButton(onClick=action,enabled=enabled,modifier=Modifier.size(40.dp)) {
        Icon(painterResource(drawable),stringResource(label),modifier=Modifier.size(19.dp),tint=if(!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha=0.25f) else if(tint==Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint)
    }
}

@Composable
private fun ProviderGroupLabel(index: Int) {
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
private fun ProviderDetail(model: TranscriptModel,provider: Provider) {
    if(provider.requiresKey) {
        SupportingText(stringResource(R.string.keys_intro))
        ProviderKeyCard(model,provider)
    } else {
        SupportingText(stringResource(if(provider.probeFailed) R.string.experimental_unavailable else R.string.experimental))
        if(provider==Provider.TRANSCRIPTION) SupportingText(stringResource(R.string.transcription_limit))
        if(provider==Provider.TRANSCRIBE) SupportingText(stringResource(R.string.transcribe_limit))
        if(provider==Provider.FREE) SupportingText(stringResource(R.string.free_limit))
        if(provider==Provider.DIGUARDIA) SupportingText(stringResource(R.string.diguardia_privacy))
        providerExtraInfo(provider)?.let { SupportingText(stringResource(it)) }
        ProviderWebsite(provider)
    }
}

@Composable
private fun PermissionsScreen(model: TranscriptModel) {
    val context = LocalContext.current
    val owner = context.findActivity() as? LifecycleOwner
    var snapshot by remember { mutableStateOf(accessSnapshot(context)) }
    DisposableEffect(owner,context) {
        val observer = LifecycleEventObserver { _,event -> if(event == Lifecycle.Event.ON_RESUME) snapshot = accessSnapshot(context) }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    fun status(supported: Boolean?): Int = when(supported) {
        true -> R.string.supported
        false -> R.string.unsupported
        null -> R.string.unknown_status
    }
    SupportingText(stringResource(R.string.access_intro))
    SectionCard {
        Text(stringResource(R.string.internet_access),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(if(snapshot.internet) R.string.access_granted else R.string.access_unavailable))
        HorizontalDivider()
        Text(stringResource(R.string.pin_shortcut),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(status(snapshot.shortcuts)))
        snapshot.pinned?.let { SupportingText(stringResource(R.string.pinned_count,it)) }
        OutlinedButton(onClick=model::pinPersonalShortcut,enabled=snapshot.shortcuts == true,modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_shortcut)) }
        HorizontalDivider()
        Text(stringResource(R.string.add_widget),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(status(snapshot.widgets)))
        snapshot.widgetCount?.let { SupportingText(stringResource(R.string.widget_count,it)) }
        OutlinedButton(enabled=snapshot.widgets==true,onClick={
            if(!requestTranscriptWidget(context)) Toast.makeText(context,R.string.widget_not_added,Toast.LENGTH_SHORT).show()
        },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_widget)) }
        HorizontalDivider()
        Text(stringResource(R.string.add_tile),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.tile_manual_check))
        OutlinedButton(onClick={requestTranscriptTile(context,model.displayTitle) { Toast.makeText(context,it,Toast.LENGTH_SHORT).show() }},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_tile)) }
    }
    if(snapshot.xiaomi) {
        Text(stringResource(R.string.miui_permissions),style=MaterialTheme.typography.titleMedium)
        SupportingText(stringResource(R.string.miui_help))
        SupportingText(stringResource(R.string.miui_widget_help))
        OutlinedButton(onClick={if(!openAppPermissions(context,true)) Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show()},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_miui_permissions)) }
    }
    OutlinedButton(onClick={
        if(!openAppPermissions(context,false)) Toast.makeText(context,R.string.settings_open_error,Toast.LENGTH_SHORT).show()
    },modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_app_permissions)) }
    TextButton(onClick={snapshot=accessSnapshot(context)},modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.refresh)) }
    SupportingText(stringResource(R.string.no_extra_permissions))
}

@Composable
private fun displayVideoTitle(item: Transcript): String =
    normalizedVideoTitle(item.title,item.id) ?: stringResource(R.string.video_fallback,item.id)

@Composable
private fun ProviderWebsite(provider: Provider) {
    val context = LocalContext.current
    TextButton(onClick={
        val opened = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(provider.website))) }.isSuccess
        if (!opened) Toast.makeText(context,R.string.browser_error,Toast.LENGTH_SHORT).show()
    }) { Text(stringResource(R.string.provider_website)) }
}

@Composable
private fun AboutSettings() {
    val context=LocalContext.current
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.version_label),Modifier.weight(1f)); Text(BuildConfig.VERSION_NAME,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/lgg/youtube-transcript-mobile"))) }.onFailure { Toast.makeText(context,R.string.browser_error,Toast.LENGTH_SHORT).show() } },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(R.drawable.ic_github),null,modifier=Modifier.size(24.dp))
        Text(stringResource(R.string.star_github),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Icon(painterResource(R.drawable.ic_chevron),null,modifier=Modifier.size(18.dp))
    }
    HorizontalDivider()
    Text(stringResource(R.string.privacy_title),style=MaterialTheme.typography.titleMedium)
    SupportingText(stringResource(R.string.privacy))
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
            ProviderWebsite(provider)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun History(model: TranscriptModel,copy: (String)->Boolean,open: (Transcript) -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var copied by remember { mutableStateOf<String?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM,locale) }
    LaunchedEffect(copied) { if(copied!=null) {delay(1400);copied=null} }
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
            val identity=item.id+"|"+item.provider.name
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
                            IconButton(onClick={if(copy(item.plain))copied=identity}) {
                                Icon(painterResource(if(copied==identity) R.drawable.ic_check else R.drawable.ic_copy),stringResource(R.string.copy_transcript),tint=if(copied==identity) Color(0xFF21874A) else MaterialTheme.colorScheme.onSurface)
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
private fun TrashScreen(model: TranscriptModel) {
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
    Text(stringResource(if(model.historyReadFailed) R.string.history_read_failed else R.string.history_error),color=MaterialTheme.colorScheme.error)
    TextButton(onClick=model::retryHistory,enabled=model.ready && !model.historyRetrying) { Text(stringResource(if(model.historyReadFailed) R.string.retry_read_history else R.string.retry_history)) }
}
