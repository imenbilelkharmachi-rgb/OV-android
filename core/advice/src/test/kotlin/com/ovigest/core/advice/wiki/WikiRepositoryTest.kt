package com.ovigest.core.advice.wiki

import com.ovigest.core.advice.AdviceCatalog
import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdviceModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 : le wiki Markdown est LIVRÉ (manifeste + articles fr/ar/en).
 * Ces tests garantissent la parité trilingue, la résolution des liens et la
 * couverture conseil → article pour chaque paire (module, catégorie) du catalogue.
 */
class WikiRepositoryTest {

    private val languages = listOf("fr", "ar", "en")

    @Test
    fun wikiIsDelivered() {
        assertTrue(WikiRepository.isAvailable())
        assertTrue(WikiRepository.articleIds().isNotEmpty())
        languages.forEach { lang ->
            assertTrue(WikiRepository.sections(lang).isNotEmpty())
            assertTrue(WikiRepository.homeIntro(lang).isNotEmpty())
        }
    }

    @Test
    fun everyArticle_existsInThreeLanguages_withConsistentIdentity() {
        val ids = WikiRepository.articleIds()
        assertTrue(ids.isNotEmpty())
        ids.forEach { id ->
            languages.forEach { lang ->
                val article = WikiRepository.article(id, lang)
                assertNotNull("Article $id manquant en $lang", article)
                assertEquals("Langue non résolue pour $id ($lang)", lang, article!!.lang)
                assertEquals(id, article.meta.id)
                assertEquals(id.substringBefore('/'), article.meta.section)
                assertTrue(article.meta.title.isNotBlank())
                assertTrue(article.meta.sources.isNotEmpty())
                assertTrue(article.meta.modules.isNotEmpty())
                assertTrue(article.plainBody.isNotBlank())
            }
        }
    }

    @Test
    fun relatedArticles_allExist() {
        languages.forEach { lang ->
            WikiRepository.articleMetas(lang).forEach { meta ->
                val related = WikiRepository.related(meta, lang)
                assertEquals(meta.related.size, related.size)
            }
        }
    }

    @Test
    fun relativeLinks_resolve() {
        assertEquals("nutrition/energy-protein", WikiRepository.resolveLink("nutrition/water", "energy-protein.md"))
        assertEquals("reproduction/mating", WikiRepository.resolveLink("nutrition/water", "../reproduction/mating.md"))
        assertNull(WikiRepository.resolveLink("nutrition/water", "https://example.org"))
        assertNull(WikiRepository.resolveLink("nutrition/water", "inexistant.md"))
    }

    @Test
    fun search_worksInEveryLanguage() {
        assertTrue(WikiRepository.search("fr", "eau").any { it.id == "nutrition/water" })
        assertTrue(WikiRepository.search("en", "water").any { it.id == "nutrition/water" })
        assertTrue(WikiRepository.search("ar", "الماء").any { it.id == "nutrition/water" })
        assertTrue(WikiRepository.search("fr", "zzzz_inexistant").isEmpty())
    }

    @Test
    fun forContext_coversEveryCatalogPair() {
        // Pour chaque paire (module, catégorie) réellement présente dans le catalogue,
        // un article wiki direct (même module ET même catégorie) doit exister.
        AdviceCatalog.availableModules().forEach { module ->
            val categories = AdviceCatalog.build(module, "fr").map { it.category }.toSet()
            categories.forEach { category ->
                val meta = WikiRepository.forContext(module, category, "fr")
                assertNotNull("Aucun article pour ${module.key}/$category", meta)
                assertTrue(module in meta!!.modules)
                assertEquals(category, meta.category)
            }
        }
    }

    @Test
    fun sectionArticles_areOrderedAndScoped() {
        val sections = WikiRepository.sections("fr")
        sections.forEach { section ->
            val articles = WikiRepository.articlesInSection(section.id, "fr")
            assertTrue(articles.isNotEmpty())
            assertTrue(articles.all { it.section == section.id })
            assertEquals(articles.sortedBy { it.order }, articles)
        }
        assertFalse(WikiRepository.articlesInSection("inconnue", "fr").isNotEmpty())
    }
}