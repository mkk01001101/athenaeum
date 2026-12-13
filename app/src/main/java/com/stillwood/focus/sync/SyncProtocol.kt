package com.stillwood.focus.sync

import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** A device this one is paired with: they share [secret], which encrypts every sync between them. */
data class SyncPeer(val id: String, val name: String, val secret: ByteArray) {
    fun toJson(): String = JSONObject().put("id", id).put("name", name).put("secret", b64(secret)).toString()

    companion object {
        fun fromJson(s: String): SyncPeer = JSONObject(s).let { SyncPeer(it.getString("id"), it.getString("name"), unb64(it.getString("secret"))) }
    }
}

class SyncException(message: String) : IOException(message)

/** This device, as the sync code sees it. The app implements it on top of Store; tests use plain objects. */
interface SyncSide {
    val deviceId: String
    val deviceName: String
    /** The code shown while this device is waiting to be paired, or null when it isn't. */
    fun pairingCode(): String?
    fun onPaired(peer: SyncPeer)
    fun peer(id: String): SyncPeer?
    /** This device's shared data as JSON (see SyncMerge). */
    fun snapshot(): String
    /** Merges the other device's data in and returns this device's data afterwards. */
    fun merge(remote: String): String
    /** Takes the other device's latest session news (LiveState JSON) and returns this device's own. */
    fun live(remote: String): String = remote
    /** The paired device just got in touch from [host], listening on [port]: worth remembering to reach it back. */
    fun contacted(id: String, host: String, port: Int) {}
    /** The port this device listens on, told to the other side so it can call back. */
    val listenPort: Int get() = SyncProtocol.PORT
}

/**
 * The conversation between two devices over the local network. One side listens ([SyncServer]); the other connects
 * ([pair] or [sync]). Messages are length-prefixed frames.
 *
 * Pairing: the listening device shows a 6-digit code. Both sides turn the code plus two fresh random values into a
 * key; the listener sends a new random 32-byte secret encrypted with it. Only a device that typed the right code can
 * read it. From then on every sync uses a key made from that secret and fresh random values, and all data is
 * encrypted and authenticated (AES-GCM), so nobody else on the network can read or change it.
 */
object SyncProtocol {
    const val PORT = 47231
    private const val MAX_FRAME = 32 * 1024 * 1024
    private val random = SecureRandom()

    fun newCode(): String = (100000 + random.nextInt(900000)).toString()
    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    // ---- client side ----

    /** Pairs with the device listening at [host]:[port] using the [code] it shows. Returns that device. */
    fun pair(host: String, port: Int, code: String, me: SyncSide): SyncPeer = connect(host, port).use { sock ->
        val io = Frames(sock)
        val nonce = randomBytes(16)
        io.writeJson(JSONObject().put("type", "pair").put("id", me.deviceId).put("name", me.deviceName).put("nonce", b64(nonce)))
        val hello = io.readJson().also(::checkError)
        val key = codeKey(code.trim(), nonce + unb64(hello.getString("nonce")))
        val sealed = io.read()
        val secret = try { unb64(JSONObject(String(open(key, sealed))).getString("secret")) }
            catch (e: Exception) { throw SyncException("That code didn't match. Check the code on the other device and try again.") }
        // prove we could read it, so the other side saves the pairing too
        io.write(seal(key, "paired".toByteArray()))
        val done = io.readJson().also(::checkError)
        SyncPeer(hello.getString("id"), hello.getString("name"), secret).also { check(done.optBoolean("ok")) }
    }

    /** Exchanges data with the paired device at [host]:[port]. Returns what this device gained. */
    fun sync(host: String, port: Int, me: SyncSide, peer: SyncPeer, apply: (String) -> SyncResult): SyncResult =
        exchange("sync", host, port, me, peer, me.snapshot(), apply)

    /** Swaps the latest focus-session news with the paired device, so a running session shows on both. */
    fun <T> live(host: String, port: Int, me: SyncSide, peer: SyncPeer, mine: String, apply: (String) -> T): T =
        exchange("live", host, port, me, peer, mine, apply)

    private fun <T> exchange(type: String, host: String, port: Int, me: SyncSide, peer: SyncPeer, mine: String, apply: (String) -> T): T =
        connect(host, port).use { sock ->
            val io = Frames(sock)
            val nonce = randomBytes(16)
            io.writeJson(JSONObject().put("type", type).put("id", me.deviceId).put("nonce", b64(nonce)).put("port", me.listenPort))
            val hello = io.readJson().also(::checkError)
            if (hello.getString("id") != peer.id) throw SyncException("Found a different device than the one you paired with.")
            val key = sessionKey(peer.secret, nonce + unb64(hello.getString("nonce")))
            io.write(seal(key, mine.toByteArray()))
            val theirs = try { String(open(key, io.read())) } catch (e: Exception) { throw SyncException("The other device couldn't be verified. Try pairing again.") }
            apply(theirs)
        }

    private fun connect(host: String, port: Int) = Socket().apply {
        connect(InetSocketAddress(host, port), 5000)
        soTimeout = 20000
    }

    private fun checkError(o: JSONObject) {
        when (o.optString("error")) {
            "" -> Unit
            "not-pairing" -> throw SyncException("The other device isn't showing a pairing code right now.")
            "not-paired" -> throw SyncException("The other device doesn't know this one any more. Pair them again.")
            else -> throw SyncException(o.optString("message", "The other device refused the connection."))
        }
    }

    // ---- listening side ----

    /** Answers one incoming connection. */
    fun serve(sock: Socket, me: SyncSide, onPairFailed: () -> Unit = {}) = sock.use {
        sock.soTimeout = 20000
        val io = Frames(sock)
        val hello = io.readJson()
        val theirNonce = unb64(hello.getString("nonce"))
        val nonce = randomBytes(16)
        when (hello.getString("type")) {
            "pair" -> {
                val code = me.pairingCode() ?: return io.writeJson(JSONObject().put("error", "not-pairing"))
                io.writeJson(JSONObject().put("id", me.deviceId).put("name", me.deviceName).put("nonce", b64(nonce)))
                val key = codeKey(code, theirNonce + nonce)
                val secret = randomBytes(32)
                io.write(seal(key, JSONObject().put("secret", b64(secret)).toString().toByteArray()))
                val proof = runCatching { String(open(key, io.read())) }.getOrNull()
                if (proof != "paired") { onPairFailed(); return }
                me.onPaired(SyncPeer(hello.getString("id"), hello.getString("name"), secret))
                io.writeJson(JSONObject().put("ok", true))
            }
            "sync", "live" -> {
                val peer = me.peer(hello.getString("id")) ?: return io.writeJson(JSONObject().put("error", "not-paired"))
                io.writeJson(JSONObject().put("id", me.deviceId).put("nonce", b64(nonce)))
                val key = sessionKey(peer.secret, theirNonce + nonce)
                val theirs = String(open(key, io.read()))
                // they proved they're the paired device: remember where they are, so news can go straight back
                sock.inetAddress?.hostAddress?.let { me.contacted(peer.id, it, hello.optInt("port", PORT)) }
                val reply = if (hello.getString("type") == "sync") me.merge(theirs) else me.live(theirs)
                io.write(seal(key, reply.toByteArray()))
            }
            else -> io.writeJson(JSONObject().put("error", "unknown"))
        }
    }

    // ---- crypto ----

    private fun codeKey(code: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(code.toCharArray(), salt, 120_000, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    private fun sessionKey(secret: ByteArray, salt: ByteArray): SecretKey {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
        return SecretKeySpec(mac.doFinal(salt), "AES")
    }

    private fun seal(key: SecretKey, plain: ByteArray): ByteArray {
        val iv = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    private fun open(key: SecretKey, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12)) }
        return c.doFinal(data, 12, data.size - 12)
    }

    private class Frames(sock: Socket) {
        private val input = DataInputStream(sock.getInputStream().buffered())
        private val output = DataOutputStream(sock.getOutputStream().buffered())
        fun write(b: ByteArray) { output.writeInt(b.size); output.write(b); output.flush() }
        fun read(): ByteArray {
            val n = input.readInt()
            if (n < 0 || n > MAX_FRAME) throw SyncException("Unexpected data from the other device.")
            return ByteArray(n).also { input.readFully(it) }
        }
        fun writeJson(o: JSONObject) = write(o.toString().toByteArray())
        fun readJson() = JSONObject(String(read()))
    }
}

/** Listens for the other device on [port] (falls back to any free port if that one is taken). */
class SyncServer(private val me: SyncSide, port: Int = SyncProtocol.PORT, private val onPairFailed: () -> Unit = {}) {
    private val socket: ServerSocket = try { ServerSocket(port) } catch (e: IOException) { ServerSocket(0) }
    val port: Int get() = socket.localPort
    @Volatile private var running = true

    init {
        Thread({
            while (running) {
                val s = try { socket.accept() } catch (e: IOException) { break }
                Thread({ runCatching { SyncProtocol.serve(s, me, onPairFailed) } }, "sync-conn").start()
            }
        }, "sync-server").apply { isDaemon = true }.start()
    }

    fun stop() { running = false; runCatching { socket.close() } }
}

internal fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
internal fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
