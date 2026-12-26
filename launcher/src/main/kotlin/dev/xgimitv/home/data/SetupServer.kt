package dev.xgimitv.home.data

import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.setup.HttpRequests
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PageSession
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupAction
import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Plain HTTP on the LAN for the phone page, alive only while the setup screen is. Four workers, because phone browsers
 * open connections that send nothing; each request must arrive whole within [REQUEST_DEADLINE_MS] of being accepted.
 *
 * [check] runs on the main thread and must call its reply once. [stop] may follow the reply at once: an answer that is
 * being written is still finished.
 */
class SetupServer(private val check: (Secret, (PageResponse) -> Unit) -> Unit) {
    private lateinit var session: PageSession
    private val main = Handler(Looper.getMainLooper())
    private var server: ServerSocket? = null
    private var workers: ThreadPoolExecutor? = null
    private var deadlines: ScheduledThreadPoolExecutor? = null

    /** Connections whose request is still being read; closed at [stop]. */
    private val reading: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val pending: MutableSet<CompletableFuture<PageResponse>> = ConcurrentHashMap.newKeySet()

    /**
     * Binds to [address] on the usual port or any free one and returns it; null when neither works. [visit] makes what
     * answers the requests, once the port is known.
     */
    fun start(address: InetAddress, visit: (port: Int) -> PageSession): Int? {
        val socket = bind(address, PORT) ?: bind(address, 0) ?: return null
        session = visit(socket.localPort)
        server = socket
        val pool = ThreadPoolExecutor(THREADS, THREADS, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(2 * THREADS))
        val timer = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
        workers = pool
        deadlines = timer
        Thread({ acceptLoop(socket, pool, timer) }, "halo-setup").start()
        return socket.localPort
    }

    fun stop() {
        closeQuietly(server ?: return)
        server = null
        reading.forEach(::closeQuietly)
        pending.forEach { it.complete(PhonePage.expired()) }
        workers?.shutdown()
        deadlines?.shutdownNow()
    }

    private fun bind(address: InetAddress, port: Int): ServerSocket? {
        val socket = ServerSocket()
        return try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(address, port))
            socket
        } catch (e: IOException) {
            closeQuietly(socket)
            null
        }
    }

    private fun acceptLoop(socket: ServerSocket, pool: ThreadPoolExecutor, timer: ScheduledThreadPoolExecutor) {
        while (true) {
            val client = try {
                socket.accept()
            } catch (e: IOException) {
                return // closed
            }
            try {
                reading += client
                // soTimeout limits one read only; this limits the request, so a slow drip cannot hold a worker.
                val deadline = timer.schedule({ closeQuietly(client) }, REQUEST_DEADLINE_MS, TimeUnit.MILLISECONDS)
                pool.execute {
                    client.use {
                        try {
                            serve(client) { deadline.cancel(false) }
                        } catch (e: IOException) {
                            // The phone went away or was too slow.
                        } finally {
                            reading -= client
                        }
                    }
                }
            } catch (e: RejectedExecutionException) {
                reading -= client
                closeQuietly(client)
            }
        }
    }

    private fun serve(client: Socket, requestRead: () -> Unit) {
        client.soTimeout = READ_TIMEOUT_MS
        val request = HttpRequests.read(BufferedInputStream(client.getInputStream()))
        requestRead()
        reading -= client
        if (request == null) return
        val response = when (val action = session.handle(request)) {
            is SetupAction.Reply -> action.response
            is SetupAction.Check -> await(action.value) ?: return
        }
        client.getOutputStream().apply {
            write(response.bytes())
            flush()
        }
    }

    private fun await(value: Secret): PageResponse? {
        val answer = CompletableFuture<PageResponse>()
        pending += answer
        main.post { check(value) { answer.complete(it) } }
        return try {
            answer.get(CHECK_TIMEOUT_S, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            null
        } catch (e: ExecutionException) {
            null
        } catch (e: InterruptedException) {
            null
        } finally {
            pending -= answer
        }
    }

    private fun closeQuietly(closeable: java.io.Closeable) {
        try {
            closeable.close()
        } catch (e: IOException) {
            // Nothing to do: it is being thrown away.
        }
    }

    private companion object {
        const val PORT = 8765
        const val THREADS = 4
        const val READ_TIMEOUT_MS = 5_000
        const val REQUEST_DEADLINE_MS = 10_000L
        const val CHECK_TIMEOUT_S = 45L
    }
}
