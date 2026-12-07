package com.ovigest.core.sync

import com.ovigest.core.sync.apply.Baselines
import com.ovigest.core.sync.apply.ConflictPolicy
import com.ovigest.core.sync.apply.Decision
import com.ovigest.core.sync.apply.LocalStamp
import com.ovigest.core.sync.apply.RemoteStamp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Politique de conflit : idempotence, LWW déterministe, concurrence. */
class ConflictPolicyTest {
    private val base = Baselines(lastSentLocalVersion = 10, lastReceivedRemoteVersion = 20, myDeviceId = "me")
    private fun local(at: Long, by: String = "me", v: Long = 11, deleted: Boolean = false) = LocalStamp(at, by, v, deleted)
    private fun remote(at: Long, by: String = "peer", v: Long = 21, deleted: Boolean = false) = RemoteStamp(at, by, v, deleted)

    @Test fun absentLocal_applies() {
        assertEquals(Decision.Apply, ConflictPolicy.decide(null, remote(100), base))
    }

    @Test fun sameAuthor_staleOrEqual_skips() {
        assertEquals(Decision.Skip, ConflictPolicy.decide(local(100, by = "peer", v = 21), remote(100, v = 21), base))
        assertEquals(Decision.Skip, ConflictPolicy.decide(local(100, by = "peer", v = 22), remote(90, v = 21), base))
    }

    @Test fun sameAuthor_newer_applies() {
        assertEquals(Decision.Apply, ConflictPolicy.decide(local(100, by = "peer", v = 20), remote(110, v = 21), base))
    }

    @Test fun lww_remoteNewer_applies_withoutConcurrency() {
        // Notre version 11 <= baseline 10 ? non : 11 > 10 mais remote 21 <= baseline 20 ? non → concurrence.
        // Cas non concurrent : notre écriture déjà connue du pair (v=10 <= baseline).
        assertEquals(Decision.Apply, ConflictPolicy.decide(local(100, v = 10), remote(200, v = 19), base))
    }

    @Test fun lww_localNewer_skips() {
        assertEquals(Decision.Skip, ConflictPolicy.decide(local(300, v = 10), remote(200, v = 19), base))
    }

    @Test fun tie_deterministicByDeviceId() {
        // "peer" > "me" lexicographiquement → distant gagne ; identique des deux côtés.
        assertEquals(Decision.Apply, ConflictPolicy.decide(local(100, v = 10), remote(100, by = "peer", v = 19), base))
        assertEquals(Decision.Skip, ConflictPolicy.decide(local(100, by = "zz", v = 10), remote(100, by = "peer", v = 19), base))
    }

    @Test fun concurrent_remoteWins_conflictApply() {
        assertEquals(Decision.ConflictApplyRemote, ConflictPolicy.decide(local(100, v = 11), remote(200, v = 21), base))
    }

    @Test fun concurrent_localWins_conflictKeep() {
        assertEquals(Decision.ConflictKeepLocal, ConflictPolicy.decide(local(300, v = 11), remote(200, v = 21), base))
    }

    @Test fun concurrent_deleteVsEdit_isConflict() {
        assertEquals(Decision.ConflictApplyRemote, ConflictPolicy.decide(local(100, v = 11), remote(200, v = 21, deleted = true), base))
        assertEquals(Decision.ConflictKeepLocal, ConflictPolicy.decide(local(300, v = 11), remote(200, v = 21, deleted = true), base))
    }
}