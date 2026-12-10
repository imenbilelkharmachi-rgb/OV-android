package com.ovigest.feature.resources

import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ResourceFiltersTest {

    private fun resource(kind: ResourceKind, title: String, url: String? = null, note: String? = null) =
        Resource(
            id = "r", kind = kind, title = title, url = url, note = note,
            createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        )

    @Test fun allShowsEveryResourceKind() {
        ResourceKind.entries.forEach { kind ->
            assertTrue(ResourceFilters.matches(resource(kind, "x"), ResourceFilterKind.ALL, ""))
        }
    }

    @Test fun fileFilterNeverMatchesResources() {
        ResourceKind.entries.forEach { kind ->
            assertFalse(ResourceFilters.matches(resource(kind, "x"), ResourceFilterKind.FILE, ""))
        }
        assertTrue(ResourceFilters.showFiles(ResourceFilterKind.FILE))
        assertTrue(ResourceFilters.showFiles(ResourceFilterKind.ALL))
        assertFalse(ResourceFilters.showFiles(ResourceFilterKind.VIDEO))
    }

    @Test fun kindFilterIsExclusive() {
        val video = resource(ResourceKind.VIDEO, "Tonte", url = "https://youtu.be/x")
        assertTrue(ResourceFilters.matches(video, ResourceFilterKind.VIDEO, ""))
        assertFalse(ResourceFilters.matches(video, ResourceFilterKind.LINK, ""))
    }

    @Test fun querySearchesTitleUrlNote_caseInsensitive() {
        val r = resource(ResourceKind.LINK, "Guide Alimentation", url = "https://fao.org/ovin", note = "Hiver")
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "alimentation"))
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "FAO.ORG"))
        assertTrue(ResourceFilters.matches(r, ResourceFilterKind.ALL, "hiver"))
        assertFalse(ResourceFilters.matches(r, ResourceFilterKind.ALL, "introuvable"))
    }
}