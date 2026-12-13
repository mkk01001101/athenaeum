package com.stillwood.focus.sync

import android.content.Context
import android.content.SharedPreferences
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.stillwood.focus.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Another copy of the app found on this Wi-Fi network. */
data class Nearby(val id: String, val name: String, val host: String, val port: Int)

data class SyncUi(
    val peer: SyncPeer? = null,
    /** The code shown while waiting to be paired. */
    val code: String? = null,
    val status: String = "",
    val busy: Boolean = false,
    val lastSync: Long = 0,
    val nearby: List<Nearby> = emptyList(),
    /** This device's address on the network, for typing in by hand if discovery doesn't work. */
    val address: String = "",
)

/**
 * Device-to-device sync over the local network: no accounts and no server. While the app is open it listens for
 * the other device and announces itself on the Wi-Fi (Android's network service discovery). When both apps are
 * open on the same network they find each other and sync automatically; the Sync screen can also sync by hand.
 */
object Sync {
    private const val TYPE = "_athenaeum._tcp"
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private val _ui = MutableStateFlow(SyncUi())
    val ui: StateFlow<SyncUi> = _ui

    private var server: SyncServer? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var failedPairs = 0
    private var autoSynced = false

    val deviceName: String
        get() = Build.MODEL.let { m -> if (m.startsWith(Build.MANUFACTURER, true)) m else "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} $m" }

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        app = ctx.applicationContext
        prefs = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)
        _ui.value = SyncUi(
            peer = prefs.getString("peer", null)?.let { runCatching { SyncPeer.fromJson(it) }.getOrNull() },
            lastSync = prefs.getLong("lastSync", 0),
        )
    }

    private fun update(f: (SyncUi) -> SyncUi) { _ui.value = f(_ui.value) }

    /** Runs [f] on the main thread and waits for it: all changes to the app's data happen there. */
    private fun <T> onMain(f: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return f()
        val out = AtomicReference<Result<T>>(); val done = CountDownLatch(1)
        main.post { out.set(runCatching(f)); done.countDown() }
        done.await()
        return out.get().getOrThrow()
    }

    private val side = object : SyncSide {
        override val deviceId get() = Store.deviceId
        override val deviceName get() = Sync.deviceName
        override fun pairingCode() = _ui.value.code
        override fun onPaired(peer: SyncPeer) = onMain { savePeer(peer); update { it.copy(code = null, status = "Paired with ${peer.name}.") } }
        override fun peer(id: String) = _ui.value.peer?.takeIf { it.id == id }
        override fun snapshot() = onMain { SyncMerge.toJson(Store.syncSnapshot()) }
        override fun merge(remote: String) = onMain {
            val r = Store.applySync(SyncMerge.fromJson(remote))
            synced(r)
            SyncMerge.toJson(Store.syncSnapshot())
        }
    }

    private fun savePeer(peer: SyncPeer?) {
        prefs.edit().apply { if (peer == null) remove("peer") else putString("peer", peer.toJson()) }.apply()
        update { it.copy(peer = peer) }
    }

    private fun synced(r: SyncResult) {
        val now = System.currentTimeMillis()
        prefs.edit().putLong("lastSync", now).apply()
        val name = _ui.value.peer?.name ?: "your other device"
        val what = if (r.nothingNew) "Already up to date." else listOfNotNull(
            r.newSessions.takeIf { it > 0 }?.let { "$it new session${if (it == 1) "" else "s"}" },
            r.newPlants.takeIf { it > 0 }?.let { "$it new plant${if (it == 1) "" else "s"}" },
            r.coinChange.takeIf { it != 0 }?.let { "${if (it > 0) "+" else ""}$it coins" },
        ).joinToString(", ") + "."
        update { it.copy(lastSync = now, status = "Synced with $name. $what", busy = false) }
    }

    // ---- while the app is open ----

    /** Called when the app comes to the front: listen, announce, look for the paired device. */
    fun start() {
        if (server != null) return
        autoSynced = false
        val srv = try { SyncServer(side, onPairFailed = { main.post(::pairFailed) }) } catch (e: Exception) { return }
        server = srv
        update { it.copy(address = localAddress()?.let { a -> "$a:${srv.port}" } ?: "", nearby = emptyList()) }
        val m = app.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsd = m
        val info = NsdServiceInfo().apply {
            serviceName = "Athenaeum-${Store.deviceId.take(8)}"
            serviceType = TYPE
            port = srv.port
            setAttribute("id", Store.deviceId)
            setAttribute("name", deviceName)
        }
        registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }.also { runCatching { m.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) } }
        discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) {
                if (i.serviceName.startsWith("Athenaeum-") && i.serviceName != info.serviceName) resolve(i)
            }
            override fun onServiceLost(i: NsdServiceInfo) {}
        }.also { runCatching { m.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, it) } }
    }

    /** Called when the app goes to the background. */
    fun stop() {
        nsd?.let { m ->
            registration?.let { runCatching { m.unregisterService(it) } }
            discovery?.let { runCatching { m.stopServiceDiscovery(it) } }
        }
        registration = null; discovery = null
        server?.stop(); server = null
        update { it.copy(code = null, nearby = emptyList()) }
    }

    // resolving one service at a time (older Android allows only one at once)
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private fun resolve(i: NsdServiceInfo) = main.post {
        toResolve.addLast(i)
        nextResolve()
    }

    @Suppress("DEPRECATION")
    private fun nextResolve() {
        if (resolving) return
        val i = toResolve.removeFirstOrNull() ?: return
        val m = nsd ?: return
        resolving = true
        runCatching {
            m.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) = main.post { resolving = false; nextResolve() }.let {}
                override fun onServiceResolved(info: NsdServiceInfo) = main.post {
                    resolving = false
                    val id = info.attributes["id"]?.let { String(it) }
                    val host = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                        ?: info.hostAddresses.firstOrNull()?.hostAddress else info.host?.hostAddress
                    if (id != null && host != null && id != Store.deviceId) found(Nearby(id, info.attributes["name"]?.let { String(it) } ?: "Another device", host, info.port))
                    nextResolve()
                }.let {}
            })
        }.onFailure { resolving = false }
    }

    private fun found(n: Nearby) {
        update { u -> u.copy(nearby = u.nearby.filter { it.id != n.id } + n) }
        val peer = _ui.value.peer ?: return
        // both apps are open: sync once. Only one side starts it, so they don't both sync at the same moment.
        if (n.id == peer.id && !autoSynced && Store.deviceId < peer.id) {
            autoSynced = true
            syncWith(n.host, n.port)
        }
    }

    // ---- pairing ----

    fun showCode() { failedPairs = 0; update { it.copy(code = SyncProtocol.newCode(), status = "") } }
    fun cancelCode() = update { it.copy(code = null) }

    private fun pairFailed() {
        // a few wrong codes in a row: start over with a new code, so it can't be guessed
        if (++failedPairs >= 5) { failedPairs = 0; update { it.copy(code = SyncProtocol.newCode(), status = "Too many wrong codes, so here's a new one.") } }
        else update { it.copy(status = "Someone tried a wrong code.") }
    }

    fun pairWith(host: String, port: Int, code: String) {
        update { it.copy(busy = true, status = "Pairing…") }
        io.execute {
            try {
                val peer = SyncProtocol.pair(host, port, code, side)
                main.post { savePeer(peer); update { it.copy(status = "Paired with ${peer.name}. Syncing…") } }
                runSync(host, port, peer)
            } catch (e: Exception) {
                main.post { update { it.copy(busy = false, status = message(e)) } }
            }
        }
    }

    fun unpair() { savePeer(null); update { it.copy(status = "Unpaired.", lastSync = 0) }; prefs.edit().remove("lastSync").apply() }

    // ---- syncing ----

    /** Syncs with the paired device if it's been found on the network (both apps open). */
    fun syncNow() {
        val peer = _ui.value.peer ?: return
        val n = _ui.value.nearby.firstOrNull { it.id == peer.id }
        if (n == null) update { it.copy(status = "Can't find ${peer.name}. Open Athenaeum on it and make sure both are on the same Wi-Fi.") }
        else syncWith(n.host, n.port)
    }

    fun syncWith(host: String, port: Int) {
        val peer = _ui.value.peer ?: return
        update { it.copy(busy = true, status = "Syncing with ${peer.name}…") }
        io.execute { runSync(host, port, peer) }
    }

    private fun runSync(host: String, port: Int, peer: SyncPeer) {
        try {
            SyncProtocol.sync(host, port, side, peer) { remote -> onMain { Store.applySync(SyncMerge.fromJson(remote)).also(::synced) } }
        } catch (e: Exception) {
            main.post { update { it.copy(busy = false, status = message(e)) } }
        }
    }

    private fun message(e: Exception) = when (e) {
        is SyncException -> e.message ?: "Sync failed."
        is java.net.ConnectException, is java.net.SocketTimeoutException, is java.net.NoRouteToHostException ->
            "Couldn't reach the other device. Make sure Athenaeum is open on it and both are on the same Wi-Fi."
        else -> "Sync failed: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
}
