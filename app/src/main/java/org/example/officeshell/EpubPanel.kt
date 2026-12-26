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

@Composable internal fun EpubPanel(book:EpubSession,modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,onDirty:()->Unit={},imageRefresh:Long=0L,onReplaceImage:(EpubImageSelection)->Unit={}) {
 val scope=rememberCoroutineScope();var snap by remember(book){mutableStateOf<EpubRenderedChapter?>(null)};var selected by remember(book){mutableStateOf<String?>(null)}
 var op by remember(book){mutableStateOf("Replace text")};var a by remember(book){mutableStateOf("")};var b by remember(book){mutableStateOf("")};var c by remember(book){mutableStateOf("")};var d by remember(book){mutableStateOf("")};var rtl by remember(book){mutableStateOf(false)};var selectMenu by remember{mutableStateOf(false)};var opMenu by remember{mutableStateOf(false)};var confirm by remember{mutableStateOf(false)};var authoring by remember(book){mutableStateOf(false)};var loadError by remember(book){mutableStateOf<String?>(null)}
 fun fallback(base:EpubSession.Snapshot)=EpubRenderedChapter(base,base.blocks.map{(t,dir)->EpubRenderedBlock(t,dir)},true)
 suspend fun refresh(p:String?){
  val next=withContext(Dispatchers.IO){
   val view=book.imageUiSnapshot(p)
   try{EpubImageRenderer.render(view)}catch(_:Exception){fallback(view.base)}catch(_:OutOfMemoryError){fallback(view.base)}
  }
  snap=next;selected=next.base.selected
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
 fun apply(){scope.launch{onBusy(true);try{
  val next=withContext(Dispatchers.IO){book.edit(op,selected,a,b,c,d,rtl)}
  snap=fallback(next);selected=next.selected;onDirty()
  // Rich preview failure after a committed text edit is not an edit refusal.
  try{refresh(selected)}catch(_:Exception){/* keep the verified text preview */}
  onMessage("Edit applied in private session. Save copy to keep it.")
 }catch(e:Exception){onMessage("Edit rejected; working book unchanged: ${e.message.orEmpty().take(180)}")}finally{onBusy(false)}}}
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
   OutlinedButton(onClick={opMenu=true},enabled=!busy,
    modifier=if(fullWidth)Modifier.fillMaxWidth().heightIn(min=48.dp) else Modifier){Text(op)}
   DropdownMenu(expanded=opMenu,onDismissRequest={opMenu=false}){
    for(option in listOf("Replace text","Rename resource","Add chapter","Remove chapter","Book title","Replace CSS"))
     DropdownMenuItem(text={Text(option)},onClick={op=option;opMenu=false;a="";b="";c="";d=""})
   }
  }
 }
 val applyControl: @Composable (Modifier)->Unit = { control ->
  Button(onClick={if(op=="Remove chapter")confirm=true else apply()},enabled=!busy,
   modifier=control.heightIn(min=48.dp)){Text("Apply edit")}
 }
 LazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(8.dp)) {
 item {
  Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
   Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text(v.title,style=MaterialTheme.typography.headlineSmall)
    Text("Local chapter text · verified PNG preview",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     FilterChip(selected=!authoring,onClick={authoring=false},label={Text("Read")},enabled=!busy)
     FilterChip(selected=authoring,onClick={authoring=true},label={Text("Edit book")},enabled=!busy)
    }
   }
  }
 }
 item { Box { FilledTonalButton(onClick={selectMenu=true},enabled=!busy){Text(selected?:"Choose chapter",maxLines=1,overflow=TextOverflow.Ellipsis)}; DropdownMenu(expanded=selectMenu,onDismissRequest={selectMenu=false}){for(p in v.chapters)DropdownMenuItem(text={Text(p)},onClick={selectMenu=false;scope.launch{onBusy(true);try{refresh(p)}catch(e:Exception){onMessage(e.message.orEmpty())}finally{onBusy(false)}}})} } }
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
    }
   }
  }else{
   Text(if(block.imageError)"Image preview unavailable: ${block.text}" else block.text,Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=2.dp),
    style=MaterialTheme.typography.bodyLarge.copy(textDirection=when(dir){"rtl"->TextDirection.Rtl;"ltr"->TextDirection.Ltr;else->TextDirection.Content}),textAlign=if(dir=="rtl")TextAlign.End else TextAlign.Start)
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
 if(authoring) item { Column(verticalArrangement=Arrangement.spacedBy(10.dp)) { when(op){
 "Replace text"->Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  EpubReplaceTextField(a,{a=it},!busy,"Exact existing text","epub_existing_group","epub_existing_field")
  EpubReplaceTextField(b,{b=it},!busy,"Replacement","epub_replacement_group","epub_replacement_field")
 }
 "Rename resource"->{Text(v.resources.joinToString("\n"),style=MaterialTheme.typography.bodySmall);OutlinedTextField(a,{a=it},Modifier.fillMaxWidth(),label={Text("Current path")},enabled=!busy);OutlinedTextField(b,{b=it},Modifier.fillMaxWidth(),label={Text("New path (same folder & suffix)")},enabled=!busy)}
 "Add chapter"->{OutlinedTextField(a,{a=it},Modifier.fillMaxWidth(),label={Text("New chapter path, e.g. OEBPS/new.xhtml")},enabled=!busy);OutlinedTextField(b,{b=it},Modifier.fillMaxWidth(),label={Text("Unique manifest ID")},enabled=!busy);OutlinedTextField(c,{c=it},Modifier.fillMaxWidth(),label={Text("Chapter title")},enabled=!busy);OutlinedTextField(d,{d=it},Modifier.fillMaxWidth(),label={Text("Chapter content")},enabled=!busy);Row { Checkbox(rtl,{rtl=it},enabled=!busy);Text("RTL / Arabic") }}
 "Remove chapter"->Text("Remove selected chapter: $selected (original unchanged)")
 "Book title"->OutlinedTextField(a,{a=it},Modifier.fillMaxWidth(),label={Text("New book title")},enabled=!busy)
 "Replace CSS"->{Text(v.resources.filter{it.endsWith(".css")}.joinToString("\n"));OutlinedTextField(a,{a=it},Modifier.fillMaxWidth(),label={Text("Stylesheet path")},enabled=!busy);TextButton(onClick={scope.launch{onBusy(true);try{b=withContext(Dispatchers.IO){book.stylesheet(a)}}catch(e:Exception){onMessage(e.message.orEmpty())}finally{onBusy(false)}}},enabled=!busy){Text("Load current CSS")};OutlinedTextField(b,{b=it},Modifier.fillMaxWidth(),label={Text("Replacement CSS")},enabled=!busy)}
 };if(op!="Replace text")applyControl(Modifier.fillMaxWidth()) } }
 }
 if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Remove this chapter?")},text={Text("Remove $selected from the working copy only.")},confirmButton={TextButton(onClick={confirm=false;apply()}){Text("Remove")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}
