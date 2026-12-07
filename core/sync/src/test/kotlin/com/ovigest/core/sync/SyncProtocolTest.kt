package com.ovigest.core.sync

import com.ovigest.core.sync.protocol.ChangePager
import com.ovigest.core.sync.protocol.SyncChange
import com.ovigest.core.sync.protocol.SyncCodec
import com.ovigest.core.sync.protocol.SyncMessage
import com.ovigest.core.sync.protocol.SyncProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProtocolTest {

    private fun change(version: Long, payloadSize: Int = 100) = SyncChange(
        id = "c$version", entityType = "animal", entityId = "a$version",
        operation = "UPDATE", payload = "x".repeat(payloadSize),
        deviceId = "dev", version = version, createdAtEpochMillis = version,
    )

    @Test fun codec_roundTrip_allMessages() {
        val messages = listOf(
            SyncMessage.Hello("d", "n", "1.0", 3, 42),
            SyncMessage.HelloAck(false, "sync_untrusted"),
            SyncMessage.PullRequest(7),
            SyncMessage.PullReset,
            SyncMessage.ChangePage(listOf(change(1)), 1, true),
            SyncMessage.PageStream(1234),
            SyncMessage.PageAck(9),
            SyncMessage.FilesRequest(listOf(com.ovigest.core.sync.protocol.FilePull("f", "attachments/x.jpg", 128))),
            SyncMessage.FileBegin("f", "attachments/x.jpg", 2048, "abc", 128),
            SyncMessage.FileAck("f", true),
            SyncMessage.FileMissing("f"),
            SyncMessage.DirectionDone(3, 2),
            SyncMessage.DoneAck,
            SyncMessage.ProtocolError("sync_schema"),
        )
        messages.forEach { assertEquals(it, SyncCodec.decode(SyncCodec.encode(it))) }
    }

    @Test fun pager_preservesOrder_andCursors() {
        val window = (1L..30L).map { change(it, payloadSize = 900) }
        val pages = ChangePager.pages(window, windowHasMore = true)
        assertTrue(pages.size > 1)
        assertEquals(window.map { it.version }, pages.flatMap { it.changes }.map { it.version })
        pages.forEach { assertEquals(it.changes.last().version, it.lastCursor) }
        pages.dropLast(1).forEach { assertTrue(it.hasMore) }
        assertTrue(pages.last().hasMore)
    }

    @Test fun pager_smallWindow_singlePage_underControlLimit() {
        val pages = ChangePager.pages(listOf(change(1), change(2)), windowHasMore = false)
        assertEquals(1, pages.size)
        assertTrue(SyncCodec.encodePage(pages.first()).size <= SyncProtocol.CONTROL_MAX_BYTES)
        assertEquals(false, pages.first().hasMore)
    }

    @Test fun pager_oversizeSingleChange_isolatedPage() {
        val big = change(1, payloadSize = 40_000)
        val pages = ChangePager.pages(listOf(change(0), big, change(2)), windowHasMore = false)
        assertEquals(3, pages.size)
        assertTrue(SyncCodec.encodePage(pages[1]).size > SyncProtocol.CONTROL_MAX_BYTES) // → PageStream
    }

    @Test fun pager_empty_emptyList() {
        assertTrue(ChangePager.pages(emptyList(), false).isEmpty())
    }
}