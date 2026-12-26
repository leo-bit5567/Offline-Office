package org.example.officeshell
import org.example.officeshell.recovery.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile

private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
private const val CH="OEBPS/one.xhtml"
private const val IMG="OEBPS/chart.png"
private fun resource(book:File)=ZipFile(book).use{it.getInputStream(it.getEntry(IMG)).readBytes()}
private fun preview(s:EpubSession)=s.richPreview(CH).single{it.resourcePath==IMG}
private fun <T> await(call:((Result<T>)->Unit)->Unit):Result<T>{
 val latch=CountDownLatch(1);val answer=AtomicReference<Result<T>>();call{answer.set(it);latch.countDown()}
 check(latch.await(10,TimeUnit.SECONDS));return checkNotNull(answer.get())
}
fun main(args:Array<String>){
 val source=File(args[0]);val fixtures=File(args[1]);val root=File(args[2]);check(root.mkdir())
 val original=source.readBytes();val old=resource(source);val first=File(fixtures,"first.png").readBytes();val final=File(fixtures,"final.png").readBytes()
 check(sha(original)=="97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12")
 val index=NativeRecoveryIndex(File(root,"index"));val opened=index.start("book.epub",NativeRecoveryIndex.Kind.EPUB,"content://synthetic.epub/book.epub",original)
 val captureQueue=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
 val c=RecoveryCoordinator(opened.session,{it()},{cb->captureQueue.add(cb)},{},10,30,30000,1000)
 fun capture()=checkNotNull(captureQueue.poll(5,TimeUnit.SECONDS))
 val book=EpubSession.load(opened.restored.bytes.inputStream(),File(root,"working"))
 try{
  var p=preview(book);check(p.width==800&&p.height==480&&p.text=="Synthetic chart"&&p.png().contentEquals(old))
  p.png()[0]=0;check(preview(book).png().contentEquals(old))
  val text=book.richPreview(CH);check(text.any{it.direction=="rtl"&&it.text.contains("اللغة العربية")})
  val oldBlocks=book.snapshot(CH).blocks
  val firstInput=first.clone()
  p=book.replacePng(CH,IMG,p.sha256,firstInput).single{it.resourcePath==IMG};firstInput[0]=0
  check(p.png().contentEquals(first)&&preview(book).png().contentEquals(first)&&book.snapshot(CH).blocks==oldBlocks)
  c.changed();val stale=capture();val firstStage=book.export();check(book.export().contentEquals(firstStage))
  Files.write(File(root,"first-stage.epub").toPath(),firstStage,StandardOpenOption.CREATE_NEW)
  var negative=0
  fun refused(action:()->Unit){try{action();error("Unexpected image acceptance")}catch(e:IllegalArgumentException){negative++}}
  val firstSha=p.sha256
  refused{book.replacePng(CH,IMG,sha(old),final)}
  refused{book.replacePng("OEBPS/two.xhtml",IMG,firstSha,final)}
  refused{book.replacePng(CH,"OEBPS/missing.png",firstSha,final)}
  refused{book.replacePng(CH,IMG,firstSha,first)}
  for(f in fixtures.listFiles()!!.filter{it.name.startsWith("bad-")&&it.extension=="png"&&it.name!="bad-same-pixels.png"}){
   refused{book.replacePng(CH,IMG,firstSha,f.readBytes())}
   check(preview(book).png().contentEquals(first)&&book.export().contentEquals(firstStage))
  }
  // Same pixels with different encoding only makes sense against original.
  EpubSession.load(original.inputStream(),File(root,"same")).use{s->
   refused{s.replacePng(CH,IMG,preview(s).sha256,File(fixtures,"bad-same-pixels.png").readBytes())}
   check(s.export().contentEquals(original))
  }
  for(name in listOf("shared-chapter","shared-css","special-cover","duplicate-reference","bad-existing","big-package",
   "legacy-cover","guide-cover-chapter","guide-direct-png","fallback-target","fallback-outgoing","metadata-refines-image",
   "metadata-refines-encoded","metadata-refines-nonlocal","metadata-refines-missing","metadata-unknown-role","metadata-value-id","metadata-value-path",
   "duplicate-opf-id","unknown-manifest-role","package-identifier-image","unknown-opf-structure","duplicate-spine","landmark-cover","ancestor-cover",
   "css-image-set","css-webkit-image-set","css-image-function","css-cross-fade","css-bare-case","css-dynamic-attr","css-unknown-function",
   "css-image-set-other","css-prefix-url-other","css-malformed-function")){
   val f=File(fixtures,"$name.epub");val bytes=f.readBytes()
   EpubSession.load(bytes.inputStream(),File(root,"check-$name")).use{s->
    if(name=="bad-existing")check(s.richPreview(CH).none{it.png()!=null}&&s.richPreview(CH).any{it.text=="[Image: Synthetic chart]"})
    refused{s.replacePng(CH,IMG,sha(resource(f)),final)}
    check(s.export().contentEquals(bytes))
   }
  }
  EpubSession.load(File(fixtures,"inline-image.epub").inputStream(),File(root,"inline")).use{s->
   val rich=s.richPreview(CH);val i=rich.indexOfFirst{it.resourcePath==IMG};check(i>0&&rich[i-1].text.contains("قبل")&&rich[i+1].text.contains("بعد")&&rich[i].direction=="rtl")
  }
  EpubSession.load(File(fixtures,"crowded-preview.epub").inputStream(),File(root,"crowded")).use{s->
   val images=s.richPreview(CH);check(images.count{it.png()!=null}==4&&images.count{it.text=="[Image: Repeat]"}==2)
  }
  EpubSession.load(File(fixtures,"unrelated-refinement.epub").inputStream(),File(root,"unrelated-refine")).use{s->
   check(s.replacePng(CH,IMG,preview(s).sha256,final).single{it.resourcePath==IMG}.png().contentEquals(final))
   Files.write(File(root,"unrelated-refinement-export.epub").toPath(),s.export(),StandardOpenOption.CREATE_NEW)
  }
  for(name in listOf("css-escaped","css-comment")){
   val f=File(fixtures,"$name.epub");val before=f.readBytes()
   refused{EpubSession.load(before.inputStream(),File(root,"check-$name")).use{}}
   check(f.readBytes().contentEquals(before))
  }
  EpubSession.load(File(fixtures,"css-url-other.epub").inputStream(),File(root,"css-other")).use{s->
   check(s.replacePng(CH,IMG,preview(s).sha256,final).single{it.resourcePath==IMG}.png().contentEquals(final))
   Files.write(File(root,"css-url-other-export.epub").toPath(),s.export(),StandardOpenOption.CREATE_NEW)
  }
  check(negative==56){"Unexpected refusal count $negative"}
  p=book.replacePng(CH,IMG,firstSha,final).single{it.resourcePath==IMG};check(p.png().contentEquals(final))
  c.changed()
  val flushAnswer=AtomicReference<Result<RecoveryStore.Restored>>();val flushLatch=CountDownLatch(1)
  c.flush{flushAnswer.set(it);flushLatch.countDown()}
  stale(Result.success(firstStage));val fresh=capture()
  check(opened.session.restore().bytes.contentEquals(original)&&!opened.session.mayUnload())
  val latest=book.export();fresh(Result.success(latest))
  check(flushLatch.await(10,TimeUnit.SECONDS));val restored=checkNotNull(flushAnswer.get()).getOrThrow()
  check(restored.bytes.contentEquals(latest)&&restored.differsFromOriginal&&restored.rejectedGenerations==0)
  check(await<Unit>{done->c.exportVerified({check(it.contentEquals(latest))},{firstStage.inputStream()},done)}.exceptionOrNull() is IOException)
  val output=File(root,"verified-copy.epub")
  await<Unit>{done->c.exportVerified({bytes->check(bytes.contentEquals(latest));Files.write(output.toPath(),bytes,StandardOpenOption.CREATE_NEW)},{output.inputStream()},done)}.getOrThrow()
  check(output.readBytes().contentEquals(latest));await<Unit>{done->c.park(done)}.getOrThrow()
  NativeRecoveryIndex(File(root,"index")).restore(opened.entry.id).session.use{cold->
   check(cold.restore().bytes.contentEquals(latest)&&cold.mayUnload())
   EpubSession.load(cold.restore().bytes.inputStream(),File(root,"cold")).use{s->check(preview(s).png().contentEquals(final)&&s.snapshot(CH).blocks==oldBlocks)}
  }
  EpubSession.load(output.inputStream(),File(root,"reopen-copy")).use{s->check(preview(s).png().contentEquals(final))}
  check(book.originalBytes().contentEquals(original)&&source.readBytes().contentEquals(original))
  println("Actual bounded PNG replacement x2, preview bytes/RTL/inline order, $negative atomic refusals, stale recovery token rejected, wrong readback refused, exact verified copy and cold/reopen image bytes; original unchanged")
 }catch(e:Throwable){c.releaseAfterHostDestroyed();throw e}finally{book.close()}
}
