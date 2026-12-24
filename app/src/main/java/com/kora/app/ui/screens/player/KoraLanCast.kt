package com.kora.app.ui.screens.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

data class KoraCastDevice(
    val name: String,
    val host: String,
    val port: Int
)

data class KoraCastPayload(
    val item: MediaItem,
    val streams: List<StreamOption>,
    val positionMs: Long = 0L,
    val muted: Boolean = false,
    val senderName: String = "",
    val senderIp: String = ""
)

sealed interface KoraRemoteCommand {
    data class Seek(val positionMs: Long) : KoraRemoteCommand
    data class SetPlaying(val playing: Boolean) : KoraRemoteCommand
    data class SetMuted(val muted: Boolean) : KoraRemoteCommand
    data class SetVolume(val fraction: Float) : KoraRemoteCommand
}

/**
 * Direct zero-dependency LAN Cast between Kora Phone and Kora TV on the same Wi-Fi network.
 * Supports Play (with full stream list + HTTP headers + start position), live Seek & Play/Pause sync,
 * and direct TCP ping to last connected TV so re-casting works reliably even when VPN is active.
 */
object KoraLanCast {
    private const val DISCOVERY_PORT = 47821
    private const val CONTROL_PORT = 47822
    private const val DISCOVER_MSG = "KORA_DISCOVER_V1"
    private const val REPLY_PREFIX = "KORA_TV_V1|"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverJob: Job? = null
    @Volatile private var discoverySocket: DatagramSocket? = null
    @Volatile private var serverSocket: ServerSocket? = null

    // Phone-side active Cast session state (persists while user browses other videos!)
    private val _activeDevice = MutableStateFlow<KoraCastDevice?>(null)
    val activeDevice: StateFlow<KoraCastDevice?> = _activeDevice.asStateFlow()

    private val _activeItemId = MutableStateFlow<String?>(null)
    val activeItemId: StateFlow<String?> = _activeItemId.asStateFlow()

    private const val PREFS_NAME = "kora_cast_prefs"
    private const val KEY_LAST_HOST = "last_host"
    private const val KEY_LAST_NAME = "last_name"
    private const val KEY_LAST_PORT = "last_port"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastKnownDevice: KoraCastDevice? = null

    // TV-side incoming remote commands (seek / play / pause)
    private val _remoteCommands = MutableSharedFlow<KoraRemoteCommand>(extraBufferCapacity = 16)
    val remoteCommands: SharedFlow<KoraRemoteCommand> = _remoteCommands.asSharedFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (lastKnownDevice == null) {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val host = prefs.getString(KEY_LAST_HOST, null).orEmpty()
            val name = prefs.getString(KEY_LAST_NAME, null).orEmpty()
            val port = prefs.getInt(KEY_LAST_PORT, CONTROL_PORT)
            if (host.isNotBlank()) {
                lastKnownDevice = KoraCastDevice(
                    name = name.ifBlank { "Kora TV" },
                    host = host,
                    port = port
                )
            }
        }
    }

    private fun saveLastKnownDevice(device: KoraCastDevice) {
        lastKnownDevice = device
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()
            ?.putString(KEY_LAST_HOST, device.host)
            ?.putString(KEY_LAST_NAME, device.name)
            ?.putInt(KEY_LAST_PORT, device.port)
            ?.apply()
    }

    private fun findLanNetwork(): Network? {
        val ctx = appContext ?: return null
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }
        }.getOrNull()
    }

    private fun openLanSocket(host: String, port: Int, connectTimeoutMs: Int): Socket {
        // First try binding explicitly to the Wi-Fi / Ethernet network so active VPN (tun0) never hijacks LAN traffic!
        val lanNet = findLanNetwork()
        if (lanNet != null) {
            val bound = runCatching {
                lanNet.socketFactory.createSocket().apply {
                    tcpNoDelay = true
                    connect(InetSocketAddress(host, port), connectTimeoutMs)
                }
            }.getOrNull()
            if (bound != null) return bound
        }
        return Socket().apply {
            tcpNoDelay = true
            connect(InetSocketAddress(host, port), connectTimeoutMs)
        }
    }

    fun disconnectSession() {
        _activeDevice.value = null
        _activeItemId.value = null
    }

    fun startReceiver(
        deviceName: String = Build.MODEL.ifBlank { "Kora TV" },
        isSenderAuthorized: (String) -> Boolean = { true },
        onReceivePlay: (KoraCastPayload) -> Unit
    ) {
        stopReceiver()
        receiverJob = scope.launch {
            // 1. UDP discovery responder
            launch(Dispatchers.IO) {
                runCatching {
                    val ds = DatagramSocket(null).apply {
                        reuseAddress = true
                        bind(InetSocketAddress(DISCOVERY_PORT))
                        broadcast = true
                    }
                    discoverySocket = ds
                    val buf = ByteArray(256)
                    while (isActive && !ds.isClosed) {
                        val packet = DatagramPacket(buf, buf.size)
                        ds.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (msg == DISCOVER_MSG) {
                            val reply = "$REPLY_PREFIX$deviceName|$CONTROL_PORT".toByteArray(Charsets.UTF_8)
                            val resp = DatagramPacket(reply, reply.size, packet.address, packet.port)
                            ds.send(resp)
                        }
                    }
                }.onFailure {
                    Log.w("KoraCast", "UDP receiver stopped: ${it.message}")
                }
            }

            // 2. TCP playback & remote control receiver
            launch(Dispatchers.IO) {
                runCatching {
                    val ss = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(CONTROL_PORT))
                    }
                    serverSocket = ss
                    while (isActive && !ss.isClosed) {
                        val client = ss.accept()
                        launch(Dispatchers.IO) {
                            handleClient(client, deviceName, isSenderAuthorized, onReceivePlay)
                        }
                    }
                }.onFailure {
                    Log.w("KoraCast", "TCP receiver stopped: ${it.message}")
                }
            }
        }
    }

    fun stopReceiver() {
        receiverJob?.cancel()
        receiverJob = null
        runCatching { discoverySocket?.close() }
        runCatching { serverSocket?.close() }
        discoverySocket = null
        serverSocket = null
    }

    private suspend fun handleClient(
        client: Socket,
        deviceName: String,
        isSenderAuthorized: (String) -> Boolean,
        onReceivePlay: (KoraCastPayload) -> Unit
    ) {
        runCatching {
            client.soTimeout = 5000
            client.use { sock ->
                val remoteIp = sock.inetAddress?.hostAddress.orEmpty()
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val line = reader.readLine().orEmpty()
                if (line.isBlank()) return@use
                val root = JSONObject(line)
                val cmd = root.optString("cmd", "play")
                val writer = OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8)

                when (cmd) {
                    "ping" -> {
                        writer.write("PONG|$deviceName\n")
                        writer.flush()
                    }
                    "seek" -> {
                        if (!isSenderAuthorized(remoteIp)) {
                            writer.write("DENIED\n"); writer.flush(); return@use
                        }
                        val pos = root.optLong("positionMs", 0L).coerceAtLeast(0L)
                        writer.write("OK\n")
                        writer.flush()
                        _remoteCommands.tryEmit(KoraRemoteCommand.Seek(pos))
                    }
                    "playback" -> {
                        if (!isSenderAuthorized(remoteIp)) {
                            writer.write("DENIED\n"); writer.flush(); return@use
                        }
                        val playing = root.optBoolean("playing", true)
                        writer.write("OK\n")
                        writer.flush()
                        _remoteCommands.tryEmit(KoraRemoteCommand.SetPlaying(playing))
                    }
                    "mute" -> {
                        if (!isSenderAuthorized(remoteIp)) {
                            writer.write("DENIED\n"); writer.flush(); return@use
                        }
                        val muted = root.optBoolean("muted", false)
                        writer.write("OK\n")
                        writer.flush()
                        _remoteCommands.tryEmit(KoraRemoteCommand.SetMuted(muted))
                    }
                    "volume" -> {
                        if (!isSenderAuthorized(remoteIp)) {
                            writer.write("DENIED\n"); writer.flush(); return@use
                        }
                        val vol = root.optDouble("volume", 1.0).toFloat().coerceIn(0f, 1f)
                        writer.write("OK\n")
                        writer.flush()
                        _remoteCommands.tryEmit(KoraRemoteCommand.SetVolume(vol))
                    }
                    else -> {
                        val payload = decodePayload(root)?.copy(senderIp = remoteIp)
                        if (payload != null && payload.streams.isNotEmpty()) {
                            Log.d("KoraCast", "TV received play '${payload.item.title}' from ${payload.senderName} ($remoteIp)")
                            writer.write("OK\n")
                            writer.flush()
                            withContext(Dispatchers.Main) {
                                onReceivePlay(payload)
                            }
                        }
                    }
                }
            }
        }.onFailure {
            Log.w("KoraCast", "Client error: ${it.message}")
        }
    }

    suspend fun discoverDevices(timeoutMs: Long = 1300L): List<KoraCastDevice> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, KoraCastDevice>()

        // 1. Direct TCP ping to last known TV box (instant & immune to UDP broadcast drops under VPN!)
        lastKnownDevice?.let { prev ->
            pingDevice(prev)?.let { alive ->
                found[alive.host] = alive
            }
        }

        // 2. UDP broadcast discovery across all local Wi-Fi interfaces
        runCatching {
            DatagramSocket().use { socket ->
                findLanNetwork()?.let { net -> runCatching { net.bindSocket(socket) } }
                socket.broadcast = true
                socket.soTimeout = 350

                val data = DISCOVER_MSG.toByteArray(Charsets.UTF_8)
                val broadcastAddrs = collectBroadcastAddresses()
                broadcastAddrs.forEach { addr ->
                    runCatching {
                        socket.send(DatagramPacket(data, data.size, addr, DISCOVERY_PORT))
                    }
                }

                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(512)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (text.startsWith(REPLY_PREFIX)) {
                            val parts = text.removePrefix(REPLY_PREFIX).split("|")
                            val name = parts.getOrNull(0)?.ifBlank { "Kora TV" } ?: "Kora TV"
                            val port = parts.getOrNull(1)?.toIntOrNull() ?: CONTROL_PORT
                            val host = packet.address.hostAddress ?: continue
                            found[host] = KoraCastDevice(name = name, host = host, port = port)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Retry waiting until deadline
                    }
                }
            }
        }.onFailure {
            Log.w("KoraCast", "Discovery error: ${it.message}")
        }
        found.values.toList()
    }

    private fun pingDevice(device: KoraCastDevice): KoraCastDevice? {
        return runCatching {
            openLanSocket(device.host, device.port, 1200).use { sock ->
                sock.soTimeout = 1200
                val writer = OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8)
                writer.write("""{"cmd":"ping"}""" + "\n")
                writer.flush()
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val resp = reader.readLine().orEmpty()
                if (resp.startsWith("PONG|")) {
                    val liveName = resp.removePrefix("PONG|").ifBlank { device.name }
                    device.copy(name = liveName)
                } else null
            }
        }.getOrNull()
    }

    suspend fun sendToDevice(
        device: KoraCastDevice,
        item: MediaItem,
        streams: List<StreamOption>,
        positionMs: Long = 0L,
        muted: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        // Attach a LAN proxy stream from this phone as an automatic fallback (or primary for IP-bound live cams)
        // so Kora TV plays reliably even when TV uses a different VPN / IP or has no VPN at all.
        val effectiveStreams = buildList {
            val ctx = appContext
            val primary = streams.firstOrNull { !it.isWebEmbed && it.url.startsWith("http") }
            val proxyOption = if (ctx != null && primary != null) {
                val localIp = DlnaCastManager.getLocalWifiIp(ctx)
                if (!localIp.isNullOrBlank()) {
                    LocalStreamProxy.registerStream(
                        stream = primary,
                        localWifiIp = localIp,
                        preferNativeHls = true,
                        context = ctx,
                        item = item
                    )?.let { info ->
                        StreamOption(
                            quality = "${primary.quality} (Relay)",
                            url = info.proxyUrl,
                            isHls = info.mode == LocalStreamProxy.ProxyMode.HLS_NATIVE,
                            headers = emptyMap()
                        )
                    }
                } else null
            } else null

            if (proxyOption != null) {
                // Always prefer phone LAN relay first so Kora TV starts in <1s regardless of TV VPN state
                // (no VPN on TV, different VPN, or IP-bound 474/403 tokens); direct streams stay as fallback
                // in case the phone disconnects from Wi-Fi later.
                add(proxyOption)
                addAll(streams)
            } else {
                addAll(streams)
            }
        }

        val payloadJson = encodePayload(KoraCastPayload(item, effectiveStreams, positionMs, muted))
        var ok = sendRawJson(device, payloadJson)
        if (!ok) {
            kotlinx.coroutines.delay(250)
            ok = sendRawJson(device, payloadJson)
        }
        if (ok) {
            DlnaCastManager.disconnectSession()
            GoogleCastManager.disconnectSession()
            saveLastKnownDevice(device)
            _activeDevice.value = device
            _activeItemId.value = item.id
            Log.d("KoraCast", "Sent play '${item.title}' (${streams.size} streams) to ${device.host}")
        } else {
            Log.w("KoraCast", "Failed to send play '${item.title}' to ${device.host} after retry")
        }
        ok
    }

    private var seekJob: Job? = null

    fun sendSeekAsync(positionMs: Long) {
        val device = _activeDevice.value ?: return
        seekJob?.cancel()
        seekJob = scope.launch {
            kotlinx.coroutines.delay(180)
            val json = JSONObject().apply {
                put("cmd", "seek")
                put("positionMs", positionMs.coerceAtLeast(0L))
            }.toString()
            sendRawJson(device, json)
        }
    }

    fun sendPlaybackStateAsync(playing: Boolean) {
        val device = _activeDevice.value ?: return
        scope.launch {
            val json = JSONObject().apply {
                put("cmd", "playback")
                put("playing", playing)
            }.toString()
            sendRawJson(device, json)
        }
    }

    fun getLanSocketFactory(): javax.net.SocketFactory? = findLanNetwork()?.socketFactory

    private var volumeJob: Job? = null

    fun sendVolumeAsync(fraction: Float) {
        val device = _activeDevice.value ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        volumeJob?.cancel()
        volumeJob = scope.launch {
            kotlinx.coroutines.delay(60)
            val json = JSONObject().apply {
                put("cmd", "volume")
                put("volume", clamped.toDouble())
            }.toString()
            sendRawJson(device, json)
        }
    }

    fun sendMuteStateAsync(muted: Boolean) {
        val device = _activeDevice.value ?: return
        scope.launch {
            val json = JSONObject().apply {
                put("cmd", "mute")
                put("muted", muted)
            }.toString()
            sendRawJson(device, json)
        }
    }

    private fun sendRawJson(device: KoraCastDevice, json: String): Boolean {
        val singleLine = json.replace("\r", " ").replace("\n", " ")
        return runCatching {
            openLanSocket(device.host, device.port, 3500).use { sock ->
                sock.soTimeout = 3500
                val writer = OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8)
                writer.write(singleLine)
                writer.write("\n")
                writer.flush()
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val resp = reader.readLine().orEmpty()
                resp.startsWith("OK")
            }
        }.onFailure {
            Log.w("KoraCast", "Send to ${device.host} failed: ${it.message}")
        }.getOrDefault(false)
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (nif.isLoopback || !nif.isUp) continue
                for (ia in nif.interfaceAddresses) {
                    ia.broadcast?.let { result.add(it) }
                }
            }
        }
        return result.toList()
    }

    private fun encodePayload(payload: KoraCastPayload): String {
        val itemObj = JSONObject().apply {
            put("id", payload.item.id)
            put("sourceId", payload.item.sourceId)
            put("title", payload.item.title)
            put("thumbnailUrl", payload.item.thumbnailUrl)
            put("pageUrl", payload.item.pageUrl)
            put("durationLabel", payload.item.durationLabel ?: "")
            put("qualityLabel", payload.item.qualityLabel ?: "")
            put("isLive", payload.item.isLive)
        }
        val streamsArr = JSONArray()
        payload.streams.forEach { s ->
            val hdrObj = JSONObject()
            s.headers.forEach { (k, v) -> hdrObj.put(k, v) }
            streamsArr.put(
                JSONObject().apply {
                    put("quality", s.quality)
                    put("url", s.url)
                    put("isHls", s.isHls)
                    put("isWebEmbed", s.isWebEmbed)
                    put("headers", hdrObj)
                }
            )
        }
        return JSONObject().apply {
            put("cmd", "play")
            put("item", itemObj)
            put("streams", streamsArr)
            put("positionMs", payload.positionMs)
            put("muted", payload.muted)
            put("senderName", payload.senderName.ifBlank { Build.MODEL.ifBlank { "Kora Phone" } })
        }.toString()
    }

    private fun decodePayload(root: JSONObject): KoraCastPayload? {
        return runCatching {
            val io = root.getJSONObject("item")
            val item = MediaItem(
                id = io.optString("id"),
                sourceId = io.optString("sourceId"),
                title = io.optString("title"),
                thumbnailUrl = io.optString("thumbnailUrl"),
                pageUrl = io.optString("pageUrl"),
                durationLabel = io.optString("durationLabel").ifBlank { null },
                qualityLabel = io.optString("qualityLabel").ifBlank { null },
                isLive = io.optBoolean("isLive", false)
            )
            val arr = root.getJSONArray("streams")
            val streams = buildList {
                for (i in 0 until arr.length()) {
                    val so = arr.getJSONObject(i)
                    val hdrs = mutableMapOf<String, String>()
                    val ho = so.optJSONObject("headers")
                    if (ho != null) {
                        val keys = ho.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            hdrs[k] = ho.optString(k)
                        }
                    }
                    add(
                        StreamOption(
                            quality = so.optString("quality", "HD"),
                            url = so.optString("url"),
                            isHls = so.optBoolean("isHls", false),
                            isWebEmbed = so.optBoolean("isWebEmbed", false),
                            headers = hdrs
                        )
                    )
                }
            }
            KoraCastPayload(
                item = item,
                streams = streams,
                positionMs = root.optLong("positionMs", 0L),
                muted = root.optBoolean("muted", false),
                senderName = root.optString("senderName", "").ifBlank { "Kora Phone" }
            )
        }.getOrNull()
    }
}
