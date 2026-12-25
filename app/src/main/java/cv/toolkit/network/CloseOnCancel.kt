package cv.toolkit.network

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs blocking [work] off the main thread. Blocking calls take no notice of a cancelled coroutine,
 * so [close] ends them from outside: it kills the process, cancels the call or closes the socket as
 * soon as the caller is cancelled, and also once the work is done.
 */
suspend fun <R, T> closeOnCancel(open: () -> R, close: (R) -> Unit, work: CoroutineScope.(R) -> T): T =
    withContext(Dispatchers.IO) {
        val resource = open()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                runCatching { close(resource) }
            }
        }
        try {
            work(resource)
        } catch (e: IOException) {
            ensureActive()
            throw e
        } finally {
            watcher.cancel()
        }
    }
