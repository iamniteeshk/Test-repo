package app.luckykerala.block

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BlockVpnService : VpnService() {
    private val running = AtomicBoolean(false)
    private val writeLock = Any()
    private val executor = Executors.newCachedThreadPool()
    private var tun: ParcelFileDescriptor? = null
    private var loopThread: Thread? = null
    private var output: FileOutputStream? = null
    private var blocked: Set<InetAddress> = emptySet()
    private var blockedBytes: Set<ByteList> = emptySet()
    private var upstreamDns: List<InetAddress> = emptyList()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (running.compareAndSet(false, true)) {
            blocked = BlockedAddresses.load(this)
            blockedBytes = blocked.map { ByteList(it.address) }.toSet()
            upstreamDns = currentDnsServers()
            registerNetworkCallback()
            startTunnel()
            executor.execute { refreshBlockedAddresses() }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val launch = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(launch)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @Synchronized
    private fun startTunnel() {
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        val builder = Builder()
            .setSession("LuckyKerala Block")
            .setMtu(1500)
            .addAddress(VPN_ADDRESS_V4, 32)
            .addDnsServer(DNS_ADDRESS_V4)
            .addRoute(DNS_ADDRESS_V4, 32)
            .addAddress(VPN_ADDRESS_V6, 128)
            .addDnsServer(DNS_ADDRESS_V6)
            .addRoute(DNS_ADDRESS_V6, 128)
            .setBlocking(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        for (address in blocked) {
            val host = address.hostAddress ?: continue
            val prefix = if (address.address.size == 4) 32 else 128
            try {
                builder.addRoute(host, prefix)
            } catch (error: Exception) {
                Log.w(TAG, "Skipping route $host", error)
            }
        }

        val established = builder.establish()
        if (established == null) {
            Log.e(TAG, "VPN establish failed")
            running.set(false)
            stopSelf()
            return
        }
        tun = established
        output = FileOutputStream(established.fileDescriptor)
        loopThread = Thread({ packetLoop(established) }, "luckykerala-vpn").also { it.start() }
    }

    private fun packetLoop(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(32767)
        try {
            while (running.get()) {
                val length = input.read(buffer)
                if (length <= 0) continue
                handlePacket(buffer, length)
            }
        } catch (error: Exception) {
            if (running.get()) {
                Log.e(TAG, "VPN loop stopped", error)
            }
        }
    }

    private fun handlePacket(buffer: ByteArray, length: Int) {
        val destination = IpPacket.destAddress(buffer, length) ?: return
        if (isBlockedAddress(destination)) {
            return
        }
        val datagram = IpPacket.parseUdp(buffer, length) ?: return
        if (datagram.destPort != 53) return
        if (!isDnsAddress(datagram.destAddress)) return
        val query = datagram.payload
        executor.execute {
            val response = if (DnsCodec.isBlockedQuery(query)) {
                DnsCodec.nxDomain(query)
            } else {
                forwardDns(query)
            } ?: return@execute
            val packet = IpPacket.buildUdpResponse(datagram, response)
            writePacket(packet)
        }
    }

    private fun forwardDns(query: ByteArray): ByteArray? {
        val servers = upstreamDns.ifEmpty { fallbackDns() }
        for (server in servers) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                protect(socket)
                socket.soTimeout = 2500
                socket.send(DatagramPacket(query, query.size, InetSocketAddress(server, 53)))
                val response = ByteArray(4096)
                val incoming = DatagramPacket(response, response.size)
                socket.receive(incoming)
                return response.copyOf(incoming.length)
            } catch (error: Exception) {
                Log.w(TAG, "DNS forward to $server failed", error)
            } finally {
                socket?.close()
            }
        }
        return null
    }

    private fun refreshBlockedAddresses() {
        val resolved = LinkedHashSet<InetAddress>()
        resolved.addAll(BlockedAddresses.fallback())
        val servers = upstreamDns.ifEmpty { fallbackDns() }
        for (host in BlockedAddresses.seedHosts) {
            resolved.addAll(lookup(host, servers))
        }
        if (resolved.isEmpty()) return
        val previous = blocked.mapNotNull { it.hostAddress }.toSet()
        val next = resolved.mapNotNull { it.hostAddress }.toSet()
        BlockedAddresses.save(this, resolved)
        if (previous != next && running.get()) {
            blocked = resolved
            blockedBytes = resolved.map { ByteList(it.address) }.toSet()
            startTunnel()
        } else {
            blocked = resolved
            blockedBytes = resolved.map { ByteList(it.address) }.toSet()
        }
    }

    private fun lookup(host: String, servers: List<InetAddress>): List<InetAddress> {
        val found = ArrayList<InetAddress>()
        for (type in intArrayOf(1, 28)) {
            val query = DnsCodec.buildQuery(host, type, (host.hashCode() + type) and 0xffff)
            val response = queryServers(servers, query) ?: continue
            for (raw in DnsCodec.readAddresses(response)) {
                runCatching { InetAddress.getByAddress(raw) }.getOrNull()?.let { found.add(it) }
            }
        }
        return found
    }

    private fun queryServers(servers: List<InetAddress>, query: ByteArray): ByteArray? {
        for (server in servers) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                protect(socket)
                socket.soTimeout = 2500
                socket.send(DatagramPacket(query, query.size, InetSocketAddress(server, 53)))
                val response = ByteArray(4096)
                val incoming = DatagramPacket(response, response.size)
                socket.receive(incoming)
                return response.copyOf(incoming.length)
            } catch (_: Exception) {
            } finally {
                socket?.close()
            }
        }
        return null
    }

    private fun writePacket(packet: ByteArray) {
        synchronized(writeLock) {
            try {
                output?.write(packet)
            } catch (error: Exception) {
                Log.w(TAG, "TUN write failed", error)
            }
        }
    }

    private fun isBlockedAddress(address: ByteArray): Boolean {
        return blockedBytes.contains(ByteList(address))
    }

    private fun isDnsAddress(address: ByteArray): Boolean {
        return address.contentEquals(DNS_BYTES_V4) || address.contentEquals(DNS_BYTES_V6)
    }

    private fun currentDnsServers(): List<InetAddress> {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val servers = LinkedHashSet<InetAddress>()
        for (network in connectivity.allNetworks) {
            val capabilities = connectivity.getNetworkCapabilities(network) ?: continue
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            val link = connectivity.getLinkProperties(network) ?: continue
            servers.addAll(link.dnsServers)
        }
        if (servers.isEmpty()) {
            servers.addAll(fallbackDns())
        }
        return servers.toList()
    }

    private fun fallbackDns(): List<InetAddress> {
        return listOf(
            InetAddress.getByName("8.8.8.8"),
            InetAddress.getByName("1.1.1.1")
        )
    }

    private fun registerNetworkCallback() {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                upstreamDns = currentDnsServers()
                executor.execute { refreshBlockedAddresses() }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                upstreamDns = currentDnsServers()
            }
        }
        networkCallback = callback
        connectivity.registerNetworkCallback(request, callback)
    }

    private fun stopTunnel() {
        running.set(false)
        networkCallback?.let {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        }
        networkCallback = null
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        tun = null
        output = null
        loopThread = null
    }

    private data class ByteList(val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean {
            return other is ByteList && bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    companion object {
        const val CHANNEL_ID = "luckykerala_block"
        private const val TAG = "LuckyKeralaBlock"
        private const val NOTIFICATION_ID = 7
        private const val VPN_ADDRESS_V4 = "10.7.0.2"
        private const val DNS_ADDRESS_V4 = "10.7.0.1"
        private const val VPN_ADDRESS_V6 = "fd00:7::2"
        private const val DNS_ADDRESS_V6 = "fd00:7::1"
        private val DNS_BYTES_V4 = InetAddress.getByName(DNS_ADDRESS_V4).address
        private val DNS_BYTES_V6 = InetAddress.getByName(DNS_ADDRESS_V6).address
    }
}
