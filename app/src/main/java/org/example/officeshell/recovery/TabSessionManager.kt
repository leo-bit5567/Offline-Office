package org.example.officeshell.recovery

import java.io.*
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single hot editor, serial transitions, bounded cold tabs. Host must create on IO.
 * The manager owns the private index and dispatches editor callbacks on UI.
 * Host implements HotEditor.park via RecoveryCoordinator.park; park callback
 * succeeds only when latest serialized revision is verified and writer released.
 */
class TabSessionManager(
    private val root:File,
    private val dispatchEditor:(()->Unit)->Unit,
    private val createEditor:(NativeRecoveryIndex.Opened,(Result<HotEditor>)->Unit)->Unit,
    private val onState:(State)->Unit = {},
    private val executor:ExecutorService=Executors.newSingleThreadExecutor()
) {
    /** Only actual contention on the manager owner lock is retryable. A
     * corrupt index/layout, disk error, or unrelated session lock failure is not. */
    class OwnerUnavailableException internal constructor(cause:Throwable?=null):IOException("Another tab manager owns recovery",cause)

    companion object {
        /** Called off the UI thread during host startup only. The old manager
         * retains ownership until its ordinary teardown completes. No lock is
         * forcibly released and no existing recovery is removed. A host that
         * dies while waiting stops trying; if destruction races successful
         * acquisition, the caller must release the returned manager. */
        fun acquireForHost(root:File,dispatchEditor:(()->Unit)->Unit,
            createEditor:(NativeRecoveryIndex.Opened,(Result<HotEditor>)->Unit)->Unit,
            onState:(State)->Unit,hostAlive:()->Boolean,waitMillis:Long=5000L):TabSessionManager? {
            require(waitMillis in 0..5000)
            val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(waitMillis)
            var last:OwnerUnavailableException?=null
            while(hostAlive()) {
                if(Thread.currentThread().isInterrupted)throw InterruptedException("Host startup interrupted")
                if(last!=null && deadline-System.nanoTime()<=0L)throw last
                try{return TabSessionManager(root,dispatchEditor,createEditor,onState)}
                catch(e:OwnerUnavailableException){
                    last=e
                    if(!hostAlive())return null
                    val remaining=deadline-System.nanoTime()
                    if(remaining<=0L)throw e
                    // Sleep at most the remaining time, off the UI thread;
                    // interruption propagates rather than acquiring after cancellation.
                    java.util.concurrent.TimeUnit.NANOSECONDS.sleep(minOf(remaining,50_000_000L))
                }
            }
            return null
        }
    }
    interface HotEditor {
        fun park(done:(Result<Unit>)->Unit)
        /** Call after successful park only: destroys view/engine, not private recovery. */
        fun dispose()
        /** Unexpected host destruction only. Cancels editor snapshot work, releases lock. */
        fun releaseAfterHostDestroyed(done:()->Unit = {})
    }
    data class Tab(val entry:NativeRecoveryIndex.Entry,val hot:Boolean)
    data class State(val tabs:List<Tab>,val hotId:String?,val lastActiveId:String?,val busy:Boolean,val savedRecoveries:List<NativeRecoveryIndex.Entry>)
    private data class Layout(val ids:List<String>,val last:String?)
    private data class Live(val opened:NativeRecoveryIndex.Opened,val editor:HotEditor)
    private val index=NativeRecoveryIndex(root,20)
    private val layoutFile=File(root,"tabs.bin")
    private val closed=AtomicBoolean(false)
    private val managerLockFile:RandomAccessFile
    private val managerLock:java.nio.channels.FileLock
    private var layout:Layout
    private var entries=linkedMapOf<String,NativeRecoveryIndex.Entry>()
    private var live:Live?=null
    private var opening:NativeRecoveryIndex.Opened?=null
    private var disposing:Live?=null
    private var destroyDone:(()->Unit)?=null
    private var releasing=false
    private var transitioning=false
    private var transition=0L
    init {
        check(root.mkdirs() || root.isDirectory)
        managerLockFile=RandomAccessFile(File(root,"tabs-owner.lock"),"rw")
        managerLock=try {
            try {managerLockFile.channel.tryLock() ?: throw OwnerUnavailableException()}
            catch(e:OverlappingFileLockException){throw OwnerUnavailableException(e)}
        }catch(e:Exception){managerLockFile.close();throw e}
        try{
            refresh()
            layout=if(layoutFile.exists())readLayout() else Layout(entries.keys.toList(),entries.keys.firstOrNull())
            // Index is authoritative; never invent IDs or delete recoveries on restart.
            val ids=layout.ids.filter {it in entries}
            layout=Layout(ids,layout.last?.takeIf{it in ids} ?: ids.firstOrNull())
        }catch(e:Exception){managerLock.release();managerLockFile.close();throw e}
    }
    private fun refresh(){entries=index.list().associateByTo(linkedMapOf()){it.id}}
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun readLayout():Layout {
        require(layoutFile.length() in 40..2048)
        val all=layoutFile.readBytes()
        val body=all.copyOfRange(0,all.size-32)
        require(digest(body).contentEquals(all.copyOfRange(all.size-32,all.size))) {"Tab metadata checksum mismatch"}
        DataInputStream(body.inputStream()).use {r->
            require(r.readInt()==0x54414231)
            val n=r.readInt();require(n in 0..20)
            val ids=List(n){r.readUTF().also { id->require(id.matches(Regex("[0-9a-f-]{36}"))) }}
            require(ids.distinct().size==ids.size)
            val last=r.readUTF().ifEmpty{null};require(last==null || last in ids)
            require(r.read()==-1)
            return Layout(ids,last)
        }
    }
    private fun persist(next:Layout) {
        require(next.ids.size<=20 && next.ids.distinct().size==next.ids.size)
        require(next.last==null || next.last in next.ids)
        val body=ByteArrayOutputStream().also{out->DataOutputStream(out).use{d->
            d.writeInt(0x54414231);d.writeInt(next.ids.size);next.ids.forEach(d::writeUTF);d.writeUTF(next.last.orEmpty())
        }}.toByteArray()
        val tmp=File.createTempFile("tabs-",".tmp",root)
        try{
            FileOutputStream(tmp).use {f->f.write(body);f.write(digest(body));f.fd.sync()}
            Files.move(tmp.toPath(),layoutFile.toPath(),ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            layout=next
            FileChannel.open(root.toPath(),READ).use{it.force(true)}
        }finally{tmp.delete()}
    }
    private fun state()=State(layout.ids.mapNotNull {id->entries[id]?.let{Tab(it,live?.opened?.entry?.id==id)}},
        live?.opened?.entry?.id,layout.last,transitioning,entries.values.filter{it.id !in layout.ids})
    private fun changed(){val s=state();dispatchEditor{if(!closed.get())onState(s)}}
    private fun enqueueRaw(block:()->Unit){try{executor.execute(block)}catch(_:java.util.concurrent.RejectedExecutionException){}}
    private fun submit(block:()->Unit){if(!closed.get())enqueueRaw {if(!closed.get())block()}}
    private fun reply(callback:(Result<State>)->Unit, result:Result<State>){dispatchEditor{if(!closed.get())callback(result)}}
    private fun begin(callback:(Result<State>)->Unit,action:(Long)->Unit)=submit {
        if(transitioning){reply(callback,Result.failure(IllegalStateException("Another tab operation is pending")));return@submit}
        transitioning=true;val token=++transition;changed()
        try{action(token)}catch(e:Exception){finish(token,callback,e)}
    }
    private fun finish(token:Long,callback:(Result<State>)->Unit,error:Exception?=null){
        if(token!=transition || !transitioning)return
        transitioning=false;changed()
        reply(callback,if(error==null)Result.success(state())else Result.failure(error))
    }
    private fun afterPark(token:Long,callback:(Result<State>)->Unit,next:()->Unit){
        val old=live
        val called=AtomicBoolean(false)
        if(old==null){next();return}
        dispatchEditor {
            if(closed.get())return@dispatchEditor
            try{old.editor.park{result->if(called.compareAndSet(false,true))submit {
                if(token!=transition || !transitioning)return@submit
                if(result.isFailure){finish(token,callback,IOException("Tab checkpoint failed; current editor kept open",result.exceptionOrNull()));return@submit}
                try {
                    // Independent check: Session.close refuses uncheckpointed dirty data.
                    old.opened.session.close()
                    live=null
                    disposing=old
                    // Even if host destruction arrives now, await actual disposal before releasing owner lock.
                    dispatchEditor {
                        val error=try{old.editor.dispose();null}catch(e:Exception){e}
                        enqueueRaw {
                            disposing=null
                            if(closed.get()){drainDestroy();return@enqueueRaw}
                            if(error!=null){finish(token,callback,error);return@enqueueRaw}
                            try{next()}catch(e:Exception){finish(token,callback,e)}
                        }
                    }
                }catch(e:Exception){finish(token,callback,e)}
            }}}catch(e:Exception){if(called.compareAndSet(false,true))submit{finish(token,callback,e)}}
        }
    }
    private fun activateOpened(token:Long,opened:NativeRecoveryIndex.Opened,callback:(Result<State>)->Unit){
        opening=opened
        entries[opened.entry.id]=opened.entry
        val called=AtomicBoolean(false)
        val factoryResult:(Result<HotEditor>)->Unit={result->
            if(called.compareAndSet(false,true))enqueueRaw {
                opening=null
                if(closed.get()){
                    val editor=result.getOrNull()
                    if(editor==null){opened.session.releaseAfterHostDestroyed();drainDestroy()}
                    else {live=Live(opened,editor);drainDestroy()}
                    return@enqueueRaw
                }
                if(token!=transition || !transitioning){
                    // Defensive only: API serializes transitions. Preserve private state if ownership changed.
                    val editor=result.getOrNull()
                    if(editor==null)opened.session.releaseAfterHostDestroyed()
                    else {
                        live=Live(opened,editor)
                        finish(token,callback,IOException("Unexpected editor transition"))
                    }
                    return@enqueueRaw
                }
                val editor=result.getOrElse{opened.session.releaseAfterHostDestroyed();finish(token,callback,IOException("Editor unavailable",it));return@enqueueRaw}
                live=Live(opened,editor)
                try{
                    refresh()
                    val id=opened.entry.id
                    persist(Layout((layout.ids+id).distinct(),id))
                    finish(token,callback)
                }catch(e:Exception){
                    layout=Layout((layout.ids+opened.entry.id).distinct(),opened.entry.id)
                    finish(token,callback,e)
                }
            }
        }
        dispatchEditor{
            if(closed.get())factoryResult(Result.failure(IOException("Host destroyed before editor creation")))
            else try{createEditor(opened,factoryResult)}catch(e:Exception){factoryResult(Result.failure(e))}
        }
    }
    private fun select(id:String,token:Long,callback:(Result<State>)->Unit){
        require(id in entries){"Unknown recovery"}
        if(live?.opened?.entry?.id==id){finish(token,callback);return}
        require(id in layout.ids || layout.ids.size<20){"Tab limit (20)"}
        afterPark(token,callback){activateOpened(token,index.restore(id),callback)}
    }
    fun snapshot(callback:(Result<State>)->Unit)=submit{reply(callback,Result.success(state()))}
    /** Restores ONE editor only; when none saved, leaves all tabs cold. */
    fun restoreLast(callback:(Result<State>)->Unit) = begin(callback){token->
        val id=layout.last
        if(id==null)finish(token,callback) else select(id,token,callback)
    }
    fun activate(id:String,callback:(Result<State>)->Unit)=begin(callback){token->refresh();select(id,token,callback)}
    /** URI equality is exact identity supplied by Android, not filename. Empty local source makes distinct new tabs. */
    fun open(name:String,kind:NativeRecoveryIndex.Kind,sourceUri:String,readOriginal:()->ByteArray,callback:(Result<State>)->Unit)=begin(callback){token->
        refresh()
        val duplicate=if(sourceUri.isEmpty())null else entries.values.firstOrNull {it.sourceUri==sourceUri}
        if(duplicate!=null){select(duplicate.id,token,callback);return@begin}
        require(layout.ids.size<20 && entries.size<20){"20 private documents maximum. Discard confirmed old recovery or keep it and cancel."}
        // Load bounded bytes only AFTER old editor parks; don't allocate inactive engines.
        afterPark(token,callback){
            val opened=index.start(name,kind,sourceUri,readOriginal())
            activateOpened(token,opened,callback)
        }
    }
    /** Park current hot editor, preserve its cold tab row and lastActive intact.
     * Allows a separate PDF/Notebook engine to open only after verified park succeeds. */
    fun parkHot(callback:(Result<State>)->Unit)=begin(callback){token->
        afterPark(token,callback){finish(token,callback)}
    }
    /** Close a tab visually but retain private recovery for explicit reopen. */
    fun close(id:String,callback:(Result<State>)->Unit)=begin(callback){token->
        require(id in layout.ids)
        val remove:()->Unit={
            val rest=layout.ids.filterNot{it==id}
            persist(Layout(rest,layout.last?.takeIf{it in rest} ?: rest.lastOrNull()))
            finish(token,callback)
        }
        if(live?.opened?.entry?.id==id)afterPark(token,callback,remove) else remove()
    }
    /** Caller MUST obtain explicit confirmation. No original file is ever deleted. */
    fun discardConfirmed(id:String,callback:(Result<State>)->Unit)=begin(callback){token->
        require(id in entries)
        val remove:()->Unit={
            index.discard(id);refresh()
            val rest=layout.ids.filterNot{it==id}
            persist(Layout(rest,layout.last?.takeIf{it in rest} ?: rest.lastOrNull()))
            finish(token,callback)
        }
        if(live?.opened?.entry?.id==id)afterPark(token,callback,remove) else remove()
    }
    /** Host destruction, not successful park. Retains verified generations and all cold metadata.
     * Factory contract: callback MUST be invoked once even if host cancelled; partial editor
     * is already disposed on failure. If success arrives late, manager releases it before lock.
     * No ownership is released while create/dispose is still in flight. */
    fun releaseAfterHostDestroyed(onReleased:()->Unit={}){
        if(!closed.compareAndSet(false,true))return
        enqueueRaw {destroyDone=onReleased;drainDestroy()}
    }
    private fun drainDestroy(){
        if(!closed.get() || destroyDone==null || opening!=null || disposing!=null || releasing)return
        releasing=true
        val old=live;live=null
        val called=AtomicBoolean(false)
        val releaseOwner:()->Unit={
            if(called.compareAndSet(false,true))enqueueRaw {
                try{old?.opened?.session?.releaseAfterHostDestroyed()}finally{
                    managerLock.release();managerLockFile.close()
                    val done=destroyDone;destroyDone=null
                    executor.shutdown();done?.invoke()
                }
            }
        }
        if(old==null)releaseOwner()else dispatchEditor{
            try{old.editor.releaseAfterHostDestroyed(releaseOwner)}catch(_:Exception){releaseOwner()}
        }
    }
}
