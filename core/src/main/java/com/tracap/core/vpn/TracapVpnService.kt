package com.tracap.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.tracap.core.net.ConnectionTracker
import com.tracap.core.net.PacketParser
import com.tracap.core.net.QuicDetector
import com.tracap.core.net.UdpForwarder
import com.tracap.core.net.IpProto
import com.tracap.core.protocol.DnsParser
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject

/**
 * Android [VpnService] that creates a TUN interface, reads raw IP packets, and routes them:
 *  - TCP HTTP/HTTPS flows are handed to the local proxy (via the established TUN routing),
 *  - UDP:53 (DNS) is forwarded and parsed into DNS records,
 *  - UDP:443 (QUIC/HTTP-3) is detected and labelled (encrypted; not decoded).
 *
 * This is the no-root capture path. It requests only the VPN transport; it does not modify
 * system state.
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
    }

    @Inject lateinit var vpnManager: VpnManager
    @Inject lateinit var dnsSink: DnsCaptureSink

    private val packetParser = PacketParser()
    private val dnsParser = DnsParser()
    private val udpForwarder by lazy { UdpForwarder(protect = { protect(it) }) }
    private val tracker = ConnectionTracker()

    private var tunInterface: ParcelFileDescriptor? = null
    private var scope: CoroutineScope? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopCapture(); return START_NOT_STICKY }
            else -> startCapture()
        }
        return START_STICKY
    }

    private fun startCapture() {
        if (tunInterface != null) return
        startForeground(NOTIFICATION_ID, buildNotification())
        val builder = Builder()
            .setSession("Tracap")
            .setMtu(MTU)
            .addAddress(VPN_ADDRESS, 24)
            .addDnsServer(VPN_DNS)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
        applyPerAppFilter(builder)

        val tun = runCatching { builder.establish() }.getOrNull()
        if (tun == null) { vpnManager.onError(); stopSelf(); return }
        tunInterface = tun
        vpnManager.onRunning()

        val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serviceScope
        serviceScope.launch { readLoop(tun) }
    }

    private fun applyPerAppFilter(builder: Builder) {
        val config = vpnManager.config
        if (!config.perAppFilterEnabled) return
        runCatching {
            config.allowedPackages.forEach { builder.addAllowedApplication(it) }
            config.blockedPackages.forEach { builder.addDisallowedApplication(it) }
        }
    }

    private suspend fun readLoop(tun: ParcelFileDescriptor) {
        val input = FileInputStream(tun.fileDescriptor)
        val output = FileOutputStream(tun.fileDescriptor)
        val buffer = ByteArray(MTU)
        val currentScope = scope ?: return
        while (currentScope.isActive) {
            val length = runCatching { input.read(buffer) }.getOrDefault(-1)
            if (length <= 0) continue
            val ip = packetParser.parseIp(buffer, length) ?: continue
            when (ip.protocol) {
                IpProto.UDP -> handleUdp(buffer, length, ip, output)
                IpProto.TCP -> handleTcp(buffer, length, ip)
            }
            vpnManager.updateStats { it.copy(activeConnections = tracker.activeCount) }
        }
    }

    private suspend fun handleUdp(buffer: ByteArray, length: Int, ip: com.tracap.core.net.IpHeader, out: FileOutputStream) {
        val udp = packetParser.parseUdp(buffer, ip.payloadOffset, length) ?: return
        val payload = buffer.copyOfRange(udp.payloadOffset, length)
        when {
            udp.destPort == 53 -> {
                dnsParser.parse(payload)?.let { dnsSink.onDnsQuery(it) }
                udpForwarder.forward(ip.destAddress, udp.destPort, payload)
            }
            QuicDetector.isLikelyQuic(udp, payload) -> {
                QuicDetector.describe(payload)?.let { dnsSink.onQuicFlow(ip.destAddress, it.version) }
            }
        }
    }

    private fun handleTcp(buffer: ByteArray, length: Int, ip: com.tracap.core.net.IpHeader) {
        val tcp = packetParser.parseTcp(buffer, ip.payloadOffset, length) ?: return
        val info = com.tracap.data.model.ConnectionInfo(
            sourceAddress = ip.sourceAddress, sourcePort = tcp.sourcePort,
            destAddress = ip.destAddress, destPort = tcp.destPort,
            protocol = com.tracap.data.model.Protocol.TCP,
        )
        val conn = tracker.getOrCreate(com.tracap.core.net.TcpConnection(info))
        conn.onSegment(tcp, length - tcp.payloadOffset)
        // Full TCP reassembly + proxy hand-off is performed by the user-space proxy bridge;
        // this records flow state for per-connection stats and the connection list.
        tracker.sweep()
    }

    private fun stopCapture() {
        vpnManager.updateStats { CaptureStats() }
        scope?.cancel()
        scope = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        vpnManager.onStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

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
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Tracap is capturing traffic")
            .setContentText("Tap to open")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }
}
