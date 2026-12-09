// wiki/WikiRepositoryTest.kt  (phase 1 : absence gracieuse, sans ressources)
package com.ovigest.core.advice.wiki

import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdviceCategory
import org.junit.Assert.*
import org.junit.Test

class WikiRepositoryTest {
    @Test fun absentWikiIsGraceful() {
        assertFalse(WikiRepository.isAvailable())
        assertTrue(WikiRepository.articleIds().isEmpty())
        assertTrue(WikiRepository.sections("fr").isEmpty())
        assertNull(WikiRepository.article("nutrition/water", "fr"))
        assertNull(WikiRepository.forContext(AdviceModule.NUTRITION, AdviceCategory.NUTRITION, "fr"))
        assertNull(WikiRepository.resolveLink("nutrition/water", "requirements.md"))
    }
}