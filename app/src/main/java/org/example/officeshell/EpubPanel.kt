package org.example.officeshell
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
// Keep Replace text captions visibly outside the input's decorated/animated
// label subtree. The nonmerging owner identifies this real field and its own
// caption even when the field is focused, empty, populated, or recomposed.
@Composable
private fun EpubReplaceTextField(
 value:String,onValueChange:(String)->Unit,enabled:Boolean,
 label:String,ownerTag:String,fieldTag:String
){
 Column(
  Modifier.fillMaxWidth().semantics(mergeDescendants=false){testTagsAsResourceId=true}.testTag(ownerTag),
  verticalArrangement=Arrangement.spacedBy(2.dp)
 ){
  Text(label,Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  OutlinedTextField(
   value,onValueChange,
   modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag(fieldTag).semantics{contentDescription=label},
   label=null,enabled=enabled
  )
 }
}

@Composable internal fun EpubPanel(book:EpubSession,modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,imageRefresh:Long=0L,onReplaceImage:(EpubImageSelection)->Unit={},onApply:(EpubSession.AuthorRequest,(EpubSession.Snapshot)->Unit)->Unit,onDraftChanged:(Boolean)->Unit={}) {
 val scope=rememberCoroutineScope();var snap by remember(book){mutableStateOf<EpubRenderedChapter?>(null)};var selected by remember(book){mutableStateOf<String?>(null)}
 var op by remember(book){mutableStateOf("Replace text")};var a by remember(book){mutableStateOf("")};var b by remember(book){mutableStateOf("")};var c by remember(book){mutableStateOf("")};var d by remember(book){mutableStateOf("")};var rtl by remember(book){mutableStateOf(false)};var selectMenu by remember{mutableStateOf(false)};var opMenu by remember{mutableStateOf(false)};var confirm by remember{mutableStateOf(false)};var authoring by remember(book){mutableStateOf(false)};var loadError by remember(book){mutableStateOf<String?>(null)}
 var direct by remember(book){mutableStateOf<List<EpubAuthoring.Run>>(emptyList())};var directError by remember(book){mutableStateOf<String?>(null)}
 var runPage by remember(book){mutableIntStateOf(0)};var pickedRun by remember(book){mutableStateOf<EpubAuthoring.Run?>(null)}
 var paragraphs by remember(book){mutableStateOf<List<EpubRichAuthoring.Paragraph>>(emptyList())};var paragraphError by remember(book){mutableStateOf<String?>(null)}
 var paragraphPage by remember(book){mutableIntStateOf(0)};var pickedParagraph by remember(book){mutableStateOf<EpubRichAuthoring.Paragraph?>(null)}
 var rangeValue by remember(book){mutableStateOf(TextFieldValue())};var replaceRange by remember(book){mutableStateOf(false)}
 var rangeFormat by remember(book){mutableStateOf("keep")};var family by remember(book){mutableStateOf("keep")};var fontSize by remember(book){mutableStateOf("keep")};var alignment by remember(book){mutableStateOf("keep")}
 var tag by remember(book){mutableStateOf("p")};var direction by remember(book){mutableStateOf("auto")};var emphasis by remember(book){mutableStateOf("none")}
 var draft by remember(book){mutableStateOf(false)};var directRevision by remember(book){mutableLongStateOf(0L)};var refreshSequence by remember(book){mutableLongStateOf(0L)}
 fun changeDraft(){draft=true;onDraftChanged(true)}
 fun clearDraft(){draft=false;onDraftChanged(false);a="";b="";c="";d="";rtl=false;pickedRun=null;tag="p";direction="auto";emphasis="none";pickedParagraph=null;rangeValue=TextFieldValue();replaceRange=false;rangeFormat="keep";family="keep";fontSize="keep";alignment="keep"}
 LaunchedEffect(book,selected,authoring,op,directRevision,imageRefresh){
  if(authoring&&op=="Edit selected text"&&selected!=null){
   direct=emptyList();runPage=0;directError=null
   val chapter=requireNotNull(selected)
   try{direct=withContext(Dispatchers.IO){book.directRuns(chapter)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){directError=e.message.orEmpty().take(160)}
  }
  if(authoring&&op in setOf("Format or replace range","Delete paragraph")&&selected!=null){
   paragraphs=emptyList();paragraphPage=0;paragraphError=null
   val chapter=requireNotNull(selected)
   try{paragraphs=withContext(Dispatchers.IO){book.paragraphs(chapter)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){paragraphError=e.message.orEmpty().take(160)}
  }
 }
 fun fallback(base:EpubSession.Snapshot)=EpubRenderedChapter(base,base.blocks.map{(t,dir)->EpubRenderedBlock(t,dir)},true)
 suspend fun refresh(p:String?){
  val sequence=++refreshSequence
  val next=withContext(Dispatchers.IO){
   val view=book.imageUiSnapshot(p)
   try{EpubImageRenderer.render(view)}catch(_:Exception){fallback(view.base)}catch(_:OutOfMemoryError){fallback(view.base)}
  }
  if(sequence==refreshSequence){snap=next;selected=next.base.selected}
 }
 LaunchedEffect(book){onBusy(true);try{refresh(null);loadError=null;onMessage("EPUB3 opened. Local chapter preview; supported PNG images shown. Export only a new copy.")}catch(e:Exception){loadError="EPUB preview failed: ${e.message.orEmpty().take(180)}";onMessage(loadError.orEmpty())}finally{onBusy(false)}}
 var lastImageRefresh by remember(book){mutableLongStateOf(imageRefresh)}
 LaunchedEffect(book,imageRefresh){
  if(lastImageRefresh!=imageRefresh){
   lastImageRefresh=imageRefresh
   onBusy(true)
   try{refresh(selected)}catch(_:Exception){snap=null;loadError="Image edit applied; preview unavailable. Retry preview."}
   finally{onBusy(false)}
  }
 }
 fun apply(){
  val request=EpubSession.AuthorRequest(op,selected,a,b,c,d,rtl,pickedRun,tag,direction,emphasis,pickedParagraph,rangeValue.selection.min,rangeValue.selection.max,replaceRange,rangeFormat,family,fontSize,alignment)
  onApply(request){next->
   snap=fallback(next);selected=next.selected;clearDraft();directRevision++
   scope.launch{try{refresh(selected)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){/* verified text preview remains available */}}
  }
 }
 val rendered=snap
 if(rendered==null){
   Box(modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
     Column(Modifier.padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
       if(loadError==null){CircularProgressIndicator();Text("Opening EPUB…")}
       else{OfficeMessage(loadError.orEmpty(),OfficeStatus.ERROR);FilledTonalButton(enabled=!busy,onClick={scope.launch{onBusy(true);try{refresh(null);loadError=null;onMessage("EPUB opened.")}catch(e:Exception){loadError="EPUB preview failed: ${e.message.orEmpty().take(180)}";onMessage(loadError.orEmpty())}finally{onBusy(false)}}}){Text("Retry")}}
     }
   };return
 }
 val v=rendered.base
 // The mode selector and Apply share a shorter, reachable command row for
 // Replace text. One actual command and the same form callback serve both
 // layouts; other authoring modes keep their existing bottom command.
 val modeControl: @Composable (Modifier,Boolean)->Unit = { container,fullWidth ->
  Box(container){
   OutlinedButton(onClick={opMenu=true},enabled=!busy&&!draft,
    modifier=if(fullWidth)Modifier.fillMaxWidth().heightIn(min=48.dp) else Modifier){Text(op)}
   DropdownMenu(expanded=opMenu,onDismissRequest={opMenu=false}){
    for(option in listOf("Format or replace range","Edit selected text","Add paragraph","Delete paragraph","Insert picture","New chapter","Rename chapter title","Book metadata","Move earlier","Move later","Replace text","Rename resource","Add chapter","Remove chapter","Book title","Replace CSS"))
     DropdownMenuItem(text={Text(option)},onClick={op=option;opMenu=false;clearDraft()})
   }
  }
 }
 val applyControl: @Composable (Modifier)->Unit = { control ->
  Button(onClick={if(op in setOf("Remove chapter","Delete paragraph"))confirm=true else apply()},enabled=!busy&&(op!="Edit selected text"||pickedRun!=null)&&
   (op!="Format or replace range"||pickedParagraph!=null&&(alignment!="keep"||!rangeValue.selection.collapsed&&(replaceRange||rangeFormat!="keep"||family!="keep"||fontSize!="keep")))&&
   (op!="Delete paragraph"||pickedParagraph?.deletable==true),
   modifier=control.heightIn(min=48.dp)){Text("Apply edit")}
 }
 LazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(8.dp)) {
 item {
  Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
   Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text(v.title,style=MaterialTheme.typography.headlineSmall)
    Text("Semantic chapter preview · authoring · image preview",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     FilterChip(selected=!authoring,onClick={authoring=false},label={Text("Read")},enabled=!busy&&!draft)
     FilterChip(selected=authoring,onClick={authoring=true},label={Text("Edit book")},enabled=!busy&&!draft)
    }
    if(!authoring){TextButton(onClick={clearDraft();authoring=true;op="Format or replace range"},enabled=!busy){Text("Select and style text")};TextButton(onClick={clearDraft();authoring=true;op="Edit selected text"},enabled=!busy){Text("Edit individual text runs")}}
    if(draft){Text("Draft: apply or cancel before leaving or saving.",style=MaterialTheme.typography.bodySmall)}
   }
  }
 }
 item { Box { FilledTonalButton(onClick={selectMenu=true},enabled=!busy&&!draft){Text(selected?:"Choose chapter",maxLines=1,overflow=TextOverflow.Ellipsis)}; DropdownMenu(expanded=selectMenu,onDismissRequest={selectMenu=false}){for(p in v.chapters)DropdownMenuItem(text={Text(p)},onClick={selectMenu=false;clearDraft();scope.launch{onBusy(true);try{refresh(p)}catch(e:Exception){onMessage(e.message.orEmpty())}finally{onBusy(false)}}})} } }
 if(!authoring&&rendered.richUnavailable) item{Text("Image preview unavailable; showing local text.",style=MaterialTheme.typography.bodySmall)}
 if(!authoring) items(rendered.blocks){block->
  val dir=block.direction;val bitmap=block.bitmap
  if(bitmap!=null){
   Column(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    // Keep the described image's actual layout proportional to the
    // decoded bitmap. A full-width outer box centers wide/tall images,
    // but does not itself carry the image's accessibility description.
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center,propagateMinConstraints=false){
     Image(bitmap.asImageBitmap(),contentDescription=block.text,contentScale=ContentScale.Fit,
      modifier=Modifier.layout{measurable,constraints->
       val availableWidth=if(constraints.hasBoundedWidth)constraints.maxWidth else bitmap.width
       val heightCap=minOf(constraints.maxHeight,360.dp.roundToPx())
       val fit=EpubImageFitPolicy.fit(bitmap.width,bitmap.height,availableWidth,heightCap)
       val image=measurable.measure(Constraints.fixed(fit.width,fit.height))
       layout(fit.width,fit.height){image.placeRelative(0,0)}
      })
    }
    Text(block.text,style=MaterialTheme.typography.bodySmall)
    block.selection?.let{selection->
     Text("Replace with a PNG of the same dimensions and color type.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     OutlinedButton(onClick={onReplaceImage(selection)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)
       .semantics{contentDescription="Replace image: ${block.text}"}){Text("Replace image")}
     OutlinedButton(onClick={onReplaceImage(selection.copy(fit=true))},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Fit PNG or JPEG to image")}
    }
   }
  }else{
   val baseStyle=when(block.role){"h1"->MaterialTheme.typography.headlineMedium;"h2"->MaterialTheme.typography.headlineSmall;"h3","h4"->MaterialTheme.typography.titleLarge;"h5","h6"->MaterialTheme.typography.titleMedium;"pre"->MaterialTheme.typography.bodyLarge.copy(fontFamily=FontFamily.Monospace);else->MaterialTheme.typography.bodyLarge}
   val content=block.styled?:AnnotatedString(if(block.imageError)"Image preview unavailable: ${block.text}" else block.text)
   Text(content,Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=if(block.role.startsWith("h"))6.dp else 2.dp),
    style=baseStyle.copy(textDirection=when(dir){"rtl"->TextDirection.Rtl;"ltr"->TextDirection.Ltr;else->TextDirection.Content}),textAlign=when(block.alignment){"left"->TextAlign.Left;"right"->TextAlign.Right;"center"->TextAlign.Center;"justify"->TextAlign.Justify;else->when(dir){"rtl"->TextAlign.Right;"ltr"->TextAlign.Left;else->TextAlign.Start}})
  }
 }
 if(authoring) item {
  HorizontalDivider();Text("Authoring",style=MaterialTheme.typography.titleMedium)
  if(op=="Replace text")BoxWithConstraints(Modifier.fillMaxWidth()){
   if(EpubTextToolbarPolicy.inlineActions(maxWidth.value,LocalDensity.current.fontScale)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     modeControl(Modifier.weight(1f),true)
     applyControl(Modifier.weight(1f))
    }
   }else Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
    modeControl(Modifier.fillMaxWidth(),true)
    applyControl(Modifier.fillMaxWidth())
   }
  }else modeControl(Modifier,false)
 }
 if(authoring&&op=="Edit selected text"){
  item{Text("Select the text you want to edit. Existing inline formatting and links stay intact.",style=MaterialTheme.typography.bodySmall);directError?.let{OfficeMessage(it,OfficeStatus.ERROR)};if(direct.isEmpty()&&directError==null)Text("No editable text runs found, or chapter is loading.")}
  if(direct.isNotEmpty()&&pickedRun==null){
   item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){TextButton(onClick={runPage--;pickedRun=null},enabled=!busy&&!draft&&runPage>0){Text("Previous")};Text("${runPage+1} / ${(direct.size+19)/20}");TextButton(onClick={runPage++;pickedRun=null},enabled=!busy&&!draft&&(runPage+1)*20<direct.size){Text("Next")}}}
   items(direct.drop(runPage*20).take(20),key={it.path}){run->
    OutlinedButton(onClick={pickedRun=run;a=run.text;tag=run.block;direction="auto";emphasis="none"},enabled=!busy&&!draft,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
     Text((if(pickedRun===run)"Selected: " else "")+"${run.block}: ${run.text}",maxLines=3,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth())
    }
   }
  }
 }
 if(authoring&&op in setOf("Format or replace range","Delete paragraph")){
  item{Text(if(op=="Delete paragraph")"Select a paragraph to remove. Paragraphs with anchors or links are protected." else "Choose a paragraph, then select any range across its existing inline text. The surrounding markup stays intact.",style=MaterialTheme.typography.bodySmall);paragraphError?.let{OfficeMessage(it,OfficeStatus.ERROR)};if(paragraphs.isEmpty()&&paragraphError==null)Text("No supported paragraphs found, or chapter is loading.")}
  if(paragraphs.isNotEmpty()&&pickedParagraph==null){
   item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){TextButton(onClick={paragraphPage--},enabled=!busy&&!draft&&paragraphPage>0){Text("Previous")};Text("${paragraphPage+1} / ${(paragraphs.size+19)/20}");TextButton(onClick={paragraphPage++},enabled=!busy&&!draft&&(paragraphPage+1)*20<paragraphs.size){Text("Next")}}}
   items(paragraphs.drop(paragraphPage*20).take(20),key={it.path}){paragraph->
    OutlinedButton(onClick={pickedParagraph=paragraph;rangeValue=TextFieldValue(paragraph.text,TextRange(0));rangeFormat="keep";family="keep";fontSize="keep";alignment="keep";replaceRange=false;a=""},enabled=!busy&&!draft&&(op!="Delete paragraph"||paragraph.deletable),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
     Text("${paragraph.role}: ${paragraph.text}",maxLines=3,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth())
    }
   }
  }
 }
 if(authoring) item { Column(verticalArrangement=Arrangement.spacedBy(10.dp)) { when(op){
 "Format or replace range"->{
  if(pickedParagraph==null)Text("Choose a paragraph above.") else{
   TextButton(onClick={clearDraft()},enabled=!busy&&!draft){Text("Choose another paragraph")}
   OutlinedTextField(rangeValue,{if(it.text==rangeValue.text)rangeValue=it.copy(composition=null)},Modifier.fillMaxWidth(),label={Text("Select text within paragraph")},readOnly=true,enabled=!busy,minLines=3,maxLines=8)
   Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={rangeValue=rangeValue.copy(selection=TextRange(0,rangeValue.text.length))},enabled=!busy){Text("Select all")};Text("${rangeValue.selection.max-rangeValue.selection.min} selected",style=MaterialTheme.typography.bodySmall)}
   Row(verticalAlignment=Alignment.CenterVertically){Checkbox(replaceRange,{replaceRange=it;changeDraft()},enabled=!busy);Text("Replace selected text")}
   if(replaceRange)OutlinedTextField(a,{a=it.take(10000);changeDraft()},Modifier.fillMaxWidth(),label={Text("Replacement (leave empty to delete selected text)")},singleLine=true,enabled=!busy)
   EpubChoice("Selected text formatting",rangeFormat,listOf("keep","bold","italic","bold and italic","underline","strike","underline and strike"),!busy){rangeFormat=it;changeDraft()}
   EpubChoice("Selected text font",family,listOf("keep","serif","sans-serif","monospace"),!busy){family=it;changeDraft()}
   EpubChoice("Selected text size",fontSize,listOf("keep","0.85","1","1.25","1.5","2"),!busy){fontSize=it;changeDraft()}
   EpubChoice("Whole paragraph alignment",alignment,listOf("keep","left","center","right","justify"),!busy){alignment=it;changeDraft()}
   Text("Styles are saved in the EPUB's local stylesheet. The native preview reflects supported authoring styles; book-specific CSS may look different in other readers.",style=MaterialTheme.typography.bodySmall)
  }
 }
 "Delete paragraph"->{pickedParagraph?.let{TextButton(onClick={clearDraft()},enabled=!busy){Text("Choose another paragraph")};Text(it.text);Text("The selected paragraph is removed from the working book only.")}?:Text("Choose a removable paragraph above.")}
 "Edit selected text","Add paragraph"->{
  if(op=="Edit selected text"&&pickedRun!=null)TextButton(onClick={clearDraft()},enabled=!busy&&!draft){Text("Choose another text run")}
  if(op=="Edit selected text"&&pickedRun==null)Text("Choose an existing text run above.") else{
   OutlinedTextField(a,{a=it.take(10000);changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter text")},enabled=!busy,minLines=3)
   if(op=="Add paragraph"||pickedRun?.headingEligible==true){
    EpubChoice("Paragraph style",tag,listOf("p","h1","h2","h3","h4","h5","h6"),!busy){tag=it;changeDraft()}
    EpubChoice("Writing direction",direction,listOf("auto","ltr","rtl"),!busy){direction=it;changeDraft()}
   }
   EpubChoice("Emphasis",emphasis,if(op=="Add paragraph")listOf("none","strong","em","both") else listOf("none","strong","em","both","remove"),!busy){emphasis=it;changeDraft()}
  }
 }
 "Insert picture"->{Text("Append a local PNG or JPEG to this chapter. Large images are fitted to 640 pixels without cropping; the imported image is saved inside the EPUB.");OutlinedTextField(a,{a=it.take(512)},Modifier.fillMaxWidth(),label={Text("Image description (alt text)")},enabled=!busy);Button(onClick={selected?.let{onReplaceImage(EpubImageSelection(it,"","",0,0,fit=true,insertion=true,alt=a))}},enabled=!busy&&selected!=null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Choose picture")}}
 "New chapter"->{OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter title")},enabled=!busy);OutlinedTextField(b,{b=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter content")},enabled=!busy,minLines=4);Row(verticalAlignment=Alignment.CenterVertically){Checkbox(rtl,{rtl=it;changeDraft()},enabled=!busy);Text("RTL / Arabic")}}
 "Rename chapter title"->{Text("Update the chapter's XHTML title and ordinary table of contents entry (body headings are edited separately).");OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter title")},enabled=!busy)}
 "Book metadata"->{EpubChoice("Metadata field",a.ifBlank{"creator"},listOf("creator","language","description","publisher","subject"),!busy){a=it;changeDraft()};OutlinedTextField(b,{b=it;if(a.isBlank())a="creator";changeDraft()},Modifier.fillMaxWidth(),label={Text("Metadata value")},enabled=!busy,minLines=2)}
 "Move earlier","Move later"->Text("Move ${selected.orEmpty()} ${if(op=="Move earlier")"one chapter earlier" else "one chapter later"} in the spine and ordinary table of contents.")

 "Replace text"->Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  EpubReplaceTextField(a,{a=it;changeDraft()},!busy,"Exact existing text","epub_existing_group","epub_existing_field")
  EpubReplaceTextField(b,{b=it;changeDraft()},!busy,"Replacement","epub_replacement_group","epub_replacement_field")
 }
 "Rename resource"->{Text(v.resources.joinToString("\n"),style=MaterialTheme.typography.bodySmall);OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Current path")},enabled=!busy);OutlinedTextField(b,{b=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("New path (same folder & suffix)")},enabled=!busy)}
 "Add chapter"->{OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("New chapter path, e.g. OEBPS/new.xhtml")},enabled=!busy);OutlinedTextField(b,{b=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Unique manifest ID")},enabled=!busy);OutlinedTextField(c,{c=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter title")},enabled=!busy);OutlinedTextField(d,{d=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Chapter content")},enabled=!busy);Row { Checkbox(rtl,{rtl=it;changeDraft()},enabled=!busy);Text("RTL / Arabic") }}
 "Remove chapter"->Text("Remove selected chapter: $selected (original unchanged)")
 "Book title"->OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("New book title")},enabled=!busy)
 "Replace CSS"->{Text(v.resources.filter{it.endsWith(".css")}.joinToString("\n"));OutlinedTextField(a,{a=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Stylesheet path")},enabled=!busy);TextButton(onClick={scope.launch{onBusy(true);try{b=withContext(Dispatchers.IO){book.stylesheet(a)}}catch(e:Exception){onMessage(e.message.orEmpty())}finally{onBusy(false)}}},enabled=!busy){Text("Load current CSS")};OutlinedTextField(b,{b=it;changeDraft()},Modifier.fillMaxWidth(),label={Text("Replacement CSS")},enabled=!busy)}
 };if(op!="Replace text"&&op!="Insert picture")applyControl(Modifier.fillMaxWidth());if(draft)TextButton(onClick={clearDraft()},enabled=!busy){Text("Cancel draft")} } }
 }
 if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(if(op=="Delete paragraph")"Delete this paragraph?" else "Remove this chapter?")},text={Text(if(op=="Delete paragraph")"Remove the selected paragraph from the working copy only." else "Remove $selected from the working copy only.")},confirmButton={TextButton(onClick={confirm=false;apply()}){Text("Remove")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}

@Composable private fun EpubChoice(label:String,value:String,choices:List<String>,enabled:Boolean,onChoose:(String)->Unit){
 var expanded by remember{mutableStateOf(false)}
 val title=mapOf("p" to "Paragraph","h1" to "Heading 1","h2" to "Heading 2","h3" to "Heading 3","h4" to "Heading 4","h5" to "Heading 5","h6" to "Heading 6","auto" to "Keep / inherit","ltr" to "Left to right","rtl" to "Right to left","none" to "Keep current","strong" to "Bold","em" to "Italic","both" to "Bold and italic","remove" to "Remove simple emphasis","keep" to "Keep current","serif" to "Serif","sans-serif" to "Sans serif","monospace" to "Monospace","0.85" to "85%","1" to "100%","1.25" to "125%","1.5" to "150%","2" to "200%","left" to "Left","center" to "Center","right" to "Right","justify" to "Justify","bold" to "Bold","italic" to "Italic","bold and italic" to "Bold and italic","underline" to "Underline","strike" to "Strikethrough","underline and strike" to "Underline and strikethrough")
 Column{Text(label,style=MaterialTheme.typography.bodySmall);Box{OutlinedButton(onClick={expanded=true},enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(title[value]?:value)};DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){for(choice in choices)DropdownMenuItem(text={Text(title[choice]?:choice)},onClick={expanded=false;onChoose(choice)})}}}
}
