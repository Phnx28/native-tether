package app.tether.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Process
import android.util.Log
import app.tether.core.WifiLink
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reliable TCP byte pipe over same Wi-Fi LAN or the SIM phone's Wi-Fi hotspot.
 * Carries the exact same P-256 + AES-GCM framed records as L2CAP/GATT with TCP_NODELAY enabled so
 * Opus frames leave immediately without Nagle batching.
 */
class WifiTransport(
    private val socket: Socket,
    private val onRelease: () -> Unit = {},
) : Transport {
    override val label = "wifi"
    override val address: String = socket.inetAddress?.hostAddress ?: "?"
    private val out = socket.getOutputStream()
    private val closed = AtomicBoolean(false)

    init {
        runCatching {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.soTimeout = WifiLink.SO_TIMEOUT_MS
        }
    }

    override fun start(onBytes: (ByteArray, Int) -> Unit, onClosed: () -> Unit) {
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val buf = ByteArray(8192)
            try {
                val input = socket.getInputStream()
                while (!closed.get()) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) onBytes(buf, n)
                }
            } catch (e: IOException) {
                if (!closed.get()) Log.i(TAG, "wifi read ended: ${e.message}")
            } finally {
                close()
                onClosed()
            }
        }, "wifi-rx").start()
    }

    override fun write(bytes: ByteArray) {
        if (closed.get()) throw IOException("closed")
        synchronized(out) {
            out.write(bytes)
            out.flush()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        onRelease()
    }

    companion object {
        const val TAG = "Tether"
    }
}

/**
 * Accepts direct encrypted TCP links from paired clients on the same Wi-Fi LAN or hotspot and
 * advertises `_tether-bridge._tcp.` via mDNS with the host key's short fingerprint.
 */
class WifiServer(
    private val ctx: Context,
    private val staticPublicKey: ByteArray,
    private val onTransport: (Transport) -> Unit,
) {
    private val nsd = ctx.getSystemService(NsdManager::class.java)
    private val runningFlag = AtomicBoolean(false)
    private val activeConns = AtomicInteger(0)
    @Volatile private var server: ServerSocket? = null
    @Volatile var port: Int = 0; private set
    @Volatile private var regListener: NsdManager.RegistrationListener? = null
    @Volatile private var registered = false

    val running: Boolean get() = runningFlag.get()

    fun start() {
        if (!runningFlag.compareAndSet(false, true)) return
        Thread({
            val s = openSocket()
            if (s == null) {
                runningFlag.set(false)
                return@Thread
            }
            server = s
            port = s.localPort
            LinkLog.add("wifi server listening on port $port")
            registerNsd(port)
            try {
                while (runningFlag.get() && !s.isClosed) {
                    val client = s.accept()
                    val count = activeConns.incrementAndGet()
                    if (count > WifiLink.MAX_CONCURRENT_CONNS) {
                        activeConns.decrementAndGet()
                        LinkLog.add("wifi rejected from ${client.inetAddress?.hostAddress}: limit reached")
                        runCatching { client.close() }
                        continue
                    }
                    LinkLog.add("wifi accepted from ${client.inetAddress?.hostAddress}")
                    onTransport(WifiTransport(client) { activeConns.decrementAndGet() })
                }
            } catch (e: IOException) {
                if (runningFlag.get()) Log.i(TAG, "wifi accept ended: ${e.message}")
            } finally {
                stop()
            }
        }, "wifi-accept").apply { isDaemon = true }.start()
    }

    private fun openSocket(): ServerSocket? {
        for (candidate in intArrayOf(WifiLink.DEFAULT_TCP_PORT, 0)) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(candidate))
                }
            } catch (e: IOException) {
                Log.w(TAG, "wifi bind($candidate) failed: ${e.message}")
            }
        }
        return null
    }

    @Synchronized private fun registerNsd(boundPort: Int) {
        if (nsd == null || registered || regListener != null) return
        val info = NsdServiceInfo().apply {
            serviceName = WifiLink.serviceName(staticPublicKey)
            serviceType = WifiLink.SERVICE_TYPE
            port = boundPort
            setAttribute(WifiLink.TXT_VERSION, WifiLink.PROTOCOL_VERSION)
            setAttribute(WifiLink.TXT_FINGERPRINT, WifiLink.shortFingerprint(staticPublicKey))
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                registered = true
                LinkLog.add("wifi nsd registered: ${serviceInfo.serviceName}:$boundPort")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                registered = false
                regListener = null
                Log.w(TAG, "wifi nsd registration failed: $errorCode")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                registered = false
                regListener = null
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                registered = false
                regListener = null
            }
        }
        regListener = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure {
                regListener = null
                Log.w(TAG, "wifi nsd register error: ${it.message}")
            }
    }

    fun reannounce() {
        val p = port
        if (!runningFlag.get() || p <= 0) return
        if (registered) return // avoid duplicate "(2)" mDNS names while already registered
        registerNsd(p)
    }

    @Synchronized private fun unregisterNsd() {
        val l = regListener ?: return
        regListener = null
        registered = false
        runCatching { nsd?.unregisterService(l) }
    }

    fun stop() {
        if (!runningFlag.compareAndSet(true, false)) return
        unregisterNsd()
        runCatching { server?.close() }
        server = null
        port = 0
    }

    companion object {
        const val TAG = "Tether"
    }
}
