package org.example.officeshell

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import org.example.officeshell.recovery.NativeRecoveryIndex
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.core.text.BidiFormatter
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class OfficeFormat(val title:Int,val badge:String,val mime:String?,val hint:Int) {
    WORD(R.string.office_format_word,"W",OfficeKind.DOCX.mime,R.string.office_hint_word),
    SHEET(R.string.office_format_sheet,"X",OfficeKind.XLSX.mime,R.string.office_hint_sheet),
    SLIDES(R.string.office_format_slides,"P",OfficeKind.PPTX.mime,R.string.office_hint_slides),
    BOOK(R.string.office_format_book,"E",EpubSession.MIME,R.string.office_hint_book),
    ODT(R.string.office_format_odt,"O",OfficeKind.ODT.mime,R.string.office_hint_odt),
    ODS(R.string.office_format_ods,"S",OfficeKind.ODS.mime,R.string.office_hint_ods),
    PDF(R.string.office_format_pdf,"D","application/pdf",R.string.office_hint_pdf),
    TEXT(R.string.office_format_text,"T","text/*",R.string.office_hint_text),
    NOTEBOOK(R.string.office_nav_notebooks,"N",null,R.string.office_hint_notebook),
    OTHER(R.string.office_format_other,"?",null,R.string.office_hint_other);
    companion object {
        fun detect(name:String,family:Family):OfficeFormat=when(name.substringAfterLast('.',"").lowercase()) {
            "docx"->WORD; "xlsx"->SHEET; "pptx"->SLIDES; "epub"->BOOK; "odt"->ODT; "ods"->ODS; "pdf"->PDF; "onb"->NOTEBOOK
            else -> if(family==Family.TEXT) TEXT else OTHER
        }
        val supported get()=listOf(WORD,SHEET,SLIDES,ODT,ODS,BOOK,TEXT)
    }
}
data class OfficeRecent(val name:String,val source:Uri,val format:OfficeFormat,val persisted:Boolean=false,val ownedGrant:Boolean=false)
data class RecoveryRow(val id:String,val name:String,val format:OfficeFormat)
enum class OfficeStatus { INFO, LOADING, SUCCESS, ERROR }

@Composable
private fun FormatBadge(format:OfficeFormat, size:Int=46) {
    val c=MaterialTheme.colorScheme
    val pair=when(format){
        OfficeFormat.WORD,OfficeFormat.BOOK -> c.primaryContainer to c.onPrimaryContainer
        OfficeFormat.SHEET,OfficeFormat.TEXT -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.tertiaryContainer to c.onTertiaryContainer
    }
    Surface(shape=RoundedCornerShape(14.dp),color=pair.first,contentColor=pair.second,modifier=Modifier.size(size.dp).clearAndSetSemantics{}){
        Box(contentAlignment=Alignment.Center){Text(format.badge,style=MaterialTheme.typography.titleLarge,fontSize=(size*0.44f/LocalDensity.current.fontScale.coerceAtLeast(.5f)).sp)}
    }
}

/** Translate known shell state messages without changing diagnostic tokens or dropping details. */
@Composable
internal fun localizedStatus(value:String):String {
    val res=when(value){
        "Working…"->R.string.office_working
        "Unsaved changes"->R.string.office_unsaved_changes
        "Verified copy saved"->R.string.office_verified_saved
        "Original unchanged"->R.string.office_original_unchanged
        "Private recovery pending"->R.string.office_recovery_pending
        "Saving private recovery…"->R.string.office_recovery_saving
        "Private recovery verified"->R.string.office_recovery_verified
        "Recovery failed; editing remains open. Save a copy or retry."->R.string.office_recovery_failed
        "Private recovery retained"->R.string.office_recovery_retained
        "Private recovery ready"->R.string.office_recovery_ready
        "Recovered an earlier valid generation"->R.string.office_earlier_recovery
        "Open a local text, EPUB, DOCX, XLSX or PPTX file."->R.string.office_open_default
        "Opening document…"->R.string.office_opening_document
        "Opening document."->R.string.office_opening_document_plain
        "Opening EPUB3 editor."->R.string.office_opening_epub
        "Opening local Office editor."->R.string.office_opening_office
        "UTF-8 editing enabled; save to a new file."->R.string.office_open_text_ready
        "Opened verified private recovery; original unchanged."->R.string.office_open_recovery_ok
        "Saved copy verified byte-for-byte. The original source was not modified."->R.string.office_saved_copy_ok
        "Saved an earlier verified copy. Newer edits remain in the editor."->R.string.office_saved_older_copy
        "Please wait for the current document operation."->R.string.office_wait_operation
        "This document is already open."->R.string.office_already_open
        else->null
    }
    return res?.let{stringResource(it)}?:value
}

@Composable
fun OfficeMessage(message:String,status:OfficeStatus, modifier:Modifier=Modifier) {
    val c=MaterialTheme.colorScheme
    val colors=when(status){
        OfficeStatus.ERROR->c.errorContainer to c.onErrorContainer
        OfficeStatus.SUCCESS->c.tertiaryContainer to c.onTertiaryContainer
        else->c.surfaceContainerHigh to c.onSurface
    }
    Surface(modifier.fillMaxWidth().semantics { liveRegion=LiveRegionMode.Polite },shape=RoundedCornerShape(12.dp),color=colors.first,contentColor=colors.second){
        Text(localizedStatus(message),Modifier.padding(horizontal=12.dp,vertical=10.dp),style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Content))
    }
}

private enum class HomeRoute(val title:Int,val icon:Int) {
    HOME(R.string.office_nav_home,R.drawable.office_home),
    FILES(R.string.office_nav_files,R.drawable.office_recent),
    SETTINGS(R.string.office_nav_settings,R.drawable.office_settings),
    NOTICES(R.string.office_notice_title,R.drawable.office_info)
}

@Composable
private fun OfficeIcon(icon:Int,description:String?=null,modifier:Modifier=Modifier) {
    Icon(painterResource(icon),contentDescription=description,modifier=modifier.size(24.dp))
}

@Composable
private fun NavRail(route:HomeRoute,onRoute:(HomeRoute)->Unit,onNotebook:(()->Unit)?,busy:Boolean) {
    NavigationRail(modifier=Modifier.testTag("expanded_navigation_rail"),containerColor=MaterialTheme.colorScheme.surfaceContainerLow,
        header={Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=RoundedCornerShape(18.dp),modifier=Modifier.padding(8.dp)){
            OfficeIcon(R.drawable.office_open,modifier=Modifier.padding(8.dp))
        }}) {
        HomeRoute.entries.filter{it==HomeRoute.HOME||it==HomeRoute.FILES}.forEach{item->
            NavigationRailItem(selected=route==item,onClick={onRoute(item)},enabled=!busy,icon={OfficeIcon(item.icon)},label={Text(stringResource(item.title))},modifier=Modifier.testTag("nav_"+item.name.lowercase()))
        }
        if(onNotebook!=null) NavigationRailItem(selected=false,onClick=onNotebook,enabled=!busy,icon={OfficeIcon(R.drawable.office_ink)},label={Text(if(LocalDensity.current.fontScale>=1.3f)stringResource(R.string.office_nav_notes) else stringResource(R.string.office_nav_notebooks))},modifier=Modifier.testTag("nav_notebooks"))
    }
}
@Composable
private fun NavBar(route:HomeRoute,onRoute:(HomeRoute)->Unit,onNotebook:(()->Unit)?,busy:Boolean) {
    NavigationBar(modifier=Modifier.testTag("compact_navigation_bar"),containerColor=MaterialTheme.colorScheme.surfaceContainerLow) {
        HomeRoute.entries.filter{it==HomeRoute.HOME||it==HomeRoute.FILES}.forEach{item->
            NavigationBarItem(selected=route==item,onClick={onRoute(item)},enabled=!busy,icon={OfficeIcon(item.icon)},label={Text(stringResource(item.title))},modifier=Modifier.testTag("nav_"+item.name.lowercase()))
        }
        if(onNotebook!=null) NavigationBarItem(selected=false,onClick=onNotebook,enabled=!busy,icon={OfficeIcon(R.drawable.office_ink)},label={Text(if(LocalDensity.current.fontScale>=1.3f) stringResource(R.string.office_nav_notes) else stringResource(R.string.office_nav_notebooks))},modifier=Modifier.testTag("nav_notebooks"))
    }
}

@Composable
private fun SectionTitle(title:String,subtitle:String?=null) {
    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(title,modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleLarge)
        if(subtitle!=null)Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
/** Replace only decorative shorthand text; keep the enclosing Material button semantics. */
@Composable
private fun NamedActionText(visible:Int, action:Int, namedAction:Int, filename:String) {
    val label=localizedFileAction(action,namedAction,filename)
    Text(stringResource(visible),modifier=Modifier.clearAndSetSemantics { contentDescription=label })
}
@Composable
private fun localizedFileAction(action:Int,namedAction:Int,filename:String):String {
    if(filename.isBlank())return stringResource(action)
    val locale=LocalConfiguration.current.locales[0]
    val isolated=if(android.text.TextUtils.getLayoutDirectionFromLocale(locale)==android.view.View.LAYOUT_DIRECTION_RTL)
        BidiFormatter.getInstance(locale).unicodeWrap(filename) else filename
    return stringResource(namedAction,isolated)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentCard(entry:OfficeRecent,busy:Boolean,onOpen:()->Unit,onForget:(()->Unit)?=null) {
    Card(shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow),modifier=Modifier.fillMaxWidth().testTag("recent_document")) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            FormatBadge(entry.format,42)
            Column(Modifier.weight(1f)){
                Text(entry.name,style=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content),maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(stringResource(entry.format.hint),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if(entry.persisted)stringResource(R.string.office_recent_access) else stringResource(R.string.office_recent_session),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.End){
            if(onForget!=null)TextButton(onClick=onForget,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText(R.string.office_forget,R.string.office_forget,R.string.office_action_forget_named,entry.name)}
            TextButton(onClick=onOpen,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText(R.string.office_open,R.string.office_open,R.string.office_action_open_named,entry.name)}
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecoveryCard(entry:RecoveryRow,busy:Boolean,onRecover:()->Unit,onDiscard:()->Unit) {
    Card(shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow),modifier=Modifier.fillMaxWidth().testTag("recovery_document")) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            FormatBadge(entry.format,42)
            Column(Modifier.weight(1f)){Text(entry.name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content));Text(stringResource(R.string.office_verified_private_copy),style=MaterialTheme.typography.labelMedium)}
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.End){
            TextButton(onClick=onDiscard,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText(R.string.office_discard,R.string.office_action_discard_private,R.string.office_action_discard_named,entry.name)}
            Button(onClick=onRecover,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText(R.string.office_recover,R.string.office_recover,R.string.office_action_recover_named,entry.name)}
        }
    }
}
@Composable
private fun EmptyState(title:String,detail:String,modifier:Modifier=Modifier) {
    Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=modifier.fillMaxWidth()){
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OfficeIcon(R.drawable.office_open)
            Text(title,modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleLarge)
            Text(detail,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OfficeHome(recent:List<OfficeRecent>,busy:Boolean,message:String?,status:OfficeStatus,
               onOpen:(Array<String>)->Unit,onNewText:()->Unit,onRecent:(Uri)->Unit,
               onNotebook:(()->Unit)?=null,pdfEnabled:Boolean=false,recoveries:List<RecoveryRow> = emptyList(),
               onRecover:(String)->Unit={},onDiscardRecovery:(String)->Unit={},modifier:Modifier=Modifier,
               onForgetRecent:((Uri)->Unit)?=null,
               appearance:OfficeAppearance=OfficeAppearance(),onAppearance:(OfficeAppearance)->Unit={},
               onNewOffice:((NativeRecoveryIndex.Kind)->Unit)?=null,
               noticesContent:(@Composable (() -> Unit)->Unit)?=null,onDiagnostics:(()->Unit)?=null) {
    var route by rememberSaveable{mutableStateOf(HomeRoute.HOME)}
    var filter by rememberSaveable { mutableStateOf<OfficeFormat?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showCreate by rememberSaveable{mutableStateOf(false)}
    BackHandler(enabled=(route==HomeRoute.SETTINGS || route==HomeRoute.NOTICES)&&!busy){
        route=if(route==HomeRoute.NOTICES) HomeRoute.SETTINGS else HomeRoute.HOME
    }
    if(route==HomeRoute.NOTICES&&noticesContent!=null) {
        noticesContent{route=HomeRoute.SETTINGS}
        return
    }
    if(showCreate&&onNewOffice!=null) CreateDocumentDialog(
        enabled=!busy,
        onDismiss={showCreate=false},
        onCreate={kind->showCreate=false;onNewOffice(kind)}
    )
    val formats=OfficeFormat.supported + (if(pdfEnabled)listOf(OfficeFormat.PDF) else emptyList()) + (if(onNotebook!=null)listOf(OfficeFormat.NOTEBOOK) else emptyList())
    val shown=recent.filter { (filter==null || it.format==filter) && it.name.contains(query.trim(),ignoreCase=true) }
    val shownRecoveries=recoveries.filter{it.name.contains(query.trim(),ignoreCase=true)}
    val pick={format:OfficeFormat? -> if(format==OfficeFormat.NOTEBOOK) onNotebook?.invoke() else onOpen(format?.mime?.let { arrayOf(it) } ?: arrayOf("*/*"))}
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize().semantics{testTagsAsResourceId=true}.testTag("office_home")) {
        val layout=OfficeLayoutPolicy.choose(maxWidth.value.coerceAtLeast(1f),fontScale)
        val destination:@Composable (Modifier)->Unit = { contentModifier ->
            Box(contentModifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
            LazyColumn(contentPadding=PaddingValues(horizontal=if(layout.expanded)32.dp else 16.dp,vertical=if(layout.expanded)24.dp else 16.dp),
                verticalArrangement=Arrangement.spacedBy(if(layout.expanded)20.dp else 16.dp),
                modifier=Modifier.fillMaxHeight().widthIn(max=OfficeLayoutPolicy.libraryMaxWidth(route==HomeRoute.SETTINGS||route==HomeRoute.NOTICES).dp).fillMaxWidth().testTag("home_content")){
                item {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                        Column(Modifier.weight(1f)) {
                            Text(when(route){HomeRoute.HOME->stringResource(R.string.office_app_title);HomeRoute.FILES->stringResource(R.string.office_file_title);HomeRoute.SETTINGS,HomeRoute.NOTICES->stringResource(R.string.office_nav_settings)},style=MaterialTheme.typography.headlineMedium,modifier=Modifier.semantics{heading()})
                            Text(when(route){HomeRoute.HOME->stringResource(R.string.office_home_subtitle);HomeRoute.FILES->stringResource(R.string.office_files_subtitle);HomeRoute.SETTINGS,HomeRoute.NOTICES->stringResource(R.string.office_settings_subtitle)},style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if(route==HomeRoute.SETTINGS||route==HomeRoute.NOTICES) {
                            FilledTonalIconButton(onClick={route=HomeRoute.HOME},enabled=!busy,modifier=Modifier.size(48.dp)){OfficeIcon(R.drawable.office_back,stringResource(R.string.office_back_home))}
                        } else {
                            FilledTonalIconButton(onClick={route=HomeRoute.SETTINGS},enabled=!busy,modifier=Modifier.size(48.dp).testTag("open_settings")){OfficeIcon(R.drawable.office_settings,stringResource(R.string.office_nav_settings))}
                        }
                    }
                }
                if(message!=null)item{
                    OfficeMessage(message,status)
                    if(status==OfficeStatus.ERROR&&onDiagnostics!=null)TextButton(onClick=onDiagnostics,modifier=Modifier.heightIn(min=48.dp).testTag("home_debug_log")){Text(stringResource(R.string.office_debug_title))}
                }
                if(route==HomeRoute.HOME){
                    item {
                        Card(shape=RoundedCornerShape(28.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer),modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                OfficeIcon(R.drawable.office_open)
                                Text(stringResource(R.string.office_workspace_title),modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(if(onNewOffice!=null)stringResource(R.string.office_workspace_create_help) else stringResource(R.string.office_workspace_text_help),color=MaterialTheme.colorScheme.onPrimaryContainer,style=MaterialTheme.typography.bodyMedium)
                                if(layout.stackActions){
                                    Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.office_open_file))}
                                    FilledTonalButton(onClick=onNewText,enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("new_text")){OfficeIcon(R.drawable.office_new);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.office_new_text))}
                                }else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(6.dp));Text(stringResource(R.string.office_open_file))}
                                    FilledTonalButton(onClick=onNewText,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("new_text")){OfficeIcon(R.drawable.office_new);Spacer(Modifier.width(6.dp));Text(stringResource(R.string.office_new_text))}
                                }
                                if(onNewOffice!=null) OutlinedButton(onClick={showCreate=true},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("new_office")){
                                    OfficeIcon(R.drawable.office_new);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.office_new_document))
                                }
                                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if(recoveries.isNotEmpty()) item {
                        Card(onClick={route=HomeRoute.FILES},enabled=!busy,shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.tertiaryContainer),modifier=Modifier.fillMaxWidth().testTag("recovery_shortcut")){
                            Column(Modifier.padding(16.dp)){Text(stringResource(R.string.office_recovered_documents),style=MaterialTheme.typography.titleMedium);Text(pluralStringResource(R.plurals.office_recovery_summary,recoveries.size,recoveries.size),style=MaterialTheme.typography.bodyMedium)}
                        }
                    }
                    item {
                        SectionTitle(stringResource(R.string.office_browse_format),stringResource(R.string.office_browse_format_help))
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            formats.chunked(layout.formatColumns).forEach { group ->
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    group.forEach { format ->
                                        Card(onClick={pick(format)},enabled=!busy,modifier=Modifier.weight(1f).testTag("format_"+format.name.lowercase()),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow),shape=RoundedCornerShape(24.dp)) {
                                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                                FormatBadge(format)
                                                Text(stringResource(format.title),style=MaterialTheme.typography.titleSmall)
                                                Text(stringResource(format.hint),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    repeat(layout.formatColumns-group.size){Spacer(Modifier.weight(1f))}
                                }
                            }
                        }
                    }
                    if(recent.isNotEmpty()) {
                        item {Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){SectionTitle(stringResource(R.string.office_recently_opened))};TextButton(onClick={route=HomeRoute.FILES},enabled=!busy){Text(stringResource(R.string.office_see_all))}}}
                        items(recent.take(2),key={"home:"+it.source.toString()}){entry->RecentCard(entry,busy,{onRecent(entry.source)})}
                    }
                    item {
                        var show by rememberSaveable{mutableStateOf(false)}
                        OutlinedCard(shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth().testTag("capability_matrix")){
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(stringResource(R.string.office_capability_title),modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.office_capability_help),style=MaterialTheme.typography.bodyMedium)
                                TextButton(onClick={show=!show},modifier=Modifier.heightIn(min=48.dp)){Text(if(show)stringResource(R.string.office_hide_details) else stringResource(R.string.office_view_features))}
                                if(show){
                                    Text(stringResource(R.string.office_capability_formats),style=MaterialTheme.typography.bodyMedium)
                                    if(pdfEnabled)Text(stringResource(R.string.office_capability_pdf),style=MaterialTheme.typography.bodyMedium)
                                    if(onNotebook!=null)Text(stringResource(R.string.office_capability_notebook),style=MaterialTheme.typography.bodyMedium)
                                    Text(stringResource(R.string.office_capability_legacy),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                } else if(route==HomeRoute.SETTINGS||route==HomeRoute.NOTICES) {
                    item{AppearanceSettings(appearance,onAppearance)}
                    item{
                        Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(stringResource(R.string.office_storage_privacy),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
                                Text(stringResource(R.string.office_privacy_help),style=MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.office_privacy_recovery),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                FilledTonalButton(onClick={route=HomeRoute.FILES},enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_open_files))}
                            }
                        }
                    }
                    item{
                        Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text(stringResource(R.string.office_about),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
                                Text(stringResource(R.string.office_app_title),style=MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.office_about_help),style=MaterialTheme.typography.bodyMedium)
                                if(noticesContent!=null) FilledTonalButton(onClick={route=HomeRoute.NOTICES},enabled=!busy,modifier=Modifier.heightIn(min=48.dp).testTag("third_party_notices")){Text(stringResource(R.string.office_notice_title))}
                                if(onDiagnostics!=null)FilledTonalButton(onClick=onDiagnostics,modifier=Modifier.heightIn(min=48.dp).testTag("settings_debug_log")){Text(stringResource(R.string.office_debug_title))}
                            }
                        }
                    }
                } else {
                    item{OutlinedTextField(query,{query=it.take(128)},textStyle=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content),modifier=Modifier.fillMaxWidth().testTag("files_search"),singleLine=true,label={Text(stringResource(R.string.office_search_local))},trailingIcon={if(query.isNotEmpty()){
                            val clearLabel=stringResource(R.string.office_clear_search)
                            TextButton(onClick={query=""},modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_clear),modifier=Modifier.clearAndSetSemantics{contentDescription=clearLabel})}
                        }})}
                    if(shownRecoveries.isNotEmpty()){
                        item{SectionTitle(stringResource(R.string.office_recovered_documents),stringResource(R.string.office_recovery_help))}
                        items(shownRecoveries,key={"recovery:"+it.id}) { entry->RecoveryCard(entry,busy,{onRecover(entry.id)},{onDiscardRecovery(entry.id)}) }
                    }
                    item{
                        SectionTitle(stringResource(R.string.office_recent_files),stringResource(R.string.office_recent_help))
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(selected=filter==null,onClick={filter=null},label={Text(stringResource(R.string.office_all_formats))},enabled=!busy,modifier=Modifier.testTag("filter_all"))
                            formats.filter{it!=OfficeFormat.NOTEBOOK}.forEach{f->FilterChip(selected=filter==f,onClick={filter=f},label={Text(stringResource(f.title))},enabled=!busy)}
                        }
                    }
                    if(shown.isEmpty())item {EmptyState(if(query.isNotBlank())stringResource(R.string.office_no_matching) else stringResource(R.string.office_no_recent),if(query.isNotBlank())stringResource(R.string.office_try_search) else stringResource(R.string.office_start_open_help))}
                    items(shown,key={it.source.toString()}){entry->RecentCard(entry,busy,{onRecent(entry.source)},onForgetRecent?.let{ { it(entry.source) } })}
                    item{Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("files_open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.office_open_another_file))}}
                }
            }
            }
        }
        if(layout.expanded)Row(Modifier.fillMaxSize()){NavRail(route,{route=it},onNotebook,busy);destination(Modifier.weight(1f))}
        else Column(Modifier.fillMaxSize()){destination(Modifier.weight(1f));NavBar(route,{route=it},onNotebook,busy)}
    }
}

private data class CreationChoice(val kind:NativeRecoveryIndex.Kind,val format:OfficeFormat,val title:Int,val subtitle:Int)
private val CreationChoices=listOf(
    CreationChoice(NativeRecoveryIndex.Kind.DOCX,OfficeFormat.WORD,R.string.office_create_word,R.string.office_blank_docx),
    CreationChoice(NativeRecoveryIndex.Kind.XLSX,OfficeFormat.SHEET,R.string.office_create_sheet,R.string.office_blank_xlsx),
    CreationChoice(NativeRecoveryIndex.Kind.PPTX,OfficeFormat.SLIDES,R.string.office_create_slides,R.string.office_blank_pptx),
    CreationChoice(NativeRecoveryIndex.Kind.EPUB,OfficeFormat.BOOK,R.string.office_create_ebook,R.string.office_blank_epub),
    CreationChoice(NativeRecoveryIndex.Kind.ODT,OfficeFormat.ODT,R.string.office_create_odt,R.string.office_blank_odt),
    CreationChoice(NativeRecoveryIndex.Kind.ODS,OfficeFormat.ODS,R.string.office_create_ods,R.string.office_blank_ods)
)
@Composable
private fun CreateDocumentDialog(enabled:Boolean,onDismiss:()->Unit,onCreate:(NativeRecoveryIndex.Kind)->Unit) {
    AlertDialog(onDismissRequest=onDismiss,title={Text(stringResource(R.string.office_create_document))},text={
        Column(Modifier.fillMaxWidth().heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Text(stringResource(R.string.office_create_help),style=MaterialTheme.typography.bodyMedium)
            for(choice in CreationChoices) {
                Card(onClick={onCreate(choice.kind)},enabled=enabled,shape=RoundedCornerShape(18.dp),
                    colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier=Modifier.fillMaxWidth().testTag("new_"+choice.kind.name.lowercase())){
                    Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                        FormatBadge(choice.format,38)
                        Column(Modifier.weight(1f)){
                            Text(stringResource(choice.title),style=MaterialTheme.typography.titleSmall)
                            Text(stringResource(choice.subtitle),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=onDismiss,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_cancel))}})
}
@Composable
private fun AppearanceSettings(appearance:OfficeAppearance,onChange:(OfficeAppearance)->Unit) {
    Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(stringResource(R.string.office_appearance),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
            Text(stringResource(R.string.office_theme),style=MaterialTheme.typography.titleMedium)
            Column(Modifier.fillMaxWidth().selectableGroup(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                OfficeThemeMode.entries.forEach{mode->
                    Surface(shape=RoundedCornerShape(16.dp),color=if(mode==appearance.theme)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow){
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=mode==appearance.theme,onClick={onChange(appearance.copy(theme=mode))},role=Role.RadioButton).padding(horizontal=12.dp,vertical=6.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            RadioButton(selected=mode==appearance.theme,onClick=null)
                            Text(stringResource(mode.label),style=MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            HorizontalDivider()
            AppearanceToggle(stringResource(R.string.office_amoled),stringResource(R.string.office_amoled_help),appearance.amoled){onChange(appearance.copy(amoled=it))}
            HorizontalDivider()
            AppearanceToggle(stringResource(R.string.office_dynamic_color),stringResource(R.string.office_dynamic_help),appearance.dynamic){onChange(appearance.copy(dynamic=it))}
            Text(stringResource(R.string.office_appearance_help),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable
private fun AppearanceToggle(title:String,subtitle:String,checked:Boolean,onChecked:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=checked,role=Role.Switch,onValueChange=onChecked).padding(vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f)){
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked=checked,onCheckedChange=null)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OfficeWorkspace(name:String,format:OfficeFormat,canSave:Boolean,pending:Boolean,showProgress:Boolean,
                    message:String,status:OfficeStatus,onOpen:()->Unit,onSave:()->Unit,onClose:()->Unit,
                    modifier:Modifier=Modifier,recoveryLabel:String?=null,saveStateLabel:String?=null,
                    onUndo:(()->Unit)?=null,canUndo:Boolean=false,onRedo:(()->Unit)?=null,canRedo:Boolean=false,onOpenSaved:(()->Unit)?=null,
                    focusMode:Boolean=false,onFocusModeChange:((Boolean)->Unit)?=null,onDiagnostics:(()->Unit)?=null,editorOwnsError:Boolean=false,
                    content:@Composable ColumnScope.()->Unit) {
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize().onPreviewKeyEvent { event ->
        if (pending || event.type != KeyEventType.KeyDown || !event.isCtrlPressed || onUndo == null) false
        else when {
            event.key == Key.S && canSave -> { onSave(); true }
            event.key == Key.O -> { onOpen(); true }
            event.key == Key.Z && event.isShiftPressed && onRedo != null && canRedo -> { onRedo(); true }
            event.key == Key.Z && !event.isShiftPressed && canUndo -> { onUndo(); true }
            event.key == Key.Y && onRedo != null && canRedo -> { onRedo(); true }
            else -> false
        }
    }.semantics{testTagsAsResourceId=true}.testTag("office_editor")) {
        val layout=OfficeLayoutPolicy.choose(maxWidth.value.coerceAtLeast(1f),fontScale)
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if(focusMode) {
                Surface(color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth().testTag("focused_document_controls")){
                    Row(Modifier.fillMaxWidth().padding(horizontal=2.dp),verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick=onClose,enabled=!pending,modifier=Modifier.size(48.dp).testTag("editor_close")){OfficeIcon(R.drawable.office_back,stringResource(R.string.office_close_document))}
                        Text(name,style=MaterialTheme.typography.labelLarge.copy(textDirection=TextDirection.Content),maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f).testTag("document_name"))
                        if(onDiagnostics!=null)IconButton(onClick=onDiagnostics,modifier=Modifier.size(48.dp).testTag("editor_debug_log")){OfficeIcon(R.drawable.office_info,stringResource(R.string.office_debug_title))}
                        IconButton(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.size(48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save,stringResource(R.string.office_save_copy))}
                        if(onFocusModeChange!=null)IconButton(onClick={onFocusModeChange(false)},modifier=Modifier.size(48.dp).testTag("exit_fullscreen")){OfficeIcon(R.drawable.office_exit_focus,stringResource(R.string.office_exit_fullscreen))}
                    }
                }
                if(showProgress)LinearProgressIndicator(Modifier.fillMaxWidth().testTag("editor_progress"))
                // Normal editor status is available outside focus. Retain only one
                // actionable error banner here (PDF reader failures render in its own surface).
                if((status==OfficeStatus.ERROR&&!editorOwnsError)||status==OfficeStatus.SUCCESS)
                    OfficeMessage(message,status,Modifier.padding(horizontal=4.dp).testTag("editor_message"))
            } else {
            Surface(color=MaterialTheme.colorScheme.surfaceContainer,shape=RoundedCornerShape(bottomStart=22.dp,bottomEnd=22.dp),modifier=Modifier.fillMaxWidth()){
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=OfficeLayoutPolicy.EDITOR_CHROME_MAX_WIDTH.dp).fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        IconButton(onClick=onClose,enabled=!pending,modifier=Modifier.size(48.dp).testTag("editor_close")){OfficeIcon(R.drawable.office_back,stringResource(R.string.office_close_document))}
                        FormatBadge(format,40)
                        Column(Modifier.weight(1f)){
                            Text(name,style=MaterialTheme.typography.titleMedium.copy(textDirection=TextDirection.Content),maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.semantics{heading()}.testTag("document_name"))
                            Text(saveStateLabel?.let{localizedStatus(it)}?:stringResource(format.hint),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}.testTag("editor_save_state"))
                        }
                        if(onFocusModeChange!=null)IconButton(onClick={onFocusModeChange(true)},modifier=Modifier.size(48.dp).testTag("enter_fullscreen")){OfficeIcon(R.drawable.office_focus,stringResource(R.string.office_fullscreen))}
                        if(layout.compactToolbar){
                            OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.heightIn(min=48.dp).testTag("editor_open")){Text(stringResource(R.string.office_open_another))}
                            Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text(stringResource(R.string.office_save_copy))}
                        }
                    }
                    if(!layout.compactToolbar){
                        if(layout.stackActions){
                            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("editor_open")){Text(stringResource(R.string.office_open_another))}
                                Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text(stringResource(R.string.office_save_copy))}
                            }
                        }else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("editor_open")){Text(stringResource(R.string.office_open_another))}
                            Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text(stringResource(R.string.office_save_copy))}
                        }
                    }
                    if(onUndo!=null)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        TextButton(onClick=onUndo,enabled=canUndo&&!pending,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_undo))}
                        if(onRedo!=null)TextButton(onClick=onRedo,enabled=canRedo&&!pending,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_redo))}
                    }
                    if(onOpenSaved!=null)TextButton(onClick=onOpenSaved,enabled=!pending,modifier=Modifier.heightIn(min=48.dp).testTag("open_saved_copy")){Text(stringResource(R.string.office_open_saved))}
                    if(showProgress)LinearProgressIndicator(Modifier.fillMaxWidth().testTag("editor_progress"))
                    recoveryLabel?.let { Text(localizedStatus(it),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}) }
                }
                }
            }
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.TopCenter){
                Column(Modifier.widthIn(max=OfficeLayoutPolicy.EDITOR_CHROME_MAX_WIDTH.dp).fillMaxWidth()){
                    // A failed web editor already owns a retry/error surface. Do not
                    // repeat the same error as a second full-width shell banner.
                    if(!(status==OfficeStatus.ERROR&&editorOwnsError))
                        OfficeMessage(message,status,Modifier.padding(horizontal=8.dp).testTag("editor_message"))
                    if(status==OfficeStatus.ERROR&&onDiagnostics!=null)TextButton(onClick=onDiagnostics,modifier=Modifier.heightIn(min=48.dp).testTag("editor_debug_log")){Text(stringResource(R.string.office_debug_title))}
                }
            }
            }
            Column(Modifier.weight(1f).padding(horizontal=if(focusMode)0.dp else 8.dp),content=content)
        }
    }
}

/** Actual cold/hot rows from the one-editor TabSessionManager; no fake open documents. */
@Composable
fun OfficeTabsBar(tabs:List<org.example.officeshell.recovery.TabSessionManager.Tab>,hotId:String?,busy:Boolean,
                  onSelect:(String)->Unit,onClose:(String)->Unit) {
    Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth().testTag("bounded_tabs_bar")){
        Column(Modifier.padding(horizontal=10.dp,vertical=4.dp)){
            Text(stringResource(R.string.office_tab_count,tabs.size),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp),contentPadding=PaddingValues(vertical=2.dp)){
                items(tabs,key={it.entry.id}){tab->
                    Surface(shape=RoundedCornerShape(16.dp),color=if(tab.hot)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh){
                        Row(Modifier.padding(start=8.dp),verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={onSelect(tab.entry.id)},enabled=!busy,modifier=Modifier.widthIn(max=160.dp).heightIn(min=48.dp).testTag(if(tab.hot)"tab_active" else "tab_cold").semantics{selected=tab.hot}){
                                Text(tab.entry.name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge.copy(textDirection=TextDirection.Content))
                            }
                            val closeLabel=localizedFileAction(R.string.office_action_close_tab,R.string.office_action_close_tab_named,tab.entry.name)
                            IconButton(onClick={onClose(tab.entry.id)},enabled=!busy,modifier=Modifier.size(48.dp)){Text("×",style=MaterialTheme.typography.titleLarge,modifier=Modifier.clearAndSetSemantics{contentDescription=closeLabel})}
                        }
                    }
                }
            }
        }
    }
}
