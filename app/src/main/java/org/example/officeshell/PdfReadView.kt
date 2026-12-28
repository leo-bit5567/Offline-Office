package org.example.officeshell

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

private data class ReadBitmap(val page:Int,val bitmap:Bitmap,val info:PdfReadPageInfo)
private data class DetailBitmap(val token:Any,val bitmap:Bitmap,val plan:PdfDetailPolicy.Plan)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PdfReadView(reader:PdfReadDocument,page:Int,canNavigate:Boolean,onPage:(Int)->Unit,
                         modifier:Modifier=Modifier,edited:Boolean=false,onEdit:(()->Unit)?=null,
                         editPending:Boolean=false) {
    val count=reader.pageCount
    var mode by rememberSaveable{mutableStateOf(PdfViewportPolicy.Fit.WIDTH)}
    var zoom by rememberSaveable(page){mutableFloatStateOf(1f)}
    var x by remember(page){mutableFloatStateOf(0f)}
    var y by remember(page){mutableFloatStateOf(0f)}
    fun apply(t:PdfViewportPolicy.Transform){zoom=t.zoom;x=t.x;y=t.y}
    fun current()=PdfViewportPolicy.Transform(zoom,x,y)
    var controls by rememberSaveable{mutableStateOf(true)}
    var rendered by remember(reader){mutableStateOf<ReadBitmap?>(null)}
    var error by remember(reader){mutableStateOf(false)}
    var loading by remember(reader){mutableStateOf(true)}
    var renderAgain by remember(reader){mutableIntStateOf(0)}
    var jump by remember(reader){mutableStateOf(false)}
    var screen by remember(reader){mutableStateOf<PdfViewportPolicy.Size?>(null)}
    var positionInitialized by remember(page){mutableStateOf(false)}
    val active=rendered?.takeIf{it.page==page}
    // Serialize detail raster allocation even across cancelled, non-interruptible renderer calls.
    val detailMutex=remember(reader){Mutex()}
    // Render once per selected page/viewport using bounded immutable pixels.
    // Reclaim unpublished cancelled bitmaps, never recycle a displayed frame.
    val target=screen?.let{val wanted=(maxOf(it.width,it.height)*1.35f).roundToInt();when{wanted<=1024->1024;wanted<=1536->1536;else->2048}}
    LaunchedEffect(reader,page,target,renderAgain){
        if(target==null)return@LaunchedEffect
        loading=true;error=false
        if(rendered?.page!=page)rendered=null
        val pending=AtomicReference<Bitmap?>(null)
        var handed=false
        try{
            val output=withContext(Dispatchers.IO){reader.renderPage(page,target,target,true).also{pending.set(it.bitmap)}}
            rendered=ReadBitmap(page,output.bitmap,output.info);handed=true
        }catch(e:CancellationException){throw e}
        catch(e:PdfReadFailure){error=true;rendered=null;OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,e.kind.name)}
        catch(_:Exception){error=true;rendered=null;OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,"OTHER")}
        catch(_:OutOfMemoryError){error=true;rendered=null;OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,"MEMORY_LIMIT")}
        finally{if(!handed)pending.get()?.recycle();loading=false}
    }
    LaunchedEffect(reader){OfficeDiagnostics.record(DiagnosticEvent.PDF_READER_READY,DiagnosticFormat.PDF)}
    fun changeZoom(factor:Float){
        val img=active?:return
        val viewport=screen?:return
        val base=PdfViewportPolicy.fit(PdfViewportPolicy.Size(img.info.width.toFloat(),img.info.height.toFloat()),viewport,mode)
        apply(PdfViewportPolicy.gesture(base,viewport,current(),factor,0f,0f,0f,0f))
    }
    if(jump)PdfPageJump(page,count,onClose={jump=false},onGo={new->jump=false;if(canNavigate)onPage(new)})
    Column(modifier.fillMaxSize().testTag("pdf_reader"),verticalArrangement=Arrangement.spacedBy(2.dp)){
        if(controls)Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()){
            FlowRow(Modifier.fillMaxWidth().padding(horizontal=4.dp),horizontalArrangement=Arrangement.spacedBy(2.dp)){
                PdfReaderIcon(R.drawable.office_page_previous,R.string.office_pdf_previous_page,canNavigate&&!loading&&page>0,"pdf_previous"){onPage(page-1)}
                TextButton(onClick={jump=true},enabled=canNavigate&&count>0,modifier=Modifier.heightIn(min=48.dp).testTag("pdf_page_jump")){
                    Text(stringResource(R.string.office_pdf_page_of,page+1,count),style=MaterialTheme.typography.labelLarge)
                }
                PdfReaderIcon(R.drawable.office_page_next,R.string.office_pdf_next_page,canNavigate&&!loading&&page+1<count,"pdf_next"){onPage(page+1)}
                PdfReaderIcon(if(mode==PdfViewportPolicy.Fit.WIDTH)R.drawable.office_fit_page else R.drawable.office_fit_width,
                    if(mode==PdfViewportPolicy.Fit.WIDTH)R.string.office_pdf_fit_page else R.string.office_pdf_fit_width,true,"pdf_fit"){
                    mode=if(mode==PdfViewportPolicy.Fit.WIDTH)PdfViewportPolicy.Fit.PAGE else PdfViewportPolicy.Fit.WIDTH
                    apply(PdfViewportPolicy.Transform());positionInitialized=false
                }
                PdfReaderIcon(R.drawable.office_zoom_out,R.string.office_pdf_zoom_out,active!=null&&zoom>1.01f,"pdf_zoom_out"){changeZoom(0.8f)}
                PdfReaderIcon(R.drawable.office_zoom_in,R.string.office_pdf_zoom_in,active!=null&&zoom<3.99f,"pdf_zoom_in"){changeZoom(1.25f)}
                if(onEdit!=null)TextButton(onClick=onEdit,enabled=!editPending,modifier=Modifier.heightIn(min=48.dp).testTag("pdf_edit_mode")){
                    Text(stringResource(R.string.office_pdf_edit))
                }
                PdfReaderIcon(R.drawable.office_focus,R.string.office_pdf_hide_controls,true,"pdf_hide_controls"){controls=false}
            }
        }
        if(editPending)LinearProgressIndicator(Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(MaterialTheme.colorScheme.surfaceContainerHighest).testTag("pdf_page_canvas"),contentAlignment=Alignment.Center){
            val density=LocalDensity.current
            val viewport=with(density){PdfViewportPolicy.Size(maxWidth.toPx().coerceAtLeast(1f),maxHeight.toPx().coerceAtLeast(1f))}
            LaunchedEffect(viewport){screen=viewport}
            val image=active
            when{
                image!=null&&!image.bitmap.isRecycled->{
                    val base=remember(image,viewport,mode){PdfViewportPolicy.fit(PdfViewportPolicy.Size(image.info.width.toFloat(),image.info.height.toFloat()),viewport,mode)}
                    val clamped=PdfViewportPolicy.clamp(base,viewport,current())
                    LaunchedEffect(base,viewport,positionInitialized,mode){
                        if(!positionInitialized){
                            val top=((base.height*zoom-viewport.height)/2f).coerceAtLeast(0f)
                            apply(PdfViewportPolicy.clamp(base,viewport,PdfViewportPolicy.Transform(zoom,0f,top)))
                            positionInitialized=true
                        } else apply(PdfViewportPolicy.clamp(base,viewport,current()))
                    }
                    val description=stringResource(if(edited)R.string.office_pdf_edited_page else R.string.office_pdf_original_page,page+1)
                    val asImage=remember(image.bitmap){image.bitmap.asImageBitmap()}
                    val detailPlan=PdfDetailPolicy.plan(image.info.width,image.info.height,image.bitmap.width,image.bitmap.height,
                        base,viewport,clamped)
                    // A fresh token on every image/reader/page/placement generation prevents ABA
                    // publication after a navigation, resize, pan or subsequent return to the same zoom.
                    val detailToken=remember(reader,page,image,detailPlan){Any()}
                    val latestDetailToken by rememberUpdatedState(detailToken)
                    var detail by remember(reader,page,image){mutableStateOf<DetailBitmap?>(null)}
                    LaunchedEffect(detailToken){
                        detail=null
                        val plan=detailPlan?:return@LaunchedEffect
                        delay(PdfDetailPolicy.SETTLE_MS)
                        detailMutex.withLock{
                            val pending=AtomicReference<Bitmap?>(null)
                            var handed=false
                            try{
                                val bitmap=withContext(Dispatchers.IO){
                                    currentCoroutineContext().ensureActive()
                                    reader.renderDetail(page,plan).also{pending.set(it)}
                                }
                                currentCoroutineContext().ensureActive()
                                if(latestDetailToken===detailToken){
                                    detail=DetailBitmap(detailToken,bitmap,plan);handed=true
                                }
                            }catch(e:CancellationException){throw e}
                            catch(e:PdfReadFailure){OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,e.kind.name)}
                            catch(_:Exception){OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,"OTHER")}
                            catch(_:OutOfMemoryError){OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_RENDER_FAILURE,"MEMORY_LIMIT")}
                            // A failed detail request leaves the original fit image visible.
                            finally{if(!handed)pending.get()?.recycle()}
                        }
                    }
                    // Previously displayed Bitmaps may still be owned by the graphics pipeline.
                    // Drop the UI reference (GC), and recycle only never-published worker results.
                    val visibleDetail=detail?.takeIf{it.token===detailToken}
                    val detailImage=remember(visibleDetail){visibleDetail?.bitmap?.asImageBitmap()}
                    Canvas(Modifier.fillMaxSize()
                        .semantics{contentDescription=description}
                        .pointerInput(base,viewport,reader,page){
                            detectTapGestures(onTap={controls=!controls},onDoubleTap={pivot->
                                apply(PdfViewportPolicy.gesture(base,viewport,current(),if(zoom>1.05f)1f/zoom else 2f,0f,0f,
                                    pivot.x-viewport.width/2f,pivot.y-viewport.height/2f))
                            })
                        }.pointerInput(base,viewport,reader,page){
                            detectTransformGestures{centroid,pan,scale,_->
                                apply(PdfViewportPolicy.gesture(base,viewport,current(),scale,pan.x,pan.y,
                                    centroid.x-viewport.width/2f,centroid.y-viewport.height/2f))
                            }
                        }){
                        val w=(base.width*clamped.zoom).roundToInt().coerceAtLeast(1)
                        val h=(base.height*clamped.zoom).roundToInt().coerceAtLeast(1)
                        val dx=((size.width-w)/2f+clamped.x).roundToInt()
                        val dy=((size.height-h)/2f+clamped.y).roundToInt()
                        drawImage(asImage,dstOffset=IntOffset(dx,dy),dstSize=IntSize(w,h))
                        val tile=visibleDetail?.plan
                        if(tile!=null&&detailImage!=null&&PdfDetailPolicy.mayDisplay(
                            visibleDetail.token,detailToken,tile,PdfDetailPolicy.Placement(dx,dy,w,h),size.width,size.height)){
                            drawImage(detailImage,dstOffset=IntOffset(tile.left,tile.top),dstSize=IntSize(tile.width,tile.height))
                        }
                    }
                    if(loading)LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
                error->Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(stringResource(R.string.office_pdf_preview_failed),color=MaterialTheme.colorScheme.onSurface)
                    Button(onClick={renderAgain++},modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_pdf_retry))}
                }
                else->CircularProgressIndicator()
            }
            if(!controls) Surface(Modifier.align(Alignment.TopEnd).padding(6.dp),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerHigh){
                PdfReaderIcon(R.drawable.office_exit_focus,R.string.office_pdf_show_controls,true,"pdf_show_controls"){controls=true}
            }
        }
        if(controls)FlowRow(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=2.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Text(stringResource(if(mode==PdfViewportPolicy.Fit.WIDTH)R.string.office_pdf_fit_width else R.string.office_pdf_fit_page),style=MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.office_pdf_zoom_percent,(zoom*100f).roundToInt()),style=MaterialTheme.typography.labelSmall)
            if(edited)Text(stringResource(R.string.office_pdf_verified_copy),style=MaterialTheme.typography.labelSmall)
            if(active?.info?.content in setOf(PdfPageContent.IMAGE_ONLY,PdfPageContent.NO_TEXT_DETECTED))Text(stringResource(R.string.office_pdf_no_text),style=MaterialTheme.typography.labelSmall)
        }
    }
}
@Composable
private fun PdfReaderIcon(icon:Int,label:Int,enabled:Boolean,tag:String,onClick:()->Unit){
    IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp).testTag(tag)){
        Icon(painterResource(icon),contentDescription=stringResource(label),modifier=Modifier.size(24.dp))
    }
}
@Composable
private fun PdfPageJump(current:Int,count:Int,onClose:()->Unit,onGo:(Int)->Unit){
    var number by remember{mutableStateOf((current+1).toString())}
    var slider by remember{mutableFloatStateOf((current+1).toFloat())}
    val parsed=PdfViewportPolicy.parsePage(number,count)
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(R.string.office_pdf_go_to_page))},text={
        Column(Modifier.fillMaxWidth().heightIn(max=340.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Text(stringResource(R.string.office_pdf_page_range,count))
            OutlinedTextField(number,{value->
                if(value.length<=12){number=value;PdfViewportPolicy.parsePage(value,count)?.let{slider=(it+1).toFloat()}}
            },label={Text(stringResource(R.string.office_pdf_page_number))},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().testTag("pdf_page_number"))
            if(count>1){
                val label=stringResource(R.string.office_pdf_page_of,slider.roundToInt(),count)
                Slider(value=slider.coerceIn(1f,count.toFloat()),onValueChange={slider=it;number=it.roundToInt().toString()},
                    valueRange=1f..count.toFloat(),steps=if(count in 3..20)count-2 else 0,
                    modifier=Modifier.fillMaxWidth().semantics{contentDescription=label}.testTag("pdf_page_scrub"))
            }
        }
    },confirmButton={TextButton(onClick={parsed?.let(onGo)},enabled=parsed!=null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_pdf_go))}},
        dismissButton={TextButton(onClick=onClose,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_cancel))}})
}
