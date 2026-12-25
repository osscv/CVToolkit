package cv.toolkit.network

import java.net.InetAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class OpenPort(val ip: String, val port: Int)

private const val PARALLEL = 128

/**
 * Tries to connect to every port on every target. [onUpdate] gets the number of ports checked and
 * all open ones so far, about ten times a second, on the caller's own thread.
 */
suspend fun scanPorts(
    targets: List<InetAddress>,
    ports: List<Int>,
    timeoutMs: Int,
    onUpdate: (checked: Int, open: List<OpenPort>) -> Unit,
) = coroutineScope {
    val threads = Dispatchers.IO.limitedParallelism(PARALLEL)
    val total = targets.size * ports.size
    val next = AtomicInteger(0)
    val checked = AtomicInteger(0)
    val found = ConcurrentLinkedQueue<OpenPort>()
    val workers = List(minOf(PARALLEL, total)) {
        launch(threads) {
            while (isActive) {
                val i = next.getAndIncrement()
                if (i >= total) break
                val target = targets[i / ports.size]
                val port = ports[i % ports.size]
                if (connects(target, port, timeoutMs)) found += OpenPort(target.hostAddress.orEmpty(), port)
                checked.incrementAndGet()
            }
        }
    }
    while (workers.any { it.isActive }) {
        delay(100)
        onUpdate(checked.get(), found.toList())
    }
    onUpdate(checked.get(), found.toList())
}
