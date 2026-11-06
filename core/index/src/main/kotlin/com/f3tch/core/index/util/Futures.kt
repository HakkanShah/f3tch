package com.f3tch.core.index.util

import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Awaits a Guava [ListenableFuture] from a coroutine.
 *
 * AppSearch's API is Guava-future based. Rather than pull in
 * `kotlinx-coroutines-guava` for one function, this provides the bridge with
 * the two properties that actually matter:
 *
 *  * cancelling the coroutine cancels the future, so abandoning a search
 *    (which happens on literally every keystroke) does not leave index work
 *    running;
 *  * `ExecutionException` is unwrapped, so callers catch the real cause rather
 *    than a wrapper.
 */
suspend fun <T> ListenableFuture<T>.await(): T {
    // Fast path: already done, no continuation machinery needed. This matters
    // because AppSearch often completes synchronously from its cache.
    if (isDone) {
        return try {
            @Suppress("BlockingMethodInNonBlockingContext")
            get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
    return suspendCancellableCoroutine { cont ->
        addListener(FutureCompletion(this, cont), DirectExecutor)
        cont.invokeOnCancellation { cancel(/* mayInterruptIfRunning = */ false) }
    }
}

private class FutureCompletion<T>(
    private val future: ListenableFuture<T>,
    private val cont: CancellableContinuation<T>,
) : Runnable {
    override fun run() {
        try {
            cont.resume(future.get())
        } catch (e: ExecutionException) {
            cont.resumeWithException(e.cause ?: e)
        } catch (e: CancellationException) {
            cont.cancel(e)
        } catch (e: Throwable) {
            cont.resumeWithException(e)
        }
    }
}

/**
 * Runs the listener on whichever thread completed the future.
 *
 * Safe here because the listener only resumes a continuation, which hops to
 * the continuation's own dispatcher anyway.
 */
private object DirectExecutor : Executor {
    override fun execute(command: Runnable) = command.run()
}
