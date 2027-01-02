package io.github.lgg.youtubetranscript

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

@Composable
internal fun HistoryRetentionSettings(model: TranscriptModel) {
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
        SupportingText(stringResource(R.string.trash_retention_hint).removeSuffix("."))
        HorizontalDivider()
        val shareLabel=stringResource(R.string.share_manual_titles)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(shareLabel)
                SupportingText(stringResource(R.string.share_manual_titles_hint))
            }
            Switch(model.shareManualTitles,model::selectShareManualTitles,modifier=Modifier.semantics { contentDescription=shareLabel })
        }
    }
}

@Composable
internal fun NavigationSettings(model:TranscriptModel) {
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
private fun retentionLabel(days: Int): String = if(days==0) stringResource(R.string.never) else stringResource(R.string.retention_days,days)

@Composable
internal fun AutomationSettings(model: TranscriptModel, highlightCopy:Boolean=false, pulseCopy:Boolean=false, copyAnchor:(Float)->Unit={}, onCopyChanged:()->Unit={}) {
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
internal fun ThemeSettings(model:TranscriptModel) {
    SectionCard {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("system" to R.string.system,"light" to R.string.light,"dark" to R.string.dark).forEach { (value,label) ->
                FilterChip(selected=model.theme==value,onClick={model.selectTheme(value)},label={Text(stringResource(label))})
            }
        }
    }
}

@Composable
internal fun LanguageSettings() {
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
internal fun AppearanceSettings(model:TranscriptModel,open:(String)->Unit) {
    ThemeSettings(model)
    LanguageSettings()
    SettingsRow(stringResource(R.string.display_title),model.displayTitle) {open("name")}
    SettingsRow(stringResource(R.string.app_icon),stringResource(model.brandIcon.title)) {open("icon")}
}

@Composable
internal fun QuickSettings(model: TranscriptModel, openPermissions: () -> Unit, includeAutomation: Boolean = true, showPermissions:Boolean=true) {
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

internal fun supportedLanguages(context: Context): List<String> {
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
