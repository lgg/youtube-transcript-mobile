package io.github.lgg.youtubetranscript

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsHome(model: TranscriptModel, requestedSetting:String?, consumeRequest:()->Unit, open: (String) -> Unit, openProvider: (Provider) -> Unit) {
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
                        when(entry.id) { "privacy" -> {target=null;open("privacy")}; "guide" -> {target=null;open("guide")}; "diagnostics" -> {target=null;open("permissions")} }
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
                        section("about") { SettingsHeading(R.string.about); SectionCard { AboutSettings { open("privacy") } } }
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
    "shareTitles" -> SettingToggle(model.shareManualTitles,model::selectShareManualTitles)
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
    SettingEntry("shareTitles",0,"history",R.string.share_manual_titles,listOf(R.string.share_manual_titles_hint)),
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
internal fun AboutSettings(openPrivacy:()->Unit) {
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
    SettingsRow(stringResource(R.string.privacy_title),"",openPrivacy)
}
