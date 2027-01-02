package io.github.lgg.youtubetranscript

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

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
                screen in listOf("appearance","quick","about","privacy") -> "settings"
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
                if(screen!="main" || model.result!=null) Text(if(screen=="main") stringResource(R.string.transcript_tab)
                    else if(screen.startsWith("provider/")) model.catalog.firstOrNull { it.name == screen.substringAfter("/") }?.label ?: stringResource(R.string.providers)
                    else stringResource(when(screen) {"settings" -> R.string.settings; "history" -> R.string.history; "trash" -> R.string.trash; "appearance" -> R.string.appearance; "name" -> R.string.display_title; "icon" -> R.string.app_icon; "permissions" -> R.string.permissions; "quick" -> R.string.quick_access; "guide" -> R.string.setup_guide; "install" -> R.string.guide_install_title; "providers" -> R.string.providers; "about" -> R.string.about; "privacy" -> R.string.privacy_title; else -> R.string.app_name}),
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
                        "about" -> AboutSettings { screen="privacy" }
                        "privacy" -> PrivacyScreen()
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
