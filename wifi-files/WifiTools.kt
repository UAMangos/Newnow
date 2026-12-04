package com.invisible.app.data.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.log10
import kotlin.math.pow

/** Тип найденного устройства (для значка и подписи). */
enum class NetKind(val label: String) {
    Router("Роутер"),
    Repeater("Репитер / mesh"),
    Hotspot("Мобильная точка доступа"),
    Phone("Смартфон"),
    Computer("ПК / ноутбук"),
    Gadget("Гаджет / наушники"),
    Tv("ТВ / приставка"),
    Printer("Принтер"),
    Unknown("Устройство")
}

data class WifiState(
    val connected: Boolean,
    val ssid: String?,
    val bssid: String?,
    val ip: String?,
    val gateway: String?,
    val mask: String?,
    val rssi: Int,
    val bars: Int,
    val frequencyMhz: Int,
    val band: String,
    val channel: Int?,
    val speedMbps: Int,
    val security: String
)

data class WifiNet(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val bars: Int,
    val security: String,
    val band: String,
    val channel: Int?,
    val frequencyMhz: Int,
    val distanceM: Double,
    val kind: NetKind,
    val vendor: String?
)

data class LanHost(
    val ip: String,
    val name: String?,
    val mac: String?,
    val kind: NetKind,
    val vendor: String?,
    val isSelf: Boolean,
    val isGateway: Boolean,
    val ports: Set<Int> = emptySet(),
    val services: Set<String> = emptySet()
)

private data class MdnsHit(val ip: String, val name: String, val service: String)

object WifiTools {

    /** Разрешения для экранов Wi-Fi: геолокация и (Android 13+) NEARBY_WIFI_DEVICES. */
    fun requiredPermissions(): List<String> {
        val list = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) list.add("android.permission.NEARBY_WIFI_DEVICES")
        return list
    }

    fun barsFromRssi(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -65 -> 3
        rssi >= -75 -> 2
        rssi >= -85 -> 1
        else -> 0
    }

    fun bandOf(freq: Int): String = when {
        freq in 2400..2500 -> "2.4 ГГц"
        freq in 4900..5900 -> "5 ГГц"
        freq in 5925..7125 -> "6 ГГц"
        else -> "—"
    }

    /** Номер канала по частоте. */
    fun channelOf(freq: Int): Int? = when {
        freq == 2484 -> 14
        freq in 2412..2472 -> (freq - 2407) / 5
        freq in 5160..5885 -> (freq - 5000) / 5
        freq in 5955..7115 -> (freq - 5950) / 5
        else -> null
    }

    /**
     * Расстояние до точки по потерям в свободном пространстве (FSPL):
     * FSPL(дБ) = 20·log10(d_м) + 20·log10(f_МГц) − 27.55, при этом потери берутся как |RSSI|.
     * В помещении стены дают дополнительное затухание, поэтому результат ориентировочный.
     */
    fun fsplDistanceM(rssi: Int, freqMhz: Int): Double {
        if (freqMhz <= 0) return 0.0
        val exp = (27.55 - 20.0 * log10(freqMhz.toDouble()) + kotlin.math.abs(rssi)) / 20.0
        return 10.0.pow(exp).coerceIn(0.5, 500.0)
    }

    fun formatDistance(m: Double): String =
        if (m >= 100.0) "~${m.toInt()} м" else String.format(java.util.Locale.US, "~%.0f м", m)

    /** Шифрование из строки capabilities: тип + шифр. */
    fun parseSecurity(caps: String?): String {
        val c = caps ?: return "—"
        val type = when {
            c.contains("SAE") && c.contains("PSK") -> "WPA2/WPA3"
            c.contains("SAE") || c.contains("WPA3") -> "WPA3"
            c.contains("OWE") -> "OWE (открытая, шифр.)"
            c.contains("WPA2") && c.contains("WPA-") -> "WPA/WPA2"
            c.contains("WPA2") -> "WPA2"
            c.contains("WPA") -> "WPA"
            c.contains("WEP") -> "WEP"
            else -> "Открытая"
        }
        val kind = when {
            c.contains("EAP") -> "-Enterprise"
            c.contains("PSK") -> "-PSK"
            else -> ""
        }
        val cipher = when {
            c.contains("GCMP") -> " (GCMP)"
            c.contains("CCMP") -> " (AES-CCMP)"
            c.contains("TKIP") -> " (TKIP)"
            else -> ""
        }
        return if (type == "Открытая" || type.startsWith("OWE")) type else type + kind + cipher
    }

    /** Грубое определение типа точки по имени сети и MAC (OUI и бит «случайного» адреса). */
    fun classifyAp(ssid: String, bssid: String): Pair<NetKind, String?> {
        val vendor = OuiDatabase.vendor(bssid)
        val n = ssid.lowercase()
        val hotspotNames = listOf(
            "androidap", "iphone", "ipad", "galaxy", "redmi", "poco", "pixel", "oneplus",
            "realme", "oppo", "vivo", "honor", "nokia", "motorola", "sm-"
        )
        val kind = when {
            n.startsWith("direct-") ->
                if (n.contains("print") || n.contains("laser")) NetKind.Printer else NetKind.Gadget
            n.contains("chromecast") || n.contains("bravia") || n.contains("[tv]") || n.contains("roku") -> NetKind.Tv
            n.contains("_ext") || n.contains("-ext") || n.contains("repeater") || n.contains("extender") ||
                n.contains("mesh") -> NetKind.Repeater
            hotspotNames.any { n.contains(it) } -> NetKind.Hotspot
            OuiDatabase.isRouterVendor(vendor) -> NetKind.Router
            // случайный (локально администрируемый) MAC без известного производителя: типично для точки доступа телефона
            OuiDatabase.isLocallyAdministered(bssid) && vendor == null -> NetKind.Hotspot
            else -> NetKind.Router
        }
        return Pair(kind, vendor)
    }

    private fun wifiManager(context: Context): WifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private fun connectivity(context: Context): ConnectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    /** LinkProperties сети Wi-Fi: адреса, маршруты, шлюз. */
    @Suppress("DEPRECATION")
    private fun wifiLinkProps(context: Context): LinkProperties? =
        try {
            val cm = connectivity(context)
            val net = cm.allNetworks.firstOrNull {
                cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            if (net == null) null else cm.getLinkProperties(net)
        } catch (_: Exception) {
            null
        }

    private fun prefixToMask(prefix: Int): String {
        if (prefix !in 0..32) return "—"
        val m = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        return listOf(24, 16, 8, 0).joinToString(".") { ((m shr it) and 0xFF).toString() }
    }

    /** Локальный IPv4-адрес в Wi-Fi сети и длина префикса. */
    fun localIpv4(context: Context): Pair<String, Int>? {
        val lp = wifiLinkProps(context) ?: return null
        val addr = lp.linkAddresses.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
            ?: return null
        return Pair(addr.address.hostAddress ?: return null, addr.prefixLength)
    }

    fun gatewayIpv4(context: Context): String? {
        val lp = wifiLinkProps(context) ?: return null
        return lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun current(context: Context): WifiState? {
        return try {
            val wm = wifiManager(context)
            if (!wm.isWifiEnabled) return null
            val info = wm.connectionInfo ?: return null
            val raw = info.ssid
            val unknown = raw == null || raw == WifiManager.UNKNOWN_SSID || raw == "<unknown ssid>"
            val ssid = if (unknown) null else raw.removeSurrounding("\"")
            val rawBssid = info.bssid
            val bssid = if (rawBssid == null || rawBssid == "02:00:00:00:00:00") null else rawBssid.uppercase()
            val local = localIpv4(context)
            val ip = local?.first
            val connected = ip != null || info.networkId != -1
            val sec = if (bssid != null) {
                val match = runCatching {
                    wm.scanResults.firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) }
                }.getOrNull()
                if (match != null) parseSecurity(match.capabilities) else "—"
            } else {
                "—"
            }
            WifiState(
                connected = connected,
                ssid = ssid,
                bssid = bssid,
                ip = ip,
                gateway = gatewayIpv4(context),
                mask = local?.second?.let { prefixToMask(it) },
                rssi = info.rssi,
                bars = barsFromRssi(info.rssi),
                frequencyMhz = info.frequency,
                band = bandOf(info.frequency),
                channel = channelOf(info.frequency),
                speedMbps = info.linkSpeed,
                security = sec
            )
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    fun startScan(context: Context): Boolean =
        try {
            wifiManager(context).startScan()
        } catch (_: Exception) {
            false
        }

    /** Список сетей, отсортированный по убыванию уровня сигнала. */
    @SuppressLint("MissingPermission")
    fun scanResults(context: Context): List<WifiNet> {
        return try {
            wifiManager(context).scanResults.map { r ->
                @Suppress("DEPRECATION")
                val name = r.SSID ?: ""
                val bssid = r.BSSID ?: ""
                val (kind, vendor) = classifyAp(name, bssid)
                WifiNet(
                    ssid = name,
                    bssid = bssid,
                    rssi = r.level,
                    bars = barsFromRssi(r.level),
                    security = parseSecurity(r.capabilities),
                    band = bandOf(r.frequency),
                    channel = channelOf(r.frequency),
                    frequencyMhz = r.frequency,
                    distanceM = fsplDistanceM(r.level, r.frequency),
                    kind = kind,
                    vendor = vendor
                )
            }.sortedByDescending { it.rssi }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------ LAN

    private val LAN_PORTS = intArrayOf(80, 443, 445, 22, 62078, 8008, 8009, 9100)

    private val MDNS_TYPES = listOf(
        "_http._tcp.", "_googlecast._tcp.", "_airplay._tcp.", "_raop._tcp.", "_ipp._tcp.",
        "_printer._tcp.", "_workstation._tcp.", "_smb._tcp.", "_hap._tcp.", "_companion-link._tcp.",
        "_spotify-connect._tcp.", "_adb._tcp."
    )

    /** Проверка узла: ICMP и быстрые TCP-порты. Возвращает (жив, открытые порты). */
    private fun probe(host: String): Pair<Boolean, Set<Int>> {
        val open = HashSet<Int>()
        var alive = false
        try {
            val addr = InetAddress.getByName(host)
            if (addr.isReachable(250)) alive = true
            for (port in LAN_PORTS) {
                try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(addr, port), 150)
                        open.add(port)
                        alive = true
                    }
                } catch (e: ConnectException) {
                    // «refused» означает, что устройство есть, просто порт закрыт
                    if (e.message?.contains("refused", ignoreCase = true) == true) alive = true
                } catch (_: IOException) {
                }
            }
        } catch (_: Exception) {
        }
        return Pair(alive, open)
    }

    /** Имя по NetBIOS (UDP 137, NBSTAT): отвечают Windows-ПК, принтеры, NAS. */
    private fun netbiosName(ip: String): String? {
        return try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 700
                val q = ByteArray(50)
                q[0] = 0x13
                q[1] = 0x37
                q[5] = 1
                q[12] = 0x20
                q[13] = 'C'.code.toByte()
                q[14] = 'K'.code.toByte()
                for (i in 15..44) q[i] = 'A'.code.toByte()
                q[47] = 0x21
                q[49] = 1
                sock.send(DatagramPacket(q, q.size, InetAddress.getByName(ip), 137))
                val buf = ByteArray(1024)
                val resp = DatagramPacket(buf, buf.size)
                sock.receive(resp)
                if (resp.length < 57) return null
                val count = buf[56].toInt() and 0xFF
                for (i in 0 until count) {
                    val off = 57 + i * 18
                    if (off + 18 > resp.length) break
                    val suffix = buf[off + 15].toInt() and 0xFF
                    val isGroup = (buf[off + 16].toInt() and 0x80) != 0
                    if (suffix == 0 && !isGroup) {
                        return String(buf, off, 15, Charsets.ISO_8859_1).trim().ifBlank { null }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Обратный DNS: InetAddress.getCanonicalHostName(), с ограничением по времени. */
    private suspend fun reverseDns(ip: String): String? =
        withTimeoutOrNull(2000) {
            try {
                runInterruptible(Dispatchers.IO) {
                    InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip && it.isNotBlank() }
                }
            } catch (_: Exception) {
                null
            }
        }

    /** ARP-кэш. На Android 10+ доступ закрыт системой, тогда вернётся пустая карта. */
    private fun readArp(): Map<String, String> =
        try {
            File("/proc/net/arp").readLines().drop(1).mapNotNull { line ->
                val p = line.trim().split(Regex("\\s+"))
                if (p.size >= 4 && p[3] != "00:00:00:00:00:00" && p[2] == "0x2") p[0] to p[3].uppercase() else null
            }.toMap()
        } catch (_: Exception) {
            emptyMap()
        }

    private suspend fun resolveService(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? =
        withTimeoutOrNull(2500) {
            suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
                try {
                    @Suppress("DEPRECATION")
                    nsd.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                            if (cont.isActive) cont.resume(serviceInfo)
                        }
                    })
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    /** mDNS/NSD: слушаем популярные сервисы, пока идёт опрос подсети. */
    private suspend fun mdnsDiscover(context: Context, durationMs: Long, onHit: suspend (MdnsHit) -> Unit) {
        val nsd = try {
            context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        } catch (_: Exception) {
            return
        }
        val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listeners = ArrayList<NsdManager.DiscoveryListener>()
        for (type in MDNS_TYPES) {
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                    if (serviceInfo != null) queue.trySend(serviceInfo)
                }
            }
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l)
                listeners.add(l)
            } catch (_: Exception) {
            }
        }
        coroutineScope {
            // разрешение имён NSD идёт строго по одному
            val resolver = launch {
                for (found in queue) {
                    val r = resolveService(nsd, found) ?: continue
                    @Suppress("DEPRECATION")
                    val host = r.host as? Inet4Address ?: continue
                    val ip = host.hostAddress ?: continue
                    val service = (r.serviceType ?: "").trim().trimStart('.').substringBefore('.')
                    onHit(MdnsHit(ip, r.serviceName ?: "", service))
                }
            }
            delay(durationMs)
            for (l in listeners) {
                try {
                    nsd.stopServiceDiscovery(l)
                } catch (_: Exception) {
                }
            }
            queue.close()
            // не ждём бесконечно очередь разрешения имён
            if (withTimeoutOrNull(5000) { resolver.join() } == null) resolver.cancel()
        }
    }

    private fun ownDeviceName(context: Context): String {
        val cr = context.contentResolver
        val n = runCatching { Settings.Global.getString(cr, "device_name") }.getOrNull()
        return if (n.isNullOrBlank()) (Build.MODEL ?: "Этот телефон") else n
    }

    /** Определяем тип по сервисам, имени, портам и производителю. */
    private fun classifyHost(h: LanHost): LanHost {
        val kind = when {
            h.isSelf -> NetKind.Phone
            h.isGateway -> NetKind.Router
            else -> {
                val n = (h.name ?: "").lowercase()
                val sv = h.services
                when {
                    sv.any { it.startsWith("_ipp") || it.startsWith("_printer") } || 9100 in h.ports ||
                        listOf("printer", "epson", "canon", "brother", "laserjet").any { n.contains(it) } -> NetKind.Printer
                    sv.any { it.startsWith("_googlecast") } || 8008 in h.ports || 8009 in h.ports ||
                        listOf("chromecast", "tv", "roku", "bravia", "webos", "tizen").any { n.contains(it) } -> NetKind.Tv
                    listOf("airpods", "buds", "headphone", "watch", "band", "speaker", "echo", "alexa", "sonos", "jbl", "bose")
                        .any { n.contains(it) } || sv.any { it.startsWith("_hap") } -> NetKind.Gadget
                    listOf("iphone", "ipad", "android", "galaxy", "pixel", "redmi", "xiaomi", "oneplus", "huawei", "honor", "realme", "oppo", "vivo", "poco", "sm-")
                        .any { n.contains(it) } || 62078 in h.ports || sv.any { it.startsWith("_companion-link") } -> NetKind.Phone
                    listOf("desktop", "laptop", "notebook", "macbook", "imac", "pc", "win", "ubuntu", "lenovo", "thinkpad", "dell")
                        .any { n.contains(it) } || sv.any { it.startsWith("_smb") || it.startsWith("_workstation") } ||
                        445 in h.ports || 139 in h.ports -> NetKind.Computer
                    sv.any { it.startsWith("_airplay") || it.startsWith("_raop") } -> NetKind.Tv
                    OuiDatabase.isRouterVendor(h.vendor) -> NetKind.Router
                    OuiDatabase.isPhoneVendor(h.vendor) -> NetKind.Phone
                    else -> NetKind.Unknown
                }
            }
        }
        return h.copy(kind = kind)
    }

    /**
     * Асинхронный скан локальной подсети (Dispatchers.IO):
     * пинг и проверка портов по диапазону IP, mDNS/NSD, NetBIOS, обратный DNS и ARP-кэш.
     * onHost вызывается для каждого узла (и повторно, когда узнали имя или MAC).
     */
    suspend fun scanLan(
        context: Context,
        onProgress: suspend (done: Int, total: Int) -> Unit,
        onHost: suspend (LanHost) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            val local = localIpv4(context) ?: return@withContext
            val own = local.first
            val gateway = gatewayIpv4(context)
            val parts = own.split(".").mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return@withContext

            // диапазон: реальная подсеть (/22../30), иначе /24
            val prefix = if (local.second in 22..30) local.second else 24
            val ownInt = (parts[0].toLong() shl 24) or (parts[1].toLong() shl 16) or (parts[2].toLong() shl 8) or parts[3].toLong()
            val maskInt = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val netStart = ownInt and maskInt
            val netEnd = netStart or (maskInt.inv() and 0xFFFFFFFFL)
            val targets = ArrayList<String>()
            for (v in (netStart + 1) until netEnd) {
                targets.add(listOf(24, 16, 8, 0).joinToString(".") { ((v shr it) and 0xFF).toString() })
            }

            val hosts = ConcurrentHashMap<String, LanHost>()
            suspend fun merge(ip: String, change: (LanHost) -> LanHost) {
                val updated = synchronized(hosts) {
                    val cur = hosts[ip] ?: LanHost(
                        ip = ip, name = null, mac = null, kind = NetKind.Unknown, vendor = null,
                        isSelf = ip == own, isGateway = ip == gateway
                    )
                    val n = classifyHost(change(cur))
                    hosts[ip] = n
                    n
                }
                onHost(updated)
            }

            // сам телефон
            merge(own) { it.copy(name = ownDeviceName(context)) }

            val total = targets.size
            val done = AtomicInteger(0)
            val sem = Semaphore(64)

            coroutineScope {
                // mDNS идёт параллельно со сканированием
                val mdns = async {
                    mdnsDiscover(context, 9000L) { hit ->
                        merge(hit.ip) { h ->
                            h.copy(
                                name = h.name ?: hit.name.takeIf { it.isNotBlank() },
                                services = h.services + hit.service
                            )
                        }
                    }
                }

                targets.map { ip ->
                    async {
                        var found: Pair<Boolean, Set<Int>> = Pair(false, emptySet())
                        sem.withPermit {
                            if (ip != own) found = probe(ip)
                        }
                        if (ip != own && found.first) {
                            merge(ip) { it.copy(ports = it.ports + found.second) }
                            // имена: NetBIOS и обратный DNS одновременно
                            val nb = async { netbiosName(ip) }
                            val dns = async { reverseDns(ip) }
                            val nbName = nb.await()
                            val dnsName = dns.await()
                            val best = nbName ?: dnsName
                            if (best != null) merge(ip) { it.copy(name = it.name ?: best) }
                        }
                        onProgress(done.incrementAndGet(), total)
                    }
                }.awaitAll()

                mdns.await()
            }

            // ARP-кэш: даёт MAC и узлы, которые не отвечают на пинг (на Android 10+ чаще всего недоступен)
            val arp = readArp()
            for ((ip, mac) in arp) {
                if (ip in targets || ip == own) {
                    merge(ip) { it.copy(mac = mac, vendor = OuiDatabase.vendor(mac)) }
                }
            }
        }
    }
}
