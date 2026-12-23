package com.tracap.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import com.tracap.core.cert.CertificateManager
import com.tracap.core.net.Flow
import com.tracap.core.net.FlowTable
import com.tracap.core.net.PerAppResolver
import com.tracap.core.net.QuicDetector
import com.tracap.core.net.TunEngine
import com.tracap.core.protocol.DnsParser
import com.tracap.core.proxy.CaptureSink
import com.tracap.core.proxy.HttpProxyHandler
import com.tracap.core.proxy.InterceptPolicy
import com.tracap.core.proxy.ProxyChain
import com.tracap.core.proxy.ProxyServer
import com.tracap.core.rules.RulePipeline
import com.tracap.core.throttle.NetworkThrottler
import com.tracap.core.tls.TlsInterceptor
import dagger.hilt.android.AndroidEntryPoint
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyStore
import javax.inject.Inject

/**
 * Android [VpnService] that routes the device's IPv4 traffic through Tracap:
 *  - TCP is terminated by [TunEngine] and handed to the local [ProxyServer], which decodes HTTP(S),
 *  - UDP is relayed, with DNS messages parsed into DNS records,
 *  - HTTP/3 (QUIC) is labelled, and refused while decrypting so that clients fall back to TCP.
 *
 * Tracap itself is excluded from the VPN, so its own upstream sockets use the real network.
 * IPv6 is not offered, which makes apps use IPv4 while capturing.
 */
@AndroidEntryPoint
class TracapVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.tracap.core.VPN_START"
        const val ACTION_STOP = "com.tracap.core.VPN_STOP"
        private const val CHANNEL_ID = "tracap_capture"
        private const val NOTIFICATION_ID = 1001
        private const val MTU = 1500
        private const val VPN_ADDRESS = "10.111.222.1"
        private const val VPN_DNS = "10.111.222.2"
        private const val FALLBACK_DNS = "8.8.8.8"
    }

    @Inject lateinit var vpnManager: VpnManager
    @Inject lateinit var dnsSink: DnsCaptureSink
    @Inject lateinit var certManager: CertificateManager
    @Inject lateinit var tls: TlsInterceptor
    @Inject lateinit var proxyChain: ProxyChain
    @Inject lateinit var throttler: NetworkThrottler
    @Inject lateinit var pipeline: RulePipeline
    @Inject lateinit var captureSink: CaptureSink
    @Inject lateinit var flows: FlowTable

    private val dnsParser = DnsParser()
    private val procResolver = PerAppResolver()
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }

    /** One start/stop cycle; the flag tells its reader thread to release the interface. */
    private class Session(val tun: ParcelFileDescriptor) { @Volatile var stopping = false }

    private var session: Session? = null

    /** Whether the user has installed the Tracap CA; without it no app could accept our certificates. */
    @Volatile private var caInstalled = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopCapture(); return START_NOT_STICKY }
            else -> startCapture()
        }
        return START_STICKY
    }

    private fun startCapture() {
        if (session != null) return
        startForeground(NOTIFICATION_ID, buildNotification())
        throttler.config = vpnManager.config.throttle
        val tun = runCatching { establish() }.getOrNull()
        if (tun == null) {
            vpnManager.onError()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val current = Session(tun)
        session = current
        // Generating or loading the CA, and binding the proxy, is too slow for the main thread.
        Thread({ run(current) }, "tracap-reader").start()
    }

    private fun establish(): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Tracap")
            .setMtu(MTU)
            .setBlocking(false)
            .addAddress(VPN_ADDRESS, 24)
            .addDnsServer(VPN_DNS)
            .addRoute("0.0.0.0", 0)
        applyPerAppFilter(builder)
        return builder.establish()
    }

    /** A VPN takes either an allow list or a block list. Tracap must stay outside in both cases. */
    private fun applyPerAppFilter(builder: Builder) {
        val config = vpnManager.config
        val allowed = if (config.perAppFilterEnabled) config.allowedPackages - packageName else emptySet()
        if (allowed.isNotEmpty()) {
            val added = allowed.count { runCatching { builder.addAllowedApplication(it) }.isSuccess }
            if (added > 0) return
        }
        builder.addDisallowedApplication(packageName)
        if (config.perAppFilterEnabled) {
            config.blockedPackages.forEach { runCatching { builder.addDisallowedApplication(it) } }
        }
    }

    private fun run(session: Session) {
        val tun = session.tun
        var proxy: ProxyServer? = null
        var engine: TunEngine? = null
        val output = FileOutputStream(tun.fileDescriptor)
        try {
            caInstalled = isCaInstalled()
            val policy = InterceptPolicy { vpnManager.config.sslDecryptEnabled && caInstalled }
            val server = ProxyServer({ executor ->
                HttpProxyHandler(
                    flows, tls, proxyChain, throttler, pipeline, captureSink, policy, executor, ::packageFor,
                )
            })
            proxy = server
            val port = server.start()
            val tunEngine = TunEngine(
                writePacket = { packet, length -> runCatching { output.write(packet, 0, length) } },
                flows = flows,
                proxyPort = port,
                virtualDns = VPN_DNS,
                dnsServer = ::systemDns,
                blockQuic = { vpnManager.config.sslDecryptEnabled && caInstalled },
                observer = object : TunEngine.Observer {
                    override fun onDnsMessage(payload: ByteArray) {
                        runCatching { dnsParser.parse(payload) }.getOrNull()?.let(dnsSink::onDnsQuery)
                    }

                    override fun onQuicPacket(destAddress: String, payload: ByteArray) {
                        QuicDetector.describe(payload)?.takeIf { it.isInitial }
                            ?.let { dnsSink.onQuicFlow(destAddress, it.version) }
                    }

                    override fun onConnectionCount(count: Int) {
                        vpnManager.updateStats { it.copy(activeConnections = count) }
                    }
                },
                mtu = MTU,
            )
            engine = tunEngine
            tunEngine.start()
            if (session.stopping) return
            vpnManager.onRunning()
            readLoop(session, tunEngine)
        } catch (_: Exception) {
            if (!session.stopping) Handler(mainLooper).post { stopCapture(); vpnManager.onError() }
        } finally {
            engine?.stop()
            proxy?.stop()
            runCatching { tun.close() }
        }
    }

    private fun readLoop(session: Session, engine: TunEngine) {
        val tun = session.tun
        val input = FileInputStream(tun.fileDescriptor)
        val buffer = ByteArray(32 * 1024)
        val poll = arrayOf(StructPollfd().apply { fd = tun.fileDescriptor; events = OsConstants.POLLIN.toShort() })
        while (!session.stopping) {
            // Polling with a timeout, because closing the interface does not wake a blocked read.
            if (Os.poll(poll, 500) == 0) continue
            val length = input.read(buffer)
            if (length > 0) engine.submit(buffer, length)
            else if (poll[0].revents.toInt() and OsConstants.POLLIN == 0) throw java.io.IOException("VPN revoked")
        }
    }

    private fun systemDns(): InetAddress {
        val servers = connectivity.activeNetwork?.let(connectivity::getLinkProperties)?.dnsServers.orEmpty()
        return servers.firstOrNull { it.hostAddress != VPN_DNS } ?: InetAddress.getByName(FALLBACK_DNS)
    }

    private fun isCaInstalled(): Boolean = runCatching {
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        store.getCertificateAlias(certManager.caCertificate ) != null
    }.getOrDefault(false)

    private fun packageFor(flow: Flow): String? {
        val uid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                connectivity.getConnectionOwnerUid(
                    OsConstants.IPPROTO_TCP,
                    InetSocketAddress(flow.sourceAddress, flow.sourcePort),
                    InetSocketAddress(flow.destAddress, flow.destPort),
                )
            }.getOrDefault(Process.INVALID_UID)
        } else {
            procResolver.uidForLocalPort(flow.sourcePort, "tcp6").takeIf { it >= 0 }
                ?: procResolver.uidForLocalPort(flow.sourcePort, "tcp")
        }
        if (uid < 0) return null
        return packageManager.getPackagesForUid(uid)?.firstOrNull() ?: "uid:$uid"
    }

    private fun stopCapture() {
        val current = session ?: return
        session = null
        // The reader thread notices shortly and releases the interface itself, so the descriptor
        // is never closed while it is still being read.
        current.stopping = true
        vpnManager.updateStats { it.copy(activeConnections = 0) }
        vpnManager.onStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() = stopCapture()

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Tracap Capture", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pending = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setContentTitle("Tracap is capturing traffic")
            .setContentText("Tap to open")
            .setSmallIcon(com.tracap.core.R.drawable.ic_stat_capture)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }
}
