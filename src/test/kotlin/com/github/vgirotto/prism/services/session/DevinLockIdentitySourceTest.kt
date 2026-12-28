package com.github.vgirotto.prism.services.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

/** Session identity from the CLI's own locks: one lock whose PID is a live descendant of the tab. */
class DevinLockIdentitySourceTest {

    @TempDir lateinit var locksDir: Path

    private fun lock(id: String, pid: String) = locksDir.resolve("$id.lock").toFile().writeText(pid)

    private fun source(vararg pids: Long) = DevinLockIdentitySource({ pids.toSet() }, locksDir)

    @Test
    fun `a single lock whose pid is a descendant identifies the session`() {
        lock("luxurious-blizzard", "4242")
        assertEquals(SessionIdentity("luxurious-blizzard", null), source(4242).poll())
    }

    @Test
    fun `a stale lock for a pid outside the set does not identify`() {
        lock("luxurious-blizzard", "9999")
        assertNull(source(4242).poll())
    }

    @Test
    fun `a stale lock beside a live one leaves the live one as the answer`() {
        lock("luxurious-blizzard", "4242")
        lock("dead-session", "9999")
        assertEquals(SessionIdentity("luxurious-blizzard", null), source(4242).poll())
    }

    @Test
    fun `no locks, or no live descendants, poll null`() {
        assertNull(source(4242).poll()) // No locks at all.
        lock("luxurious-blizzard", "4242")
        assertNull(source().poll()) // The tab has no live descendants.
    }

    @Test
    fun `two matching locks are ambiguous and poll null`() {
        lock("session-a", "4242")
        lock("session-b", "4243")
        assertNull(source(4242, 4243).poll())
    }

    @Test
    fun `files that are not locks, and locks that are not pids, are ignored`() {
        locksDir.resolve("notes.txt").toFile().writeText("4242")
        lock("garbage", "not-a-pid")
        assertNull(source(4242).poll())
    }

    @Test
    fun `a pid with surrounding whitespace still counts`() {
        lock("tidy-session", " 4242\n")
        assertEquals(SessionIdentity("tidy-session", null), source(4242).poll())
    }

    @Test
    fun `the source reports absolute state`() {
        assertTrue(source(4242).clearsWhenAbsent())
    }
}