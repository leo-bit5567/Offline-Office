package org.example.officeshell

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

enum class OfficeFormat(val title:String,val badge:String,val mime:String?,val hint:String) {
    WORD("Documents","W",OfficeKind.DOCX.mime,"DOCX · Editable"),
    SHEET("Spreadsheets","X",OfficeKind.XLSX.mime,"XLSX · Editable"),
    SLIDES("Presentations","P",OfficeKind.PPTX.mime,"PPTX · Scoped edits"),
    BOOK("Books","E",EpubSession.MIME,"EPUB3 · Authoring"),
    ODT("OpenDocument","O",OfficeKind.ODT.mime,"ODT · Scoped editing"),
    ODS("OpenDocument sheet","S",OfficeKind.ODS.mime,"ODS · Scoped editing"),
    PDF("PDF","D","application/pdf","PDF · Scoped edits"),
    TEXT("Text","T","text/*","UTF-8 · Editable"),
    NOTEBOOK("Notebooks","N",null,"Handwriting · Editable"),
    OTHER("Other","?",null,"Unsupported");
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

@Composable
fun OfficeMessage(message:String,status:OfficeStatus, modifier:Modifier=Modifier) {
    val c=MaterialTheme.colorScheme
    val colors=when(status){
        OfficeStatus.ERROR->c.errorContainer to c.onErrorContainer
        OfficeStatus.SUCCESS->c.tertiaryContainer to c.onTertiaryContainer
        else->c.surfaceContainerHigh to c.onSurface
    }
    Surface(modifier.fillMaxWidth().semantics { liveRegion=LiveRegionMode.Polite },shape=RoundedCornerShape(12.dp),color=colors.first,contentColor=colors.second){
        Text(message,Modifier.padding(horizontal=12.dp,vertical=10.dp),style=MaterialTheme.typography.bodyMedium)
    }
}

private enum class HomeRoute(val title:String,val icon:Int) {
    HOME("Home",R.drawable.office_home),
    FILES("Files",R.drawable.office_recent)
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
        HomeRoute.entries.forEach{item->
            NavigationRailItem(selected=route==item,onClick={onRoute(item)},enabled=!busy,icon={OfficeIcon(item.icon)},label={Text(item.title)},modifier=Modifier.testTag("nav_"+item.name.lowercase()))
        }
        if(onNotebook!=null) NavigationRailItem(selected=false,onClick=onNotebook,enabled=!busy,icon={OfficeIcon(R.drawable.office_ink)},label={Text(if(LocalDensity.current.fontScale>=1.3f)"Notes" else "Notebooks")},modifier=Modifier.testTag("nav_notebooks"))
    }
}
@Composable
private fun NavBar(route:HomeRoute,onRoute:(HomeRoute)->Unit,onNotebook:(()->Unit)?,busy:Boolean) {
    NavigationBar(modifier=Modifier.testTag("compact_navigation_bar"),containerColor=MaterialTheme.colorScheme.surfaceContainerLow) {
        HomeRoute.entries.forEach{item->
            NavigationBarItem(selected=route==item,onClick={onRoute(item)},enabled=!busy,icon={OfficeIcon(item.icon)},label={Text(item.title)},modifier=Modifier.testTag("nav_"+item.name.lowercase()))
        }
        if(onNotebook!=null) NavigationBarItem(selected=false,onClick=onNotebook,enabled=!busy,icon={OfficeIcon(R.drawable.office_ink)},label={Text("Notebooks")},modifier=Modifier.testTag("nav_notebooks"))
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
private fun NamedActionText(visible:String, action:String, filename:String) {
    Text(visible,modifier=Modifier.clearAndSetSemantics {
        contentDescription=OfficeAccessibilityPolicy.actionLabel(action,filename)
    })
}

@Composable
private fun RecentCard(entry:OfficeRecent,busy:Boolean,onOpen:()->Unit,onForget:(()->Unit)?=null) {
    OutlinedCard(shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().testTag("recent_document")) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            FormatBadge(entry.format,42)
            Column(Modifier.weight(1f)){
                Text(entry.name,style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(entry.format.hint,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if(entry.persisted)"Local read access retained" else "Recent in this session",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.End){
            if(onForget!=null)TextButton(onClick=onForget,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText("Forget","Forget",entry.name)}
            TextButton(onClick=onOpen,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText("Open","Open",entry.name)}
        }
    }
}
@Composable
private fun RecoveryCard(entry:RecoveryRow,busy:Boolean,onRecover:()->Unit,onDiscard:()->Unit) {
    OutlinedCard(shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().testTag("recovery_document")) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            FormatBadge(entry.format,42)
            Column(Modifier.weight(1f)){Text(entry.name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyLarge);Text("Verified private copy",style=MaterialTheme.typography.labelMedium)}
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.End){
            TextButton(onClick=onDiscard,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText("Discard","Discard private copy of",entry.name)}
            Button(onClick=onRecover,enabled=!busy,modifier=Modifier.heightIn(min=48.dp)){NamedActionText("Recover","Recover",entry.name)}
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
               onForgetRecent:((Uri)->Unit)?=null) {
    var route by rememberSaveable{mutableStateOf(HomeRoute.HOME)}
    var filter by rememberSaveable { mutableStateOf<OfficeFormat?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val formats=OfficeFormat.supported + (if(pdfEnabled)listOf(OfficeFormat.PDF) else emptyList()) + (if(onNotebook!=null)listOf(OfficeFormat.NOTEBOOK) else emptyList())
    val shown=recent.filter { (filter==null || it.format==filter) && it.name.contains(query.trim(),ignoreCase=true) }
    val shownRecoveries=recoveries.filter{it.name.contains(query.trim(),ignoreCase=true)}
    val pick={format:OfficeFormat? -> if(format==OfficeFormat.NOTEBOOK) onNotebook?.invoke() else onOpen(format?.mime?.let { arrayOf(it) } ?: arrayOf("*/*"))}
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize().semantics{testTagsAsResourceId=true}.testTag("office_home")) {
        val layout=OfficeLayoutPolicy.choose(maxWidth.value.coerceAtLeast(1f),fontScale)
        val destination:@Composable (Modifier)->Unit = { contentModifier ->
            LazyColumn(contentPadding=PaddingValues(horizontal=if(layout.expanded)24.dp else 16.dp,vertical=16.dp),
                verticalArrangement=Arrangement.spacedBy(16.dp),modifier=contentModifier.fillMaxSize().testTag("home_content")){
                item {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                        Column(Modifier.weight(1f)){Text(if(route==HomeRoute.HOME)"Offline Office" else "Your files",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.semantics{heading()});Text(if(route==HomeRoute.HOME)"Your files. Your device." else "Recent and verified private copies",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                        Surface(shape=RoundedCornerShape(32.dp),color=MaterialTheme.colorScheme.secondaryContainer){Text("Offline",Modifier.padding(horizontal=12.dp,vertical=8.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSecondaryContainer)}
                    }
                }
                if(message!=null)item{OfficeMessage(message,status)}
                if(route==HomeRoute.HOME){
                    item {
                        Card(shape=RoundedCornerShape(28.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer),modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                OfficeIcon(R.drawable.office_open)
                                Text("Your workspace",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("Open a document or start with a blank text file. Save a separate copy to protect the original.",color=MaterialTheme.colorScheme.onPrimaryContainer,style=MaterialTheme.typography.bodyMedium)
                                if(layout.stackActions){
                                    Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(8.dp));Text("Open file")}
                                    FilledTonalButton(onClick=onNewText,enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("new_text")){OfficeIcon(R.drawable.office_new);Spacer(Modifier.width(8.dp));Text("New text")}
                                }else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(6.dp));Text("Open file")}
                                    FilledTonalButton(onClick=onNewText,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("new_text")){OfficeIcon(R.drawable.office_new);Spacer(Modifier.width(6.dp));Text("New text")}
                                }
                                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if(recoveries.isNotEmpty()) item {
                        Card(onClick={route=HomeRoute.FILES},enabled=!busy,shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.tertiaryContainer),modifier=Modifier.fillMaxWidth().testTag("recovery_shortcut")){
                            Column(Modifier.padding(16.dp)){Text("Recovered documents",style=MaterialTheme.typography.titleMedium);Text("${recoveries.size} verified private ${if(recoveries.size==1)"copy" else "copies"} available. View in Files.",style=MaterialTheme.typography.bodyMedium)}
                        }
                    }
                    item {
                        SectionTitle("Browse by format","Open the supported local file type.")
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            formats.chunked(layout.formatColumns).forEach { group ->
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    group.forEach { format ->
                                        OutlinedCard(onClick={pick(format)},enabled=!busy,modifier=Modifier.weight(1f).testTag("format_"+format.name.lowercase()),shape=RoundedCornerShape(20.dp)) {
                                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                                FormatBadge(format)
                                                Text(format.title,style=MaterialTheme.typography.titleSmall)
                                                Text(format.hint,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    repeat(layout.formatColumns-group.size){Spacer(Modifier.weight(1f))}
                                }
                            }
                        }
                    }
                    if(recent.isNotEmpty()) {
                        item {Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){SectionTitle("Recently opened")};TextButton(onClick={route=HomeRoute.FILES},enabled=!busy){Text("See all")}}}
                        items(recent.take(2),key={"home:"+it.source.toString()}){entry->RecentCard(entry,busy,{onRecent(entry.source)})}
                    }
                    item {
                        var show by rememberSaveable{mutableStateOf(false)}
                        OutlinedCard(shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth().testTag("capability_matrix")){
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Text("Format capabilities",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleMedium)
                                Text("Editing support varies by format and document features. Originals are never overwritten by Save copy.",style=MaterialTheme.typography.bodyMedium)
                                TextButton(onClick={show=!show},modifier=Modifier.heightIn(min=48.dp)){Text(if(show)"Hide details" else "View supported features")}
                                if(show){
                                    Text("DOCX: supported rich-text editing. XLSX: cell and supported formula editing. PPTX: scoped slide text-run, simple table-cell and ordinary speaker-note text-run edits. Embedded audio/video presentations are unsupported; no playback, media editing or new poster generation. EPUB3: text/chapter authoring, text preview only. ODT: scoped document editing; minor geometry rounding may occur. ODS: scoped spreadsheet editing. UTF-8: text editing.",style=MaterialTheme.typography.bodyMedium)
                                    if(pdfEnabled)Text("PDF: verified ordinary text-run replacements; other documents may be read-only or rejected.",style=MaterialTheme.typography.bodyMedium)
                                    if(onNotebook!=null)Text("Notebooks: local editable ink and notes.",style=MaterialTheme.typography.bodyMedium)
                                    Text("Legacy DOC/XLS/PPT, ODP and other unsupported formats are not editable. Unsupported structures are preserved or an unsafe export is refused.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                } else {
                    item{OutlinedTextField(query,{query=it.take(128)},modifier=Modifier.fillMaxWidth().testTag("files_search"),singleLine=true,label={Text("Search local files")},trailingIcon={if(query.isNotEmpty())TextButton(onClick={query=""},modifier=Modifier.heightIn(min=48.dp)){Text("Clear",modifier=Modifier.clearAndSetSemantics{contentDescription="Clear search"})}})}
                    if(shownRecoveries.isNotEmpty()){
                        item{SectionTitle("Recovered documents","Verified private copies stored on this device. Discard removes only the private copy.")}
                        items(shownRecoveries,key={"recovery:"+it.id}) { entry->RecoveryCard(entry,busy,{onRecover(entry.id)},{onDiscardRecovery(entry.id)}) }
                    }
                    item{
                        SectionTitle("Recent files","Read access is kept only for selected local files where Android permits it.")
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(selected=filter==null,onClick={filter=null},label={Text("All")},enabled=!busy,modifier=Modifier.testTag("filter_all"))
                            formats.filter{it!=OfficeFormat.NOTEBOOK}.forEach{f->FilterChip(selected=filter==f,onClick={filter=f},label={Text(f.title)},enabled=!busy)}
                        }
                    }
                    if(shown.isEmpty())item {EmptyState(if(query.isNotBlank())"No matching recent files" else "No recent files",if(query.isNotBlank())"Try a different title or clear your search." else "Open a supported document to start. Local file access can expire; open again from your device if needed.")}
                    items(shown,key={it.source.toString()}){entry->RecentCard(entry,busy,{onRecent(entry.source)},onForgetRecent?.let{ { it(entry.source) } })}
                    item{Button(onClick={pick(null)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("files_open_document")){OfficeIcon(R.drawable.office_open);Spacer(Modifier.width(8.dp));Text("Open another file")}}
                }
            }
        }
        if(layout.expanded)Row(Modifier.fillMaxSize()){NavRail(route,{route=it},onNotebook,busy);destination(Modifier.weight(1f))}
        else Column(Modifier.fillMaxSize()){destination(Modifier.weight(1f));NavBar(route,{route=it},onNotebook,busy)}
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OfficeWorkspace(name:String,format:OfficeFormat,canSave:Boolean,pending:Boolean,showProgress:Boolean,
                    message:String,status:OfficeStatus,onOpen:()->Unit,onSave:()->Unit,onClose:()->Unit,
                    modifier:Modifier=Modifier,recoveryLabel:String?=null,saveStateLabel:String?=null,
                    onUndo:(()->Unit)?=null,canUndo:Boolean=false,content:@Composable ColumnScope.()->Unit) {
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize().semantics{testTagsAsResourceId=true}.testTag("office_editor")) {
        val layout=OfficeLayoutPolicy.choose(maxWidth.value.coerceAtLeast(1f),fontScale)
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Surface(color=MaterialTheme.colorScheme.surfaceContainer,shape=RoundedCornerShape(bottomStart=22.dp,bottomEnd=22.dp),modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        IconButton(onClick=onClose,enabled=!pending,modifier=Modifier.size(48.dp).testTag("editor_close")){OfficeIcon(R.drawable.office_back,"Close document")}
                        FormatBadge(format,40)
                        Column(Modifier.weight(1f)){
                            Text(name,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.semantics{heading()}.testTag("document_name"))
                            Text(saveStateLabel?:format.hint,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}.testTag("editor_save_state"))
                        }
                        if(layout.compactToolbar){
                            OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.heightIn(min=48.dp).testTag("editor_open")){Text("Open another")}
                            Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text("Save copy")}
                        }
                    }
                    if(!layout.compactToolbar){
                        if(layout.stackActions){
                            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("editor_open")){Text("Open another")}
                                Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text("Save copy")}
                                if(onUndo!=null)TextButton(onClick=onUndo,enabled=canUndo&&!pending,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Undo")}
                            }
                        }else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick=onOpen,enabled=!pending,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("editor_open")){Text("Open another")}
                            Button(onClick=onSave,enabled=canSave&&!pending,modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("editor_save_copy")){OfficeIcon(R.drawable.office_save);Spacer(Modifier.width(6.dp));Text("Save copy")}
                            if(onUndo!=null)TextButton(onClick=onUndo,enabled=canUndo&&!pending,modifier=Modifier.heightIn(min=48.dp)){Text("Undo")}
                        }
                    }
                    if(layout.compactToolbar&&onUndo!=null)TextButton(onClick=onUndo,enabled=canUndo&&!pending){Text("Undo")}
                    if(showProgress)LinearProgressIndicator(Modifier.fillMaxWidth().testTag("editor_progress"))
                    recoveryLabel?.let { Text(it,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}) }
                }
            }
            OfficeMessage(message,status,Modifier.padding(horizontal=8.dp).testTag("editor_message"))
            Column(Modifier.weight(1f).padding(horizontal=8.dp),content=content)
        }
    }
}

/** Actual cold/hot rows from the one-editor TabSessionManager; no fake open documents. */
@Composable
fun OfficeTabsBar(tabs:List<org.example.officeshell.recovery.TabSessionManager.Tab>,hotId:String?,busy:Boolean,
                  onSelect:(String)->Unit,onClose:(String)->Unit) {
    Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth().testTag("bounded_tabs_bar")){
        Column(Modifier.padding(horizontal=10.dp,vertical=4.dp)){
            Text("${tabs.size}/20 open tabs · one active editor",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp),contentPadding=PaddingValues(vertical=2.dp)){
                items(tabs,key={it.entry.id}){tab->
                    Surface(shape=RoundedCornerShape(16.dp),color=if(tab.hot)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh){
                        Row(Modifier.padding(start=8.dp),verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={onSelect(tab.entry.id)},enabled=!busy,modifier=Modifier.widthIn(max=160.dp).heightIn(min=48.dp).testTag(if(tab.hot)"tab_active" else "tab_cold").semantics{selected=tab.hot}){
                                Text(tab.entry.name,maxLines=2,overflow=TextOverflow.Ellipsis)
                            }
                            IconButton(onClick={onClose(tab.entry.id)},enabled=!busy,modifier=Modifier.size(48.dp)){Text("×",style=MaterialTheme.typography.titleLarge,modifier=Modifier.clearAndSetSemantics{contentDescription=OfficeAccessibilityPolicy.actionLabel("Close tab",tab.entry.name)})}
                        }
                    }
                }
            }
        }
    }
}
