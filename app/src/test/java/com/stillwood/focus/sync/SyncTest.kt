package com.stillwood.focus.sync

import com.stillwood.focus.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SyncTest {
    private fun session(id: Long, tag: String = "Study", coins: Int = 10) =
        Session(id, id, id + 25 * 60_000, 25, 500, tag, true, coins)

    private fun state(vararg s: Session, ledger: Map<String, Int> = s.associate { "s:${it.id}" to it.coins }, owned: List<Int> = listOf(500)) =
        SyncState(s.toList(), ledger, owned, emptySet(), emptySet(), listOf("Study"), mapOf("Study" to 1L))

    /** A device in a test: its data lives in memory. */
    private class Device(override val deviceId: String, var state: SyncState, var code: String? = null) : SyncSide {
        override val deviceName = "Device $deviceId"
        var peers = mutableMapOf<String, SyncPeer>()
        var failedPairs = 0
        override fun pairingCode() = code
        override fun onPaired(peer: SyncPeer) { peers[peer.id] = peer }
        override fun peer(id: String) = peers[id]
        override fun snapshot() = SyncMerge.toJson(state)
        override fun merge(remote: String): String { apply(remote); return snapshot() }
        fun apply(remote: String): SyncResult {
            val before = state
            state = SyncMerge.merge(state, SyncMerge.fromJson(remote))
            return SyncMerge.result(before, state)
        }
    }

    @Test fun mergeAddsEverythingOnceAndConverges() {
        val a = state(session(1), session(2), ledger = mapOf("base:a" to 370, "s:1" to 10, "s:2" to 10, "buy:101" to -800))
        val b = state(session(2), session(3), ledger = mapOf("s:2" to 10, "s:3" to 10, "ach:first" to 25), owned = listOf(500, 870))
        val a2 = SyncMerge.merge(a, b)
        val b2 = SyncMerge.merge(b, a)
        assertEquals(listOf(1L, 2L, 3L), a2.sessions.map { it.id })
        assertEquals(a2.sessions.map { it.id }.toSet(), b2.sessions.map { it.id }.toSet())
        // s:2 was on both devices: counted once
        assertEquals(370 + 10 + 10 + 10 - 800 + 25, a2.ledger.values.sum())
        assertEquals(a2.ledger, b2.ledger)
        assertEquals(setOf(500, 870), a2.owned.toSet())
        // merging again changes nothing
        assertEquals(a2, SyncMerge.merge(a2, b))
    }

    @Test fun jsonRoundTrip() {
        val s = state(session(5, tag = "Sleep"), ledger = mapOf("base:x" to 1, "buy:2" to -3)).copy(
            milestones = setOf(10), achPaid = setOf("h4"), tags = listOf("Study", "Sleep"), tagColors = mapOf("Sleep" to 0xFF123456L))
        assertEquals(s, SyncMerge.fromJson(SyncMerge.toJson(s)))
    }

    @Test fun pairThenSyncOverTheNetwork() {
        val phone = Device("phone", state(session(1), session(2), ledger = mapOf("base:phone" to 370, "s:1" to 10, "s:2" to 10)), code = "123456")
        val tablet = Device("tablet", state(session(3), ledger = mapOf("s:3" to 15)))
        val server = SyncServer(phone, port = 0)
        try {
            val peer = SyncProtocol.pair("127.0.0.1", server.port, "123456", tablet)
            assertEquals("phone", peer.id)
            tablet.peers[peer.id] = peer
            assertTrue("phone saved the tablet", phone.peers.containsKey("tablet"))

            val got = SyncProtocol.sync("127.0.0.1", server.port, tablet, peer) { tablet.apply(it) }
            assertEquals(2, got.newSessions)
            assertEquals(390, got.coinChange)
            assertEquals(phone.state.sessions, tablet.state.sessions)
            assertEquals(phone.state.ledger, tablet.state.ledger)
            assertEquals(405, phone.state.ledger.values.sum())

            // syncing again brings nothing new
            assertTrue(SyncProtocol.sync("127.0.0.1", server.port, tablet, peer) { tablet.apply(it) }.nothingNew)
        } finally { server.stop() }
    }

    @Test fun wrongCodeIsRejectedOnBothSides() {
        val phone = Device("phone", state(), code = "123456")
        val tablet = Device("tablet", state())
        val server = SyncServer(phone, port = 0, onPairFailed = { phone.failedPairs++ })
        try {
            try { SyncProtocol.pair("127.0.0.1", server.port, "654321", tablet); fail("paired with a wrong code") }
            catch (e: SyncException) { assertTrue(e.message!!.contains("didn't match")) }
            Thread.sleep(300)
            assertTrue(phone.peers.isEmpty())
            assertEquals(1, phone.failedPairs)
        } finally { server.stop() }
    }

    @Test fun strangersCannotSync() {
        val phone = Device("phone", state(session(1)))
        val stranger = Device("stranger", state(session(9)))
        val server = SyncServer(phone, port = 0)
        try {
            val fake = SyncPeer("phone", "Phone", ByteArray(32))
            try { SyncProtocol.sync("127.0.0.1", server.port, stranger, fake) { stranger.apply(it) }; fail("stranger synced") }
            catch (e: SyncException) { assertTrue(e.message!!.contains("Pair them again")) }
            // and a device that knows the id but not the secret gets nothing either
            phone.peers["stranger"] = SyncPeer("stranger", "x", ByteArray(32) { 1 })
            try { SyncProtocol.sync("127.0.0.1", server.port, stranger, fake) { stranger.apply(it) }; fail("wrong secret synced") }
            catch (e: Exception) { /* expected */ }
            assertEquals(listOf(1L), phone.state.sessions.map { it.id })
            assertNull(phone.state.sessions.firstOrNull { it.id == 9L })
        } finally { server.stop() }
    }

    @Test fun notPairingWithoutACode() {
        val phone = Device("phone", state(), code = null)
        val server = SyncServer(phone, port = 0)
        try {
            try { SyncProtocol.pair("127.0.0.1", server.port, "123456", Device("t", state())); fail() }
            catch (e: SyncException) { assertTrue(e.message!!.contains("isn't showing a pairing code")) }
        } finally { server.stop() }
    }
}
