package com.ovigest.core.advice

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Migration Markdown : les ressources de connaissances sont exclusivement des .md.
 * Vérifie la présence des 48 fichiers (base + 15 modules x fr/ar/en), l'absence de tout
 * repli JSON (knowledge_*.json), et la livraison du wiki (manifeste + index trilingues).
 */
class MarkdownResourcesTest {
    private val langs = listOf("fr", "ar", "en")
    private val modules = AdviceModule.entries.map { it.key }

    private fun resource(path: String) = MarkdownResourcesTest::class.java.getResourceAsStream(path)

    @Test
    fun knowledgeFiles_areMarkdown_only() {
        langs.forEach { lang ->
            assertNotNull("base.md manquant pour $lang", resource("/advice/knowledge/$lang/base.md"))
            assertNull("repli JSON base interdit pour $lang", resource("/advice/knowledge_$lang.json"))
            modules.forEach { module ->
                assertNotNull("$module.md manquant pour $lang", resource("/advice/knowledge/$lang/$module.md"))
                assertNull("repli JSON module interdit: $module ($lang)", resource("/advice/knowledge_${module}_$lang.json"))
            }
        }
    }

    @Test
    fun baseDictionary_isNotEmpty_inEveryLanguage() {
        langs.forEach { lang ->
            val text = resource("/advice/knowledge/$lang/base.md")!!.readBytes().decodeToString()
            assertTrue("frontmatter knowledge requis ($lang)", text.contains("type: knowledge"))
            assertTrue("dictionnaire requis ($lang)", text.contains("# Dictionary"))
        }
    }

    @Test
    fun wikiResources_areDelivered() {
        assertNotNull("manifest.md manquant", resource("/advice/wiki/manifest.md"))
        langs.forEach { lang ->
            assertNotNull("index.md manquant pour $lang", resource("/advice/wiki/$lang/index.md"))
            assertNotNull("article nutrition/water manquant ($lang)", resource("/advice/wiki/$lang/nutrition/water.md"))
        }
    }
}