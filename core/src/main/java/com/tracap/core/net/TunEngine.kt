package com.tracap.core.net

import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * User-space IPv4 TCP/UDP relay between a TUN interface and ordinary sockets.
 *
 * TCP connections are terminated here and bridged to the local proxy over loopback; the
 * original destination is published in [flows], keyed by the bridge socket's local port.
 * UDP datagrams are relayed to their destination, with [virtualDns] mapped to the device's
 * real DNS server. All connection state is owned by the single engine thread.
 */
class TunEngine(
    private val writePacket: (ByteArray, Int) -> Unit,
    private val flows: FlowTable,
    private val proxyPort: Int,
    private val virtualDns: String,
    private val dnsServer: () -> InetAddress,
    private val blockQuic: () -> Boolean = { false },
    private val observer: Observer = object : Observer {},
    mtu: Int = 1500,
) {
    interface Observer {
        fun onDnsMessage(payload: ByteArray) {}
        fun onQuicPacket(destAddress: String, payload: ByteArray) {}
        fun onConnectionCount(count: Int) {}
    }

    private data class Key(val srcIp: Int, val srcPort: Int, val dstIp: Int, val dstPort: Int)

    private val selector = Selector.open()
    private val incoming = ArrayBlockingQueue<ByteArray>(1024)
    private val builder = PacketBuilder(mtu)
    private val parser = PacketParser()
    private val tcp = HashMap<Key, TcpSession>()
    private val udp = LinkedHashMap<Key, UdpSession>(16, 0.75f, true)
    private val scratch = ByteBuffer.allocate(65_535)
    private val virtualDnsIp = ipToInt(InetAddress.getByName(virtualDns).address, 0)
    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private var isn = (System.nanoTime() ushr 3).toInt()

    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread(::loop, "tracap-tun").apply { start() }
    }

    fun stop() {
        running = false
        selector.wakeup()
        if (Thread.currentThread() !== thread) thread?.join(2_000)
    }

    /** Hands over one packet read from the TUN interface, blocking briefly when the engine is busy. */
    fun submit(packet: ByteArray, length: Int) {
        val copy = packet.copyOf(length)
        while (running && !incoming.offer(copy, 200, TimeUnit.MILLISECONDS)) selector.wakeup()
        selector.wakeup()
    }

    private fun loop() {
        var lastTick = 0L
        var lastCount = -1
        try {
            while (running) {
                selector.select(TICK_MS)
                while (true) {
                    val packet = incoming.poll() ?: break
                    // One malformed packet must never take the whole VPN down.
                    runCatching { onPacket(packet) }
                }
                val ready = selector.selectedKeys().iterator()
                while (ready.hasNext()) {
                    val key = ready.next()
                    ready.remove()
                    if (key.isValid) when (val session = key.attachment()) {
                        is TcpSession -> session.onReady(key)
                        is UdpSession -> session.onReady()
                    }
                }
                val now = now()
                if (now - lastTick >= TICK_MS) {
                    lastTick = now
                    tcp.values.toList().forEach { it.onTick(now) }
                    udp.values.filter { now - it.lastActive > it.timeoutMs }.forEach { it.close() }
                }
                if (tcp.size != lastCount) {
                    lastCount = tcp.size
                    observer.onConnectionCount(lastCount)
                }
            }
        } finally {
            tcp.values.toList().forEach { it.abort() }
            udp.values.toList().forEach { it.close() }
            selector.close()
        }
    }

    private fun onPacket(p: ByteArray) {
        val ip = parser.parseIp(p) ?: return
        if (ip.version != 4 || ip.totalLength > p.size || ip.headerLength < 20) return
        // Fragments other than whole datagrams cannot be matched to a flow.
        if (((p[6].toInt() and 0x3F) shl 8) or (p[7].toInt() and 0xFF) != 0) return
        when (ip.protocol) {
            IpProto.TCP -> onTcp(p, ip)
            IpProto.UDP -> onUdp(p, ip)
        }
    }

    // -- UDP --

    private fun onUdp(p: ByteArray, ip: IpHeader) {
        val header = parser.parseUdp(p, ip.payloadOffset, ip.totalLength) ?: return
        val payload = p.copyOfRange(header.payloadOffset, ip.totalLength)
        val key = Key(ipToInt(p, 12), header.sourcePort, ipToInt(p, 16), header.destPort)
        if (header.destPort == 443) {
            if (QuicDetector.isLikelyQuic(header, payload)) observer.onQuicPacket(ip.destAddress, payload)
            // Without HTTP/3, clients fall back to TCP, which the proxy can read.
            if (blockQuic()) return
        }
        val session = udp[key] ?: runCatching { UdpSession(key) }.getOrNull() ?: return
        session.send(payload)
    }

    private inner class UdpSession(val key: Key) {
        private val isDns = key.dstPort == 53
        val timeoutMs = if (isDns) 10_000L else 120_000L
        var lastActive = now()
        private val channel = DatagramChannel.open()

        init {
            try {
                channel.configureBlocking(false)
                val target = if (key.dstIp == virtualDnsIp) dnsServer() else intToAddress(key.dstIp)
                channel.connect(InetSocketAddress(target, key.dstPort))
                channel.register(selector, SelectionKey.OP_READ, this)
            } catch (e: Exception) {
                channel.close()
                throw e
            }
            udp[key] = this
            if (udp.size > MAX_UDP) udp.values.first().close()
        }

        fun send(payload: ByteArray) {
            lastActive = now()
            runCatching { channel.write(ByteBuffer.wrap(payload)) }.onFailure { close() }
        }

        fun onReady() {
            try {
                while (true) {
                    scratch.clear()
                    if (channel.read(scratch) <= 0) {
                        if (scratch.position() == 0) return
                    }
                    val length = scratch.position()
                    lastActive = now()
                    if (isDns) observer.onDnsMessage(scratch.array().copyOf(length))
                    builder.udp(key.dstIp, key.dstPort, key.srcIp, key.srcPort, scratch.array(), length, writePacket)
                }
            } catch (_: Exception) {
                close()
            }
        }

        fun close() {
            udp.remove(key)
            runCatching { channel.close() }
        }
    }

    // -- TCP --

    private fun onTcp(p: ByteArray, ip: IpHeader) {
        val header = parser.parseTcp(p, ip.payloadOffset, ip.totalLength) ?: return
        if (header.dataOffset < 20 || header.payloadOffset > ip.totalLength) return
        val key = Key(ipToInt(p, 12), header.sourcePort, ipToInt(p, 16), header.destPort)
        val length = ip.totalLength - header.payloadOffset
        var session = tcp[key]
        if (header.syn && !header.ack) {
            if (session != null && session.matchesSyn(header)) { session.sendSynAck(); return }
            session?.abort()
            // Nothing but plain DNS lives on the virtual address (e.g. no DNS-over-TLS).
            session = if (key.dstIp == virtualDnsIp && key.dstPort != 53) null
            else runCatching { TcpSession(key, ip, header, p) }.getOrNull()
            if (session == null) reset(key, header, length)
            return
        }
        if (session == null) {
            if (!header.rst) reset(key, header, length)
            return
        }
        session.onSegment(p, header, length)
    }

    /** Refuses a segment that belongs to no known connection. */
    private fun reset(key: Key, h: TcpHeader, length: Int) {
        val consumed = length + (if (h.syn) 1 else 0) + (if (h.fin) 1 else 0)
        val seq = if (h.ack) h.ackNumber.toInt() else 0
        val size = builder.tcp(
            key.dstIp, key.dstPort, key.srcIp, key.srcPort,
            seq, h.sequence.toInt() + consumed, RST or ACK, 0,
        )
        writePacket(builder.buffer, size)
    }

    private inner class TcpSession(val key: Key, ip: IpHeader, syn: TcpHeader, packet: ByteArray) {
        private val flow = Flow(
            ip.sourceAddress, key.srcPort,
            if (key.dstIp == virtualDnsIp) dnsServer().hostAddress ?: ip.destAddress else ip.destAddress,
            key.dstPort,
        )
        private val channel = SocketChannel.open()
        private val selection: SelectionKey
        private val localPort: Int

        // App -> proxy.
        private val clientIsn = syn.sequence.toInt()
        private var rcvNxt = clientIsn + 1
        private val pending = ArrayDeque<ByteBuffer>()
        private var pendingBytes = 0
        private var advertised = RECEIVE_WINDOW
        private var clientFin = false
        private var outputShut = false

        // Proxy -> app. [ring] holds every byte from sndUna that the app has not acknowledged.
        private val ring = ByteArray(SEND_BUFFER)
        private var ringStart = 0
        private var buffered = 0
        private var sndUna = isn.also { isn += 64_123 }
        private var sndNxt = sndUna
        private var sndMax = sndUna
        private var peerWindow = syn.windowSize
        private val peerScale: Int
        private val mss: Int
        private var synAcked = false
        private var proxyEof = false
        private var finAcked = false
        private var duplicateAcks = 0
        private var retries = 0
        private var lastProgress = now()
        private var lastActive = now()

        init {
            var peerMss = 536
            var scale = -1
            var i = ip.payloadOffset + 20
            val end = syn.payloadOffset
            while (i < end) {
                val kind = packet[i].toInt()
                if (kind == 0) break
                if (kind == 1) { i++; continue }
                val size = if (i + 1 < end) packet[i + 1].toInt() and 0xFF else 0
                if (size < 2 || i + size > end) break
                if (kind == 2 && size == 4) {
                    peerMss = ((packet[i + 2].toInt() and 0xFF) shl 8) or (packet[i + 3].toInt() and 0xFF)
                }
                if (kind == 3 && size == 3) scale = (packet[i + 2].toInt() and 0xFF).coerceAtMost(14)
                i += size
            }
            mss = peerMss.coerceIn(88, builder.maxTcpPayload)
            peerScale = scale
            try {
                channel.configureBlocking(false)
                channel.socket().tcpNoDelay = true
                channel.socket().bind(InetSocketAddress(loopback, 0))
                localPort = channel.socket().localPort
                flows.register(localPort, flow)
                val connected = channel.connect(InetSocketAddress(loopback, proxyPort))
                selection = channel.register(
                    selector, if (connected) SelectionKey.OP_READ else SelectionKey.OP_CONNECT, this,
                )
            } catch (e: Exception) {
                channel.close()
                throw e
            }
            tcp[key] = this
            sendSynAck()
        }

        fun matchesSyn(h: TcpHeader) = h.sequence.toInt() == clientIsn

        fun sendSynAck() {
            val m = builder.maxTcpPayload
            val options = if (peerScale >= 0) {
                byteArrayOf(2, 4, (m ushr 8).toByte(), m.toByte(), 1, 3, 3, 0)
            } else {
                byteArrayOf(2, 4, (m ushr 8).toByte(), m.toByte())
            }
            send(sndUna, SYN or ACK, options = options)
            if (sndMax == sndUna) { sndMax = sndUna + 1; sndNxt = sndMax }
        }

        fun onSegment(p: ByteArray, h: TcpHeader, length: Int) {
            val seq = h.sequence.toInt()
            lastActive = now()
            if (h.rst) {
                // Accept a reset only inside the window, so stale packets cannot kill the flow.
                if (seq - rcvNxt in 0..RECEIVE_WINDOW) close()
                return
            }
            if (!h.ack) return
            onAck(h, length)
            if (tcp[key] !== this) return
            if (length == 0 && !h.fin) {
                // Answers keep-alive and zero-window probes, which sit just below the window.
                if (seq != rcvNxt) sendAck()
                return
            }
            val skip = rcvNxt - seq
            if (skip < 0 || skip > length || (skip == length && !h.fin) || clientFin) { sendAck(); return }
            val take = minOf(length - skip, RECEIVE_WINDOW - pendingBytes)
            if (take > 0) {
                flow.onClientBytes(p, h.payloadOffset + skip, take)
                rcvNxt += take
                pending.addLast(ByteBuffer.wrap(p, h.payloadOffset + skip, take))
                pendingBytes += take
            }
            if (h.fin && skip + take == length) {
                rcvNxt += 1
                clientFin = true
                flow.onClientEnd()
            }
            if (!flushToProxy()) return
            sendAck()
        }

        private fun onAck(h: TcpHeader, length: Int) {
            val ack = h.ackNumber.toInt()
            if (ack - sndMax > 0 || ack - sndUna < 0) return
            val window = if (peerScale > 0) h.windowSize shl peerScale else h.windowSize
            val windowChanged = window != peerWindow
            peerWindow = window
            // The app is alive even if it is not reading; keep probing rather than giving up.
            retries = minOf(retries, 4)
            var acked = ack - sndUna
            if (acked > 0) {
                if (!synAcked) { synAcked = true; acked -= 1 }
                val data = minOf(acked, buffered)
                ringStart = (ringStart + data) % SEND_BUFFER
                buffered -= data
                if (acked > data) finAcked = true
                sndUna = ack
                if (sndNxt - sndUna < 0) sndNxt = sndUna
                duplicateAcks = 0
                retries = 0
                lastProgress = now()
            } else if (length == 0 && !windowChanged && !h.fin && sndMax != sndUna) {
                if (++duplicateAcks == 3) sndNxt = sndUna
            }
            transmit()
            updateInterest()
            closeIfDone()
        }

        fun onReady(k: SelectionKey) {
            try {
                if (k.isConnectable) {
                    channel.finishConnect()
                    k.interestOps(0)
                    if (!flushToProxy()) return
                }
                if (k.isValid && k.isWritable) {
                    if (!flushToProxy()) return
                    if (RECEIVE_WINDOW - pendingBytes - advertised >= RECEIVE_WINDOW / 2) sendAck()
                }
                if (k.isValid && k.isReadable) readFromProxy()
                updateInterest()
                closeIfDone()
            } catch (_: Exception) {
                abort()
            }
        }

        private fun readFromProxy() {
            while (buffered < SEND_BUFFER && !proxyEof) {
                scratch.clear()
                scratch.limit(minOf(scratch.capacity(), SEND_BUFFER - buffered))
                val n = channel.read(scratch)
                if (n == 0) break
                if (n < 0) { proxyEof = true; break }
                if (buffered == 0) lastProgress = now()
                val at = (ringStart + buffered) % SEND_BUFFER
                val first = minOf(n, SEND_BUFFER - at)
                System.arraycopy(scratch.array(), 0, ring, at, first)
                System.arraycopy(scratch.array(), first, ring, 0, n - first)
                buffered += n
            }
            transmit()
        }

        /** Sends whatever the app's receive window allows, then the FIN once all data is out. */
        private fun transmit() {
            if (!synAcked) return
            while (true) {
                val sent = sndNxt - sndUna
                val left = buffered - sent
                if (left <= 0) break
                val size = minOf(left, mss, peerWindow - sent)
                if (size <= 0) return
                // Avoid tiny segments unless they finish what is buffered.
                if (size < mss && size < left && sent > 0) return
                send(sndNxt, ACK or PSH, dataOffset = sent, dataLength = size)
                sndNxt += size
                if (sndNxt - sndMax > 0) sndMax = sndNxt
            }
            if (proxyEof && !finAcked && sndNxt - sndUna == buffered) {
                send(sndNxt, FIN or ACK)
                sndNxt += 1
                if (sndNxt - sndMax > 0) sndMax = sndNxt
            }
        }

        fun onTick(now: Long) {
            val outstanding = sndMax != sndUna
            if (synAcked && (outstanding || buffered > 0) && now - lastProgress > (RTO_MS shl minOf(retries, 5))) {
                if (++retries > MAX_RETRIES) { abort(); return }
                lastProgress = now
                if (outstanding) {
                    sndNxt = sndUna
                    transmit()
                }
                // Nothing could be sent: probe for a window update that may have been lost.
                if (sndNxt == sndUna) send(sndUna - 1, ACK)
            }
            val halfOpen = !synAcked || clientFin || proxyEof
            if (halfOpen && now - lastActive > HALF_OPEN_TIMEOUT_MS && now - lastProgress > HALF_OPEN_TIMEOUT_MS) abort()
        }

        /** Returns false when the session was aborted. */
        private fun flushToProxy(): Boolean {
            if (!channel.isConnected) return true
            try {
                while (pending.isNotEmpty()) {
                    val head = pending.first()
                    pendingBytes -= channel.write(head)
                    if (head.hasRemaining()) break
                    pending.removeFirst()
                }
                if (clientFin && pending.isEmpty() && !outputShut) {
                    outputShut = true
                    channel.socket().shutdownOutput()
                }
                updateInterest()
                return true
            } catch (_: Exception) {
                abort()
                return false
            }
        }

        private fun updateInterest() {
            if (!selection.isValid || !channel.isConnected) return
            var ops = 0
            if (pending.isNotEmpty()) ops = ops or SelectionKey.OP_WRITE
            if (!proxyEof && buffered < SEND_BUFFER) ops = ops or SelectionKey.OP_READ
            if (selection.interestOps() != ops) selection.interestOps(ops)
        }

        private fun sendAck() = send(sndNxt, ACK)

        private fun send(
            seq: Int, flags: Int, options: ByteArray = ByteArray(0), dataOffset: Int = 0, dataLength: Int = 0,
        ) {
            advertised = RECEIVE_WINDOW - pendingBytes
            val size = builder.tcp(
                key.dstIp, key.dstPort, key.srcIp, key.srcPort,
                seq, rcvNxt, flags, advertised, options, dataLength,
            ) { out, at ->
                val from = (ringStart + dataOffset) % SEND_BUFFER
                val first = minOf(dataLength, SEND_BUFFER - from)
                System.arraycopy(ring, from, out, at, first)
                System.arraycopy(ring, 0, out, at + first, dataLength - first)
            }
            writePacket(builder.buffer, size)
        }

        private fun closeIfDone() {
            if (finAcked && clientFin && outputShut) close()
        }

        fun abort() {
            if (tcp[key] === this) send(sndNxt, RST or ACK)
            close()
        }

        private fun close() {
            if (tcp[key] === this) tcp.remove(key)
            flow.onClientEnd()
            flows.remove(localPort, flow)
            runCatching { channel.close() }
        }
    }

    private companion object {
        const val FIN = 0x01
        const val SYN = 0x02
        const val RST = 0x04
        const val PSH = 0x08
        const val ACK = 0x10
        const val TICK_MS = 200L
        const val RTO_MS = 400L
        const val MAX_RETRIES = 12
        const val RECEIVE_WINDOW = 65_535
        const val SEND_BUFFER = 65_536
        const val MAX_UDP = 512
        const val HALF_OPEN_TIMEOUT_MS = 120_000L

        fun now() = System.nanoTime() / 1_000_000

        fun ipToInt(b: ByteArray, at: Int): Int =
            ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
                ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

        fun intToAddress(ip: Int): InetAddress = InetAddress.getByAddress(
            byteArrayOf((ip ushr 24).toByte(), (ip ushr 16).toByte(), (ip ushr 8).toByte(), ip.toByte()),
        )
    }
}
