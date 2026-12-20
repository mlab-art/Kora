package com.kora.app.ui.screens.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.util.Log
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Locale

data class DlnaTvDevice(
    val id: String,
    val name: String,
    val manufacturer: String,
    val host: String,
    val locationUrl: String,
    val controlUrl: String,
    val serviceType: String
)

/**
 * Direct DLNA / UPnP MediaRenderer discovery and SOAP AVTransport controller for ANY Smart TV
 * (Samsung Tizen, LG webOS, Sony, Philips, Hisense, TCL, etc.) with ZERO app installed on the TV
 * and WITHOUT needing VPN on the TV (video traffic is proxied through LocalStreamProxy on the Phone).
 * All LAN discovery & SOAP control sockets are bound directly to Wi-Fi so Phone's VPN never blocks them.
 */
object DlnaCastManager {
    private const val SSDP_ADDR = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private const val PREFS_NAME = "kora_dlna_prefs"
    private const val KEY_LAST_LOCATION = "last_location"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

    private val _activeDevice = MutableStateFlow<DlnaTvDevice?>(null)
    val activeDevice: StateFlow<DlnaTvDevice?> = _activeDevice.asStateFlow()

    private val _activeItemId = MutableStateFlow<String?>(null)
    val activeItemId: StateFlow<String?> = _activeItemId.asStateFlow()

    @Volatile
    private var activeProxyInfo: LocalStreamProxy.RegisteredProxyInfo? = null

    @Volatile
    private var activeTitle: String = ""

    private var seekJob: kotlinx.coroutines.Job? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun disconnectSession() {
        _activeDevice.value = null
        _activeItemId.value = null
        activeProxyInfo = null
        activeTitle = ""
    }

    private fun findWifiNetwork(context: Context?): Network? {
        val ctx = context ?: appContext ?: return null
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

    private fun openLanSocket(context: Context?, host: String, port: Int, timeoutMs: Int): Socket {
        val net = findWifiNetwork(context)
        if (net != null) {
            val bound = runCatching {
                net.socketFactory.createSocket().apply {
                    tcpNoDelay = true
                    connect(InetSocketAddress(host, port), timeoutMs)
                }
            }.getOrNull()
            if (bound != null) return bound
        }
        return Socket().apply {
            tcpNoDelay = true
            connect(InetSocketAddress(host, port), timeoutMs)
        }
    }

    /**
     * Returns the Phone's real local Wi-Fi IPv4 address (e.g. 192.168.1.246),
     * strictly ignoring VPN tunnel interfaces (tun0 / wg0 / ppp0).
     */
    fun getLocalWifiIp(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wifiNet = findWifiNetwork(context)
        if (cm != null && wifiNet != null) {
            val linkProps = cm.getLinkProperties(wifiNet)
            val v4 = linkProps?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
            if (v4 != null) return v4.hostAddress
        }
        // Fallback: scan NetworkInterfaces excluding tun/wg/ppp/rmnet
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                val name = nif.name.lowercase()
                if (!nif.isUp || nif.isLoopback) continue
                if (name.startsWith("tun") || name.startsWith("wg") || name.startsWith("ppp") || name.startsWith("rmnet")) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return@runCatching addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    suspend fun discoverSmartTvs(context: Context, timeoutMs: Long = 2200L): List<DlnaTvDevice> = withContext(Dispatchers.IO) {
        init(context)
        val locations = LinkedHashSet<String>()

        // 1. Check last connected Smart TV immediately (immune to SSDP multicast drops)
        val savedLoc = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_LOCATION, null)
        if (!savedLoc.isNullOrBlank()) {
            locations.add(savedLoc)
        }

        // 2. SSDP M-SEARCH over Wi-Fi multicast
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("kora_ssdp_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            runCatching {
                DatagramSocket().use { socket ->
                    findWifiNetwork(context)?.let { net -> runCatching { net.bindSocket(socket) } }
                    socket.broadcast = true
                    socket.soTimeout = 350

                    val targets = listOf(
                        "urn:schemas-upnp-org:service:AVTransport:1",
                        "urn:schemas-upnp-org:device:MediaRenderer:1"
                    )
                    val group = InetAddress.getByName(SSDP_ADDR)
                    targets.forEach { st ->
                        val query = buildString {
                            append("M-SEARCH * HTTP/1.1\r\n")
                            append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
                            append("MAN: \"ssdp:discover\"\r\n")
                            append("MX: 2\r\n")
                            append("ST: $st\r\n\r\n")
                        }.toByteArray(Charsets.UTF_8)
                        runCatching {
                            socket.send(DatagramPacket(query, query.size, group, SSDP_PORT))
                        }
                    }

                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buf = ByteArray(2048)
                    while (System.currentTimeMillis() < deadline) {
                        try {
                            val packet = DatagramPacket(buf, buf.size)
                            socket.receive(packet)
                            val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            val loc = text.lineSequence()
                                .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                                ?.substringAfter(':')
                                ?.trim()
                            if (!loc.isNullOrBlank() && loc.startsWith("http", ignoreCase = true)) {
                                locations.add(loc)
                            }
                        } catch (_: SocketTimeoutException) {
                            // keep waiting until deadline
                        }
                    }
                }
            }.onFailure {
                Log.w("KoraDlna", "SSDP discovery error: ${it.message}")
            }
        } finally {
            runCatching { multicastLock?.release() }
        }

        // 3. Fetch UPnP device description XMLs in parallel over Wi-Fi LAN
        val devices = locations.map { loc ->
            async { fetchDeviceDescription(context, loc) }
        }.awaitAll().filterNotNull()

        devices.distinctBy { "${it.host}|${it.controlUrl}" }
    }

    private fun fetchDeviceDescription(context: Context, locationUrl: String): DlnaTvDevice? {
        val xml = httpGetLan(context, locationUrl, timeoutMs = 1800) ?: return null
        if (!xml.contains("AVTransport", ignoreCase = true)) return null

        val uri = runCatching { URI(locationUrl) }.getOrNull() ?: return null
        val host = uri.host ?: return null

        val friendlyName = extractXmlTag(xml, "friendlyName").ifBlank { "Smart TV ($host)" }
        val manufacturer = extractXmlTag(xml, "manufacturer")
        val udn = extractXmlTag(xml, "UDN").ifBlank { locationUrl }

        // Find the <service> block containing AVTransport
        val serviceBlocks = Regex("""<service>([\s\S]*?)</service>""", RegexOption.IGNORE_CASE).findAll(xml)
        var controlPath = ""
        var serviceType = "urn:schemas-upnp-org:service:AVTransport:1"
        for (match in serviceBlocks) {
            val block = match.groupValues[1]
            if (block.contains("AVTransport", ignoreCase = true)) {
                val st = extractXmlTag(block, "serviceType")
                val cu = extractXmlTag(block, "controlURL")
                if (cu.isNotBlank()) {
                    if (st.isNotBlank()) serviceType = st
                    controlPath = cu
                    break
                }
            }
        }
        if (controlPath.isBlank()) return null

        val resolvedControlUrl = runCatching { uri.resolve(controlPath).toString() }.getOrNull() ?: return null
        return DlnaTvDevice(
            id = udn,
            name = friendlyName,
            manufacturer = manufacturer,
            host = host,
            locationUrl = locationUrl,
            controlUrl = resolvedControlUrl,
            serviceType = serviceType
        )
    }

    private fun isUnsafeTvCodecUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("av1") ||
            lower.contains("av01") ||
            lower.contains("vp9") ||
            lower.contains("vp09") ||
            lower.contains("hevc") ||
            lower.contains("h265") ||
            lower.contains("hvc1")
    }

    /**
     * Picks the most universally compatible stream for old & new Smart TVs:
     *  1. H.264 MP4 <= 1080p (native Range seeking on BOTH TV remote & Phone)
     *  2. Any H.264 MP4
     *  3. HLS (.m3u8) -> automatically remuxed on-the-fly by LocalStreamProxy into universal MPEG-TS (video/mp2t)!
     */
    suspend fun castToSmartTv(
        context: Context,
        device: DlnaTvDevice,
        item: MediaItem,
        streams: List<StreamOption>,
        positionMs: Long = 0L
    ): Boolean = withContext(Dispatchers.IO) {
        init(context)
        val localIp = getLocalWifiIp(context)
        if (localIp.isNullOrBlank()) {
            Log.w("KoraDlna", "Cannot resolve local Wi-Fi IP for proxy")
            return@withContext false
        }

        // For Live Cams (especially Chaturbate whose token is short-lived / single-use after Phone opens it),
        // fetch a fresh live stream URL right before registering in LocalStreamProxy!
        val effectiveStreams = if (item.isLive && item.pageUrl.startsWith("http")) {
            val src = BuiltInSources.all.firstOrNull { it.id == item.sourceId }
            val fresh = if (src != null) {
                runCatching { ProviderRegistry.getProvider(context, src).resolveStreams(item) }.getOrNull()
            } else null
            if (!fresh.isNullOrEmpty()) fresh else streams
        } else {
            streams
        }

        val mp4Streams = effectiveStreams.filter {
            !it.isHls && !it.isWebEmbed && !it.url.contains(".m3u8", ignoreCase = true)
        }
        val safeMp4 = mp4Streams.filterNot { isUnsafeTvCodecUrl(it.url) }
        val chosenStream = safeMp4.firstOrNull { !it.quality.contains("4K", true) && !it.quality.contains("2160") }
            ?: safeMp4.firstOrNull()
            ?: mp4Streams.firstOrNull()
            ?: effectiveStreams.firstOrNull { !it.isWebEmbed }
            ?: return@withContext false

        val startSec = if (!item.isLive && positionMs > 2000L) (positionMs / 1000L).toInt() else 0
        val proxyInfo = LocalStreamProxy.registerStream(
            stream = chosenStream,
            localWifiIp = localIp,
            startSec = startSec,
            context = context,
            item = item
        ) ?: return@withContext false

        Log.d(
            "KoraDlna",
            "Casting '${item.title}' (${chosenStream.quality}, mode=${proxyInfo.mode}, mime=${proxyInfo.mimeType}) via ${proxyInfo.proxyUrl} -> ${device.name}"
        )

        // 1. Stop any previous session on TV (ignore errors if already stopped)
        sendSoapAction(
            context = context,
            device = device,
            action = "Stop",
            bodyXml = "<InstanceID>0</InstanceID>"
        )

        // 2. SetAVTransportURI with Samsung/LG-compatible DIDL-Lite metadata (6s timeout for cold TV player launch)
        val metadata = buildDidlMetadata(
            title = item.title,
            proxyUrl = proxyInfo.proxyUrl,
            mimeType = proxyInfo.mimeType,
            seekable = proxyInfo.isSeekableByRange
        )
        val setUriBody = buildString {
            append("<InstanceID>0</InstanceID>")
            append("<CurrentURI>").append(escapeXml(proxyInfo.proxyUrl)).append("</CurrentURI>")
            append("<CurrentURIMetaData>").append(escapeXml(metadata)).append("</CurrentURIMetaData>")
        }
        val setOk = sendSoapAction(context, device, "SetAVTransportURI", setUriBody, timeoutMs = 6500)
        if (!setOk) {
            Log.w("KoraDlna", "SetAVTransportURI failed on ${device.name}")
            return@withContext false
        }

        // 3. Play — LG webOS often auto-plays immediately on SetAVTransportURI and returns 500 (701)
        //    if Play arrives while Photo & Video app is launching. Retry once & accept PLAYING/TRANSITIONING!
        delay(250)
        var playOk = sendSoapAction(
            context = context,
            device = device,
            action = "Play",
            bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
            timeoutMs = 5000
        )
        if (!playOk) {
            val state = getTransportState(context, device)
            if (state.equals("PLAYING", true) || state.equals("TRANSITIONING", true)) {
                playOk = true
            } else {
                delay(800)
                playOk = sendSoapAction(
                    context = context,
                    device = device,
                    action = "Play",
                    bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
                    timeoutMs = 5000
                )
                if (!playOk) {
                    val state2 = getTransportState(context, device)
                    if (state2.equals("PLAYING", true) || state2.equals("TRANSITIONING", true)) {
                        playOk = true
                    }
                }
            }
        }
        if (!playOk) {
            Log.w("KoraDlna", "Play failed on ${device.name} after retry, but SetAVTransportURI succeeded")
        }

        // Always activate session once SetAVTransportURI succeeded so Phone seeking & controls work!
        KoraLanCast.disconnectSession()
        GoogleCastManager.disconnectSession()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_LOCATION, device.locationUrl)
            .apply()
        _activeDevice.value = device
        _activeItemId.value = item.id
        activeProxyInfo = proxyInfo
        activeTitle = item.title

        // 4. For MP4, wait until TV transitions from TRANSITIONING -> PLAYING before sending initial Seek!
        if (positionMs > 2000L && !item.isLive && proxyInfo.mode == LocalStreamProxy.ProxyMode.MP4) {
            scope.launch {
                waitUntilPlaying(context, device, maxWaitMs = 7000L)
                sendSeekInternal(context, device, positionMs)
            }
        }
        true
    }

    private suspend fun waitUntilPlaying(context: Context?, device: DlnaTvDevice, maxWaitMs: Long) {
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            val state = getTransportState(context, device)
            if (state.equals("PLAYING", ignoreCase = true)) {
                delay(250)
                return
            }
            delay(400)
        }
    }

    private fun getTransportState(context: Context?, device: DlnaTvDevice): String {
        val resp = sendSoapActionForResponse(
            context = context,
            device = device,
            action = "GetTransportInfo",
            bodyXml = "<InstanceID>0</InstanceID>"
        ) ?: return ""
        return extractXmlTag(resp, "CurrentTransportState")
    }

    fun sendSeekAsync(positionMs: Long) {
        val device = _activeDevice.value ?: return
        val info = activeProxyInfo
        // Debounce rapid seekbar drag events so LG/Samsung UPnP server is never flooded with 30+ SOAP calls/sec!
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(320)
            if (info != null && (info.mode == LocalStreamProxy.ProxyMode.HLS_TO_TS || info.mode == LocalStreamProxy.ProxyMode.HLS_TO_FMP4)) {
                val sec = (positionMs / 1000L).toInt().coerceAtLeast(0)
                val newUrl = LocalStreamProxy.buildSeekUrlForToken(info.token, sec) ?: return@launch
                val metadata = buildDidlMetadata(activeTitle, newUrl, info.mimeType, seekable = false)
                val setUriBody = buildString {
                    append("<InstanceID>0</InstanceID>")
                    append("<CurrentURI>").append(escapeXml(newUrl)).append("</CurrentURI>")
                    append("<CurrentURIMetaData>").append(escapeXml(metadata)).append("</CurrentURIMetaData>")
                }
                sendSoapAction(appContext, device, "Stop", "<InstanceID>0</InstanceID>")
                if (sendSoapAction(appContext, device, "SetAVTransportURI", setUriBody, timeoutMs = 5000)) {
                    delay(200)
                    sendSoapAction(appContext, device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
                }
            } else {
                val ok = sendSeekInternal(appContext, device, positionMs)
                if (!ok) {
                    delay(600)
                    sendSeekInternal(appContext, device, positionMs)
                }
            }
        }
    }

    fun sendPlaybackStateAsync(playing: Boolean) {
        val device = _activeDevice.value ?: return
        scope.launch {
            if (playing) {
                sendSoapAction(appContext, device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
            } else {
                sendSoapAction(appContext, device, "Pause", "<InstanceID>0</InstanceID>")
            }
        }
    }

    private fun sendSeekInternal(context: Context?, device: DlnaTvDevice, positionMs: Long): Boolean {
        val target = formatDlnaTime(positionMs)
        return sendSoapAction(
            context = context,
            device = device,
            action = "Seek",
            bodyXml = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>"
        )
    }

    private fun buildDidlMetadata(title: String, proxyUrl: String, mimeType: String, seekable: Boolean): String {
        val safeTitle = escapeXml(title.ifBlank { "Kora Video" })
        val safeUrl = escapeXml(proxyUrl)
        val protocolInfo = when {
            mimeType == "application/vnd.apple.mpegurl" ->
                "http-get:*:application/vnd.apple.mpegurl:*"
            mimeType == "video/mp2t" ->
                "http-get:*:video/mp2t:DLNA.ORG_PN=MPEG_TS_SD_EU_ISO;DLNA.ORG_OP=00;DLNA.ORG_CI=1;DLNA.ORG_FLAGS=8D100000000000000000000000000000"
            seekable ->
                "http-get:*:$mimeType:DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
            else ->
                "http-get:*:$mimeType:*"
        }
        return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$safeTitle</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="$protocolInfo">$safeUrl</res></item></DIDL-Lite>"""
    }

    private fun sendSoapAction(
        context: Context?,
        device: DlnaTvDevice,
        action: String,
        bodyXml: String,
        timeoutMs: Int = 3500
    ): Boolean = sendSoapActionForResponse(context, device, action, bodyXml, timeoutMs) != null

    private fun sendSoapActionForResponse(
        context: Context?,
        device: DlnaTvDevice,
        action: String,
        bodyXml: String,
        timeoutMs: Int = 3500
    ): String? {
        val uri = runCatching { URI(device.controlUrl) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath.ifBlank { "/" })
            if (!uri.rawQuery.isNullOrBlank()) append('?').append(uri.rawQuery)
        }
        val envelope = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="${device.serviceType}">$bodyXml</u:$action></s:Body></s:Envelope>"""
        val bytes = envelope.toByteArray(Charsets.UTF_8)

        return runCatching {
            openLanSocket(context, host, port, timeoutMs).use { sock ->
                sock.soTimeout = timeoutMs
                val hostHeader = if (port == 80) host else "$host:$port"
                val req = buildString {
                    append("POST $path HTTP/1.1\r\n")
                    append("Host: $hostHeader\r\n")
                    append("Content-Type: text/xml; charset=\"utf-8\"\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("SOAPACTION: \"${device.serviceType}#$action\"\r\n")
                    append("Connection: close\r\n\r\n")
                }
                val out = sock.getOutputStream()
                out.write(req.toByteArray(Charsets.ISO_8859_1))
                out.write(bytes)
                out.flush()

                val raw = sock.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                val statusLine = raw.lineSequence().firstOrNull().orEmpty()
                val ok = statusLine.contains(" 200 ") || statusLine.contains(" 202 ")
                if (!ok) {
                    val errCode = extractXmlTag(raw, "errorCode")
                    val errDesc = extractXmlTag(raw, "errorDescription")
                    Log.w("KoraDlna", "SOAP $action on ${device.name} returned: $statusLine (code=$errCode, desc=$errDesc)")
                    null
                } else {
                    raw
                }
            }
        }.onFailure {
            Log.w("KoraDlna", "SOAP $action to ${device.host} failed: ${it.message}")
        }.getOrNull()
    }

    private fun httpGetLan(context: Context?, urlStr: String, timeoutMs: Int): String? {
        val uri = runCatching { URI(urlStr) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath.ifBlank { "/" })
            if (!uri.rawQuery.isNullOrBlank()) append('?').append(uri.rawQuery)
        }
        return runCatching {
            openLanSocket(context, host, port, timeoutMs).use { sock ->
                sock.soTimeout = timeoutMs
                val hostHeader = if (port == 80) host else "$host:$port"
                val writer = OutputStreamWriter(sock.getOutputStream(), Charsets.ISO_8859_1)
                writer.write("GET $path HTTP/1.1\r\nHost: $hostHeader\r\nConnection: close\r\n\r\n")
                writer.flush()
                val raw = sock.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                val splitIdx = raw.indexOf("\r\n\r\n")
                if (splitIdx >= 0) raw.substring(splitIdx + 4) else raw
            }
        }.getOrNull()
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val match = Regex("""<$tag[^>]*>([\s\S]*?)</$tag>""", RegexOption.IGNORE_CASE).find(xml)
        return match?.groupValues?.get(1)?.trim().orEmpty()
    }

    private fun escapeXml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun formatDlnaTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    }
}
