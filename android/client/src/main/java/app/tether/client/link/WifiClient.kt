package app.tether.client.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Process
import app.tether.core.WifiEndpoint
import app.tether.core.WifiLink
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency TCP pipe over Wi-Fi LAN or the SIM phone's hotspot (`TCP_NODELAY = true`).
 * All writes happen on a dedicated background executor so main-thread callers never throw
 * `NetworkOnMainThreadException`.
 */
class WifiPipe(private val socket: Socket, val endpoint: String) : Pipe {
    override val label = "wifi"
    private val out = socket.getOutputStream()
    private val closed = AtomicBoolean(false)
    private val tx = Executors.newSingleThreadExecutor { r -> Thread(r, "tether-wifi-tx").apply { isDaemon = true } }
    private val queuedBytes = AtomicInteger(0)
    @Volatile private var onClosedCb: ((String) -> Unit)? = null

    override val backlog: Int get() = queuedBytes.get()

    init {
        runCatching {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.soTimeout = WifiLink.SO_TIMEOUT_MS
        }
    }

    fun startReader(onBytes: (ByteArray, Int) -> Unit, onClosed: (String) -> Unit) {
        onClosedCb = onClosed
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
                onClosed("eof")
            } catch (e: IOException) {
                onClosed(if (closed.get()) "closed" else "${e.javaClass.simpleName}: ${e.message}")
            } finally {
                close()
            }
        }, "tether-wifi-rx").start()
    }

    override fun write(bytes: ByteArray) {
        if (closed.get()) return
        val copy = bytes.copyOf()
        queuedBytes.addAndGet(copy.size)
        try {
            tx.execute {
                if (closed.get()) {
                    queuedBytes.addAndGet(-copy.size)
                    return@execute
                }
                try {
                    out.write(copy)
                    out.flush()
                } catch (t: Throwable) {
                    if (!closed.get()) {
                        val reason = "${t.javaClass.simpleName}: ${t.message}"
                        close()
                        onClosedCb?.invoke(reason)
                    }
                } finally {
                    queuedBytes.updateAndGet { (it - copy.size).coerceAtLeast(0) }
                }
            }
        } catch (_: Throwable) {
            queuedBytes.updateAndGet { (it - copy.size).coerceAtLeast(0) }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        tx.shutdownNow()
        runCatching { socket.close() }
    }
}

/** Discovers the paired SIM phone over mDNS (`_tether-bridge._tcp.`) and dials its TCP listener. */
class WifiClient(
    ctx: Context,
    private val fingerprint: () -> String?,
    private val lastEndpoint: () -> String?,
    private val hasActiveWifi: () -> Boolean,
    private val onConnected: (WifiPipe) -> Unit,
    private val log: (String) -> Unit,
) {
    private val nsd = ctx.getSystemService(NsdManager::class.java)
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "tether-wifi-dial").apply { isDaemon = true } }
    private val discovering = AtomicBoolean(false)
    private val connecting = AtomicBoolean(false)
    private val resolving = AtomicBoolean(false)
    @Volatile private var discoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile private var serviceCallback: Any? = null
    @Volatile private var resolvedEndpoint: WifiEndpoint? = null

    fun probeOnce() {
        if (hasActiveWifi() || connecting.get()) return
        val targets = listOfNotNull(resolvedEndpoint, WifiLink.parseEndpoint(lastEndpoint())).distinct()
        if (targets.isEmpty()) return
        io.execute {
            for (ep in targets) {
                if (tryConnect(ep)) return@execute
            }
        }
    }

    fun startDiscovery() {
        if (nsd == null || !discovering.compareAndSet(false, true)) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                log("wifi nsd discovery started")
            }
            override fun onServiceFound(service: NsdServiceInfo) {
                val expected = fingerprint() ?: return
                val rawName = service.serviceName
                if (!rawName.startsWith(WifiLink.SERVICE_NAME_PREFIX)) return
                val suffix = rawName.removePrefix(WifiLink.SERVICE_NAME_PREFIX).substringBefore(' ').trim()
                if (!WifiLink.matchesFingerprint(expected, suffix)) return
                log("wifi nsd found $rawName")
                resolve(service, expected, suffix)
            }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) { discovering.set(false) }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                discovering.set(false)
                log("wifi nsd start failed: $errorCode")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { discovering.set(false) }
        }
        discoveryListener = listener
        runCatching { nsd.discoverServices(WifiLink.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure {
                discovering.set(false)
                log("wifi nsd discover error: ${it.message}")
            }
    }

    private fun resolve(service: NsdServiceInfo, expected: String, suffix: String) {
        val mgr = nsd ?: return
        if (Build.VERSION.SDK_INT >= 34) {
            unregisterInfoCallback()
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    log("wifi nsd callback failed: $errorCode")
                }
                override fun onServiceUpdated(info: NsdServiceInfo) {
                    handleResolved(info, expected, suffix)
                }
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            serviceCallback = cb
            runCatching { mgr.registerServiceInfoCallback(service, io, cb) }
                .onFailure { log("wifi nsd registerInfoCallback error: ${it.message}") }
            return
        }
        if (!resolving.compareAndSet(false, true)) return
        @Suppress("DEPRECATION")
        mgr.resolveService(service, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                resolving.set(false)
                log("wifi nsd resolve failed: $errorCode")
            }
            override fun onServiceResolved(info: NsdServiceInfo) {
                resolving.set(false)
                handleResolved(info, expected, suffix)
            }
        })
    }

    private fun handleResolved(info: NsdServiceInfo, expected: String, suffix: String) {
        val host = if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                ?: info.hostAddresses.firstOrNull()?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        } ?: return
        val fpAttr = info.attributes[WifiLink.TXT_FINGERPRINT]?.toString(Charsets.UTF_8)
        if (fpAttr != null && !WifiLink.matchesFingerprint(expected, fpAttr)) return
        val ep = WifiEndpoint(host, info.port, fpAttr ?: suffix)
        resolvedEndpoint = ep
        log("wifi nsd resolved ${ep.host}:${ep.port}")
        io.execute { tryConnect(ep) }
    }

    private fun unregisterInfoCallback() {
        val cb = serviceCallback ?: return
        serviceCallback = null
        if (Build.VERSION.SDK_INT >= 34 && cb is NsdManager.ServiceInfoCallback) {
            runCatching { nsd?.unregisterServiceInfoCallback(cb) }
        }
    }

    fun stopDiscovery() {
        unregisterInfoCallback()
        val l = discoveryListener ?: return
        discoveryListener = null
        discovering.set(false)
        runCatching { nsd?.stopServiceDiscovery(l) }
    }

    private fun tryConnect(ep: WifiEndpoint): Boolean {
        if (hasActiveWifi() || !connecting.compareAndSet(false, true)) return false
        var socket: Socket? = null
        return try {
            val s = Socket()
            socket = s
            s.connect(InetSocketAddress(ep.host, ep.port), WifiLink.CONNECT_TIMEOUT_MS)
            val label = WifiLink.formatEndpoint(ep.host, ep.port)
            log("wifi connected to $label")
            onConnected(WifiPipe(s, label))
            true
        } catch (t: Throwable) {
            log("wifi connect ${ep.host}:${ep.port} failed: ${t.javaClass.simpleName}: ${t.message}")
            runCatching { socket?.close() }
            false
        } finally {
            connecting.set(false)
        }
    }
}
