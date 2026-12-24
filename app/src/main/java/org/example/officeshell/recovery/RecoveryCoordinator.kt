package org.example.officeshell.recovery

import java.io.InputStream
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One editor session. Dispatch editor capture and result callbacks to its UI thread
 * via dispatchEditor; all hashing/validation/storage happens on one worker.
 * Every editor mutation must synchronously signal changed() before asynchronous
 * capture result delivery; capture must serialize editor revision to immutable bytes.
 */
class RecoveryCoordinator(
    private val session: RecoveryStore.Session,
    private val dispatchEditor: (()->Unit)->Unit,
    private val capture: ((Result<ByteArray>)->Unit)->Unit,
    private val onState: (State)->Unit,
    private val debounceMs: Long = 1200,
    private val maxIntervalMs: Long = 10000,
    private val timeoutMs: Long = 30000,
    private val retryMs: Long = 5000,
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
) {
    enum class State { CHECKPOINTING, DIRTY, VERIFIED, FAILED, PARKED }
    init { require(debounceMs > 0 && maxIntervalMs >= debounceMs && timeoutMs > 0 && retryMs > 0) }
    private var firstDirtyAt: Long? = null
    private var timer: ScheduledFuture<*>? = null
    private var deadline: ScheduledFuture<*>? = null
    private var request = 0L
    private var inFlight = false
    private var failedNotified = false
    private var backgroundRequested = false
    private val closed = AtomicBoolean(false)
    private val destroyed = AtomicBoolean(false)
    private val waiters = mutableListOf<(Result<RecoveryStore.Restored>)->Unit>()
    private fun state(value:State) = dispatchEditor { if(!destroyed.get()) onState(value) }
    private fun now() = System.nanoTime()/1_000_000L
    private fun submit(block:()->Unit) {
        if (!closed.get()) try { executor.execute(block) } catch (_:java.util.concurrent.RejectedExecutionException) { }
    }
    fun changed() = submit {
        session.markDirty()
        if (firstDirtyAt == null) firstDirtyAt = now()
        state(State.DIRTY)
        schedule()
    }
    private fun schedule(delay: Long? = null) {
        timer?.cancel(false)
        if (inFlight || closed.get()) return
        val first=firstDirtyAt ?: return
        val next= delay ?: minOf(debounceMs,maxOf(0,maxIntervalMs-(now()-first)))
        timer=executor.schedule({ start() },next,TimeUnit.MILLISECONDS)
    }
    private fun start() {
        if (closed.get() || inFlight) return
        timer?.cancel(false)
        if (session.mayUnload()) {
            firstDirtyAt=null
            complete(Result.success(session.restore()))
            return
        }
        inFlight=true
        val id=++request
        val token=session.token()
        state(State.CHECKPOINTING)
        deadline=executor.schedule({ finished(id,token,Result.failure(java.io.IOException("Snapshot timed out"))) }, timeoutMs,TimeUnit.MILLISECONDS)
        dispatchEditor {
            if(destroyed.get()) return@dispatchEditor
            try {
                capture { answer -> submit { finished(id,token,answer) } }
            } catch (e:Exception) { submit { finished(id,token,Result.failure(e)) } }
        }
    }
    private fun finished(id:Long,token:RecoveryStore.Revision,result:Result<ByteArray>) {
        if (!inFlight || request!=id || closed.get()) return
        inFlight=false
        deadline?.cancel(false)
        try {
            when(session.checkpoint(token,result.getOrThrow())) {
                RecoveryStore.Commit.STALE -> {
                    // New edits arrived after capture began. Never promote outdated bytes.
                    if(firstDirtyAt==null) firstDirtyAt=now()
                    state(State.DIRTY)
                    schedule(if(waiters.isNotEmpty() || backgroundRequested) 0 else null)
                }
                else -> {
                    firstDirtyAt=null; failedNotified=false; backgroundRequested=false
                    state(State.VERIFIED)
                    complete(Result.success(session.restore()))
                }
            }
        } catch(e:Exception) {
            backgroundRequested=false
            if(!failedNotified){state(State.FAILED);failedNotified=true}
            complete(Result.failure(e))
            // Retain editor view + private prior generation; retry slowly, no repeated banner.
            if(firstDirtyAt==null) firstDirtyAt=now()
            schedule(retryMs)
        }
    }
    private fun complete(result:Result<RecoveryStore.Restored>) {
        val callbacks=waiters.toList(); waiters.clear()
        callbacks.forEach { callback -> dispatchEditor { if(!destroyed.get()) callback(result) } }
    }
    /** Best effort early lifecycle checkpoint; never marks a dirty revision verified without capture. */
    fun checkpointOnBackground() = submit {
        if(!session.mayUnload()){backgroundRequested=true;start()}
    }
    /** UI may disable editing whilst flushing for Save Copy or park. No blocking on UI. */
    fun flush(callback:(Result<RecoveryStore.Restored>)->Unit) = submit {
        waiters += callback
        start()
    }
    /** Do not destroy the live editor until callback succeeds. */
    fun park(callback:(Result<Unit>)->Unit) {
        flush { result ->
            if(result.isFailure) { callback(Result.failure(result.exceptionOrNull()!!)); return@flush }
            submit {
                try {
                    session.close() // still checks latest dirty revision; refuses a late edit
                    closed.set(true); timer?.cancel(false); deadline?.cancel(false)
                    state(State.PARKED)
                    dispatchEditor { if(!destroyed.get()) callback(Result.success(Unit)) }
                    executor.shutdown()
                } catch(e:Exception) { dispatchEditor { if(!destroyed.get()) callback(Result.failure(e)) } }
            }
        }
    }
    /** Call after unexpected Activity/editor destruction. No attempts to capture a dead editor.
     * Cancel pending work; wait for any active IO operation, release lock, retain last verified bytes.
     * Do not use for deliberate close: park() is the required normal path. */
    fun releaseAfterHostDestroyed(onReleased:(Boolean)->Unit = {}) {
        if(!destroyed.compareAndSet(false,true)) return
        if(!closed.compareAndSet(false,true)) { onReleased(false); return }
        try {
            executor.execute {
                timer?.cancel(false);deadline?.cancel(false);waiters.clear()
                val lost = session.releaseAfterHostDestroyed()
                // This optional callback is non-UI and may be used for diagnostics, never content.
                try { onReleased(lost) } finally { executor.shutdown() }
            }
        } catch (_:java.util.concurrent.RejectedExecutionException) {
            // Normal park may have already shut down the executor and released the session.
        }
    }
    /** Call only with a newly selected SAF output URI distinct from the original. */
    fun exportVerified(write:(ByteArray)->Unit,readBack:()->InputStream,callback:(Result<Unit>)->Unit) {
        flush { result ->
            if(result.isFailure){ callback(Result.failure(result.exceptionOrNull()!!));return@flush }
            submit {
                val exported=runCatching { session.exportVerified(write,readBack) }
                dispatchEditor { if(!destroyed.get()) callback(exported) }
            }
        }
    }
}
