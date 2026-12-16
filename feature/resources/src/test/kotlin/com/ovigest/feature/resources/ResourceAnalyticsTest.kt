package com.ovigest.feature.resources

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * LOT RESSOURCES+ — moteur d'analyse PUR (aperçu, doublons URL/SHA-256, orphelins).
 * Aucune dépendance Android : test JVM standard du dépôt.
 */
class ResourceAnalyticsTest {

    private val now: Instant = Instant.parse("2026-12-16T12:00:00Z")

    private fun resource(
        id: String,
        kind: ResourceKind = ResourceKind.LINK,
        url: String? = null,
        ownerType: String? = null,
        ownerId: String? = null,
        createdAt: Instant = now,
        deletedAt: Instant? = null,
    ) = Resource(
        id = id, kind = kind, title = id, url = url,
        ownerType = ownerType, ownerId = ownerId,
        createdAt = createdAt, updatedAt = createdAt, deletedAt = deletedAt,
    )

    private fun attachment(
        id: String,
        sha: String = "sha-$id",
        size: Long = 1000L,
        kind: AttachmentKind = AttachmentKind.DOCUMENT,
        ownerType: String = EntityTypes.FARM,
        ownerId: String = EntityTypes.FARM,
        createdAt: Instant = now,
        deletedAt: Instant? = null,
    ) = Attachment(
        id = id, ownerType = ownerType, ownerId = ownerId, kind = kind,
        fileName = "$id.pdf", relativePath = "attachments/$id.pdf",
        mimeType = "application/pdf", sizeBytes = size, sha256 = sha,
        createdAt = createdAt, updatedAt = createdAt, deletedAt = deletedAt,
    )

    // ---- Clés d'URL ----

    @Test fun urlKey_youTubeVariantsShareVideoId() {
        val short = resource("r1", ResourceKind.VIDEO, url = "https://youtu.be/abc12345678")
        val watch = resource("r2", ResourceKind.VIDEO, url = "https://www.youtube.com/watch?v=abc12345678&utm_source=share")
        assertEquals("youtube:abc12345678", ResourceAnalytics.urlKey(short))
        assertEquals(ResourceAnalytics.urlKey(short), ResourceAnalytics.urlKey(watch))
    }

    @Test fun urlKey_trackingExcluded_usefulParamsKept() {
        val a = resource("r1", url = "https://example.com/Guide/?utm_medium=x&fbclid=y#frag")
        val b = resource("r2", url = "https://www.example.com/guide")
        assertEquals(ResourceAnalytics.urlKey(a), ResourceAnalytics.urlKey(b))
        val c = resource("r3", url = "https://example.com/guide?page=2")
        assertTrue(ResourceAnalytics.urlKey(c)!!.endsWith("?page=2"))
    }

    @Test fun urlKey_notApplicableToPlaceOrNote() {
        assertNull(ResourceAnalytics.urlKey(resource("r1", ResourceKind.PLACE)))
        assertNull(ResourceAnalytics.urlKey(resource("r2", ResourceKind.NOTE)))
        assertNull(ResourceAnalytics.urlKey(resource("r3", ResourceKind.LINK, url = "javascript:alert(1)")))
    }

    // ---- Doublons ----

    @Test fun duplicateUrlGroups_flagsEquivalentUrlsOnly() {
        val groups = ResourceAnalytics.duplicateUrlGroups(
            listOf(
                resource("r1", url = "https://youtu.be/abc12345678"),
                resource("r2", url = "https://youtube.com/watch?v=abc12345678"),
                resource("r3", url = "https://example.com/autre"),
                resource("r4", url = "https://youtu.be/abc12345678", deletedAt = now), // tombstone exclu
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf("r1", "r2"), groups[0].resourceIds)
    }

    @Test fun duplicateFileGroups_wastedBytesAreExact() {
        val groups = ResourceAnalytics.duplicateFileGroups(
            listOf(
                attachment("a1", sha = "same", size = 2048L),
                attachment("a2", sha = "same", size = 2048L),
                attachment("a3", sha = "same", size = 2048L),
                attachment("a4", sha = "other"),
                attachment("a5", sha = "same", size = 2048L, deletedAt = now), // tombstone exclu
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(3, groups[0].attachmentIds.size)
        assertEquals(4096L, groups[0].wastedBytes) // 2048 × (3 − 1)
    }

    // ---- Aperçu ----

    @Test fun overview_countsKindsStorageAndLinks() {
        val resources = listOf(
            resource("r1", ResourceKind.LINK, url = "https://a.com"),
            resource("r2", ResourceKind.VIDEO, url = "https://youtu.be/abc12345678", ownerType = EntityTypes.ANIMAL, ownerId = "a1"),
            resource("r3", ResourceKind.PLACE),
            resource("r4", ResourceKind.NOTE),
        )
        val attachments = listOf(
            attachment("f1", kind = AttachmentKind.PHOTO, size = 1000L),
            attachment("f2", ownerType = EntityTypes.ANIMAL, ownerId = "a1", size = 3000L),
        )
        val insights = ResourceAnalytics.insights(
            resources, attachments,
            favorites = setOf("r1", "f1", "fantome"),
            knownOwnerKeys = setOf(ResourceFilters.FARM_KEY, "animal:a1"),
            now = now,
        )
        val overview = insights.overview
        assertEquals(4, overview.resourceCount)
        assertEquals(1, overview.linkCount)
        assertEquals(1, overview.videoCount)
        assertEquals(1, overview.placeCount)
        assertEquals(1, overview.noteCount)
        assertEquals(2, overview.fileCount)
        assertEquals(1, overview.photoCount)
        assertEquals(1, overview.documentCount)
        assertEquals(4000L, overview.fileBytes)
        assertEquals(2, overview.linkedCount) // r2 + f2
        assertEquals(2, overview.favoriteCount) // fantome exclu
        assertEquals(0, overview.orphanCount)
    }

    @Test fun overview_recentWindowBoundaryIncluded() {
        val cutoff = now.minusSeconds(ResourceAnalytics.RECENT_WINDOW_DAYS * 24L * 3600L)
        val resources = listOf(
            resource("r1", createdAt = cutoff), // borne incluse
            resource("r2", createdAt = cutoff.minusSeconds(1)), // hors fenêtre
        )
        val insights = ResourceAnalytics.insights(resources, emptyList(), emptySet(), setOf(ResourceFilters.FARM_KEY), now)
        assertEquals(1, insights.overview.recentCount)
    }

    @Test fun insights_orphansUseCompleteDirectory() {
        val resources = listOf(
            resource("r1", ownerType = EntityTypes.ANIMAL, ownerId = "gone"),
            resource("r2", ownerType = EntityTypes.ANIMAL, ownerId = "known"),
            resource("r3"), // général : jamais orphelin
        )
        val attachments = listOf(
            attachment("f1"), // FARM : jamais orphelin
            attachment("f2", ownerType = EntityTypes.LOT, ownerId = "gone"),
        )
        val insights = ResourceAnalytics.insights(
            resources, attachments, emptySet(),
            knownOwnerKeys = setOf(ResourceFilters.FARM_KEY, "animal:known"),
            now = now,
        )
        assertEquals(setOf("r1"), insights.orphanResourceIds)
        assertEquals(setOf("f2"), insights.orphanAttachmentIds)
        assertEquals(2, insights.overview.orphanCount)
    }

    @Test fun insights_duplicateIdsFlagAllCopies() {
        val resources = listOf(
            resource("r1", url = "https://example.com/guide"),
            resource("r2", url = "https://example.com/guide?utm_source=x"),
        )
        val attachments = listOf(
            attachment("f1", sha = "same"),
            attachment("f2", sha = "same"),
        )
        val insights = ResourceAnalytics.insights(resources, attachments, emptySet(), setOf(ResourceFilters.FARM_KEY), now)
        assertEquals(setOf("r1", "r2"), insights.duplicateResourceIds)
        assertEquals(setOf("f1", "f2"), insights.duplicateAttachmentIds)
        assertEquals(1, insights.overview.duplicateUrlCount)
        assertEquals(1, insights.overview.duplicateFileCount)
        assertEquals(1000L, insights.overview.duplicateFileBytes)
    }
}