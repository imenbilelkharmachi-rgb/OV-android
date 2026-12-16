package com.ovigest.feature.resources

import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * LOT RESSOURCES+ — moteur de bibliothèque PUR (tri, favoris, association, recherche
 * tolérante, fichiers). Aucune dépendance Android : test JVM standard du dépôt.
 */
class ResourceLibraryLogicTest {

    private fun resource(
        id: String,
        kind: ResourceKind = ResourceKind.LINK,
        title: String = "t",
        url: String? = null,
        note: String? = null,
        ownerType: String? = null,
        ownerId: String? = null,
        createdAt: Instant = Instant.EPOCH,
    ) = Resource(
        id = id, kind = kind, title = title, url = url, note = note,
        ownerType = ownerType, ownerId = ownerId,
        createdAt = createdAt, updatedAt = createdAt,
    )

    private fun attachment(
        id: String,
        fileName: String = "f.pdf",
        ownerType: String = EntityTypes.FARM,
        ownerId: String = EntityTypes.FARM,
        createdAt: Instant = Instant.EPOCH,
    ) = Attachment(
        id = id, ownerType = ownerType, ownerId = ownerId,
        kind = AttachmentKind.DOCUMENT, fileName = fileName,
        relativePath = "attachments/$id.pdf", mimeType = "application/pdf",
        sizeBytes = 1000L, sha256 = "sha-$id",
        createdAt = createdAt, updatedAt = createdAt,
    )

    // ---- Recherche tolérante (G4) ----

    @Test fun foldedSearch_ignoresDiacritics() {
        val r = resource("r1", title = "Guide éleveur ovin")
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "eleveur"))
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "ÉLEVEUR"))
    }

    @Test fun foldedSearch_ignoresArabicDiacriticsAndAlefForms() {
        val r = resource("r1", title = "مَلاحظة الأغنية")
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "ملاحظة الاغنية"))
    }

    @Test fun legacyMatches_stillWorks() {
        val r = resource("r1", title = "Guide Alimentation", url = "https://fao.org/ovin", note = "Hiver")
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "alimentation"))
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "FAO.ORG"))
        assertFalse(ResourceFilters.matches(r, ResourceFilterKind.ALL, "introuvable"))
        assertFalse(ResourceFilters.matches(r, ResourceFilterKind.FILE, ""))
    }

    // ---- Recherche des fichiers (G1) ----

    @Test fun attachmentQuery_matchesFileName() {
        val a = attachment("a1", fileName = "Ordonnance vétérinaire.pdf")
        assertTrue(ResourceFilters.matchesAttachment(a, ResourceFilterKind.ALL, "ordonnance", null, false, emptySet()))
        assertTrue(ResourceFilters.matchesAttachment(a, ResourceFilterKind.FILE, "VETERINAIRE", null, false, emptySet()))
        assertFalse(ResourceFilters.matchesAttachment(a, ResourceFilterKind.ALL, "facture", null, false, emptySet()))
        assertFalse(ResourceFilters.matchesAttachment(a, ResourceFilterKind.VIDEO, "", null, false, emptySet()))
    }

    // ---- Filtre par association (G5) ----

    @Test fun ownerFilter_farmKeyMatchesGeneralItems() {
        val general = resource("r1")
        val linked = resource("r2", ownerType = EntityTypes.ANIMAL, ownerId = "a1")
        val farmFile = attachment("a1")
        val animalFile = attachment("a2", ownerType = EntityTypes.ANIMAL, ownerId = "a1")
        assertTrue(ResourceFilters.matches(general, ResourceFilterKind.ALL, "", ResourceFilters.FARM_KEY, false, emptySet()))
        assertFalse(ResourceFilters.matches(linked, ResourceFilterKind.ALL, "", ResourceFilters.FARM_KEY, false, emptySet()))
        assertTrue(ResourceFilters.matchesAttachment(farmFile, ResourceFilterKind.ALL, "", ResourceFilters.FARM_KEY, false, emptySet()))
        assertFalse(ResourceFilters.matchesAttachment(animalFile, ResourceFilterKind.ALL, "", ResourceFilters.FARM_KEY, false, emptySet()))
    }

    @Test fun ownerFilter_specificKeyIsExact() {
        val linked = resource("r1", ownerType = EntityTypes.ANIMAL, ownerId = "a1")
        assertTrue(ResourceFilters.matches(linked, ResourceFilterKind.ALL, "", "animal:a1", false, emptySet()))
        assertFalse(ResourceFilters.matches(linked, ResourceFilterKind.ALL, "", "animal:a2", false, emptySet()))
        assertFalse(ResourceFilters.matches(linked, ResourceFilterKind.ALL, "", ResourceFilters.FARM_KEY, false, emptySet()))
    }

    // ---- Favoris + tri (G3) ----

    @Test fun favoritesOnly_keepsOnlyFavorites() {
        val fav = resource("fav")
        val other = resource("other")
        assertTrue(ResourceFilters.matches(fav, ResourceFilterKind.ALL, "", null, true, setOf("fav")))
        assertFalse(ResourceFilters.matches(other, ResourceFilterKind.ALL, "", null, true, setOf("fav")))
    }

    @Test fun sort_recentFavoritesPinnedFirst() {
        val oldFavorite = resource("fav", title = "Ancien", createdAt = Instant.EPOCH)
        val recent = resource("new", title = "Récent", createdAt = Instant.EPOCH.plusSeconds(100))
        val sorted = ResourceFilters.visibleResources(
            listOf(recent, oldFavorite), ResourceFilterKind.ALL, "", null, false, setOf("fav"), ResourceSort.RECENT,
        )
        assertEquals(listOf("fav", "new"), sorted.map { it.id })
    }

    @Test fun sort_titleUsesFoldedKey() {
        val b = resource("b", title = "Élevage")
        val a = resource("a", title = "alimentation")
        val sorted = ResourceFilters.visibleResources(
            listOf(b, a), ResourceFilterKind.ALL, "", null, false, emptySet(), ResourceSort.TITLE,
        )
        assertEquals(listOf("a", "b"), sorted.map { it.id })
    }

    @Test fun sort_oldestAndKind_areDeterministic() {
        val r1 = resource("r1", kind = ResourceKind.NOTE, createdAt = Instant.EPOCH.plusSeconds(10))
        val r2 = resource("r2", kind = ResourceKind.LINK, createdAt = Instant.EPOCH)
        val oldest = ResourceFilters.visibleResources(listOf(r1, r2), ResourceFilterKind.ALL, "", null, false, emptySet(), ResourceSort.OLDEST)
        assertEquals(listOf("r2", "r1"), oldest.map { it.id })
        val byKind = ResourceFilters.visibleResources(listOf(r1, r2), ResourceFilterKind.ALL, "", null, false, emptySet(), ResourceSort.KIND)
        assertEquals(listOf("r2", "r1"), byKind.map { it.id }) // LINK (ordinal 0) avant NOTE (ordinal 3)
    }

    @Test fun sort_attachmentsFavoritesFirstThenRecent() {
        val fav = attachment("fav", createdAt = Instant.EPOCH)
        val recent = attachment("new", createdAt = Instant.EPOCH.plusSeconds(50))
        val sorted = ResourceFilters.visibleAttachments(
            listOf(recent, fav), ResourceFilterKind.ALL, "", null, false, setOf("fav"), ResourceSort.RECENT,
        )
        assertEquals(listOf("fav", "new"), sorted.map { it.id })
    }

    @Test fun sort_unknownNameFallsBackToRecent() {
        assertEquals(ResourceSort.RECENT, ResourceSort.fromName("FUTURE_SORT"))
        assertEquals(ResourceSort.RECENT, ResourceSort.fromName(null))
        assertEquals(ResourceSort.TITLE, ResourceSort.fromName("TITLE"))
    }
}