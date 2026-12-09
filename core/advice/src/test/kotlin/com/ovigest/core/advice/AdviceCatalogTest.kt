package com.ovigest.core.advice

import com.ovigest.core.advice.markdown.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Garanties du catalogue : 700 conseils générés/module, 3 langues, unicité à la source. */
class AdviceCatalogTest {
    private val languages = listOf("fr", "ar", "en")

    // CORRECTIF : accolade fermante échappée — pattern IDENTIQUE à AdviceCatalog.slotRegex
    // (le moteur ICU d'Android refuse « } » non échappé ; on garde la parité JVM/Android).
    private val slot = Regex("\\{(\\w+)\\}")

    /** Clé de dictionnaire non traduite qui aurait « fuité » dans le texte rendu (snake_case). */
    private val leakedKey = Regex("\\b[a-z]{2,}_[a-z0-9_]+\\b")

    @Test
    fun everyModule_generatesExactly700Tips_inEveryLanguage() {
        val modules = AdviceCatalog.availableModules()
        assertEquals("Les 15 modules doivent être couverts.", AdviceModule.entries.size, modules.size)
        languages.forEach { lang ->
            modules.forEach { module ->
                val tips = AdviceCatalog.buildRaw(module, lang)
                assertEquals("700 conseils générés requis pour ${module.key} ($lang)", 700, tips.size)
                assertEquals(700, tips.map { it.id }.distinct().size)
            }
        }
    }

    /** CORRECTIF DOUBLONS : l'API publique build() ne livre JAMAIS deux fois le même conseil. */
    @Test
    fun build_returnsEachAdviceOnce_inEveryLanguage() {
        languages.forEach { lang ->
            AdviceCatalog.availableModules().forEach { module ->
                val tips = AdviceCatalog.build(module, lang)
                val fingerprints = tips.map { AdviceDedup.fingerprint(it) }
                assertEquals(
                    "doublons affichés ${module.key} ($lang)",
                    fingerprints.size, fingerprints.distinct().size,
                )
                assertEquals("identifiants dupliqués ${module.key} ($lang)", tips.size, tips.map { it.id }.distinct().size)
                assertTrue(tips.isNotEmpty())
            }
        }
    }

    /** OBJECTIF MISSION : chaque TITRE rendu n'apparaît qu'une seule fois dans la liste déroulante. */
    @Test
    fun build_returnsEachTitleOnce_inEveryLanguage() {
        languages.forEach { lang ->
            AdviceCatalog.availableModules().forEach { module ->
                val tips = AdviceCatalog.build(module, lang)
                val keys = tips.map { TextNormalizer.titleKey(it.title) }
                assertEquals(
                    "titres dupliqués ${module.key} ($lang)",
                    keys.size, keys.distinct().size,
                )
            }
        }
    }

    /** Les variantes contextuelles d'une même famille partageant un titre sont fusionnées. */
    @Test
    fun build_collapsesSameTitleContextualVariants() {
        AdviceCatalog.availableModules().forEach { module ->
            val raw = AdviceCatalog.buildRaw(module, "fr")
            val unique = AdviceCatalog.build(module, "fr")
            assertTrue("la déduplication ne doit jamais ajouter de conseil", unique.size <= raw.size)
            assertEquals(
                "chaque titre distinct doit être représenté ${module.key}",
                raw.map { TextNormalizer.titleKey(it.title) }.distinct().size,
                unique.size,
            )
        }
    }

    @Test
    fun allSlots_areResolved_andTextsAreNonEmpty() {
        languages.forEach { lang ->
            AdviceCatalog.availableModules().forEach { module ->
                AdviceCatalog.build(module, lang).forEach { tip ->
                    assertTrue(tip.title.isNotBlank() && tip.body.isNotBlank())
                    assertTrue("Slot non résolu : ${tip.id}", !slot.containsMatchIn(tip.title))
                    assertTrue("Slot non résolu : ${tip.id}", !slot.containsMatchIn(tip.body))
                    assertTrue(tip.sources.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun dictionary_coversEveryContextKey_inEveryLanguage() {
        languages.forEach { lang ->
            AdviceCatalog.availableModules().forEach { module ->
                AdviceCatalog.build(module, lang).forEach { tip ->
                    assertTrue("Clé non traduite dans ${tip.id} ($lang)", !leakedKey.containsMatchIn(tip.title))
                    assertTrue("Clé non traduite dans ${tip.id} ($lang)", !leakedKey.containsMatchIn(tip.body))
                    assertTrue("Thème non traduit : ${tip.id}", !tip.theme.startsWith("th_"))
                }
            }
        }
    }

    @Test
    fun priorities_categories_themes_arePopulated() {
        AdviceCatalog.availableModules().forEach { module ->
            val tips = AdviceCatalog.build(module, "fr")
            assertTrue("3 priorités requises : ${module.key}", tips.map { it.priority }.toSet().size == 3)
            assertTrue("Catégories insuffisantes : ${module.key}", tips.map { it.category }.toSet().size >= 2)
            assertTrue("Thèmes insuffisants : ${module.key}", tips.map { it.theme }.toSet().size >= 5)
        }
    }

    @Test
    fun totalGeneratedCatalog_is10500Tips() {
        val total = AdviceCatalog.availableModules().sumOf { AdviceCatalog.buildRaw(it, "fr").size }
        assertEquals(10_500, total)
    }
}