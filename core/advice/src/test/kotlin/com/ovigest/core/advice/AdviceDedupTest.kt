package com.ovigest.core.advice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Déduplication par titre rendu : le même conseil n'apparaît qu'une fois, titres distincts préservés. */
class AdviceDedupTest {

    private fun tip(
        id: String,
        title: String,
        body: String,
        module: AdviceModule = AdviceModule.FLOCK,
        category: AdviceCategory = AdviceCategory.HEALTH,
        priority: AdvicePriority = AdvicePriority.RECOMMENDED,
        sources: List<AdviceSource> = listOf(AdviceSources.MERCK),
    ) = AdviceTip(id, module, category, "th_monitoring", priority, title, body, sources, emptySet())

    @Test
    fun identicalContent_differentIdsSourcesCategoryModule_isCollapsed() {
        val a = tip("flock.x.0", "Eau", "Boire propre", priority = AdvicePriority.RECOMMENDED)
        val b = tip(
            "flock.x.1", "Eau", "Boire propre", priority = AdvicePriority.ESSENTIAL,
            sources = listOf(AdviceSources.NRC, AdviceSources.INRA), category = AdviceCategory.NUTRITION,
        )
        val c = tip("dashboard.x.0", "Eau", "Boire propre", module = AdviceModule.DASHBOARD)
        val result = AdviceDedup.dedupe(listOf(a, b, c))
        assertEquals(1, result.tips.size)
        assertEquals("flock.x.1", result.tips[0].id)
        assertEquals("flock.x.1", result.aliases["flock.x.0"])
        assertEquals("flock.x.1", result.aliases["dashboard.x.0"])
    }

    @Test
    fun distinctContent_sameTopic_isPreserved() {
        val a = tip("flock.water.0", "Eau : 3 L/j", "Brebis tarie")
        val b = tip("flock.water.1", "Eau : 6 L/j", "Brebis allaitante")
        val result = AdviceDedup.dedupe(listOf(a, b))
        assertEquals(2, result.tips.size)
        assertTrue(result.aliases.isEmpty())
    }

    /** OBJECTIF MISSION : même titre, corps contextuels différents → un seul conseil affiché. */
    @Test
    fun sameTitle_differentContextualBody_isCollapsed() {
        val a = tip("flock.ear_tag.0", "Boucle : pose correcte", "Brebis tarie en pastoral → pose au tiers moyen.")
        val b = tip("flock.ear_tag.1", "Boucle : pose correcte", "Brebis tarie en intensif → pose au tiers moyen.")
        val c = tip("flock.ear_tag.2", "Boucle : pose correcte", "Agneau sevré en pastoral → pose au tiers moyen.")
        val result = AdviceDedup.dedupe(listOf(a, b, c))
        assertEquals(1, result.tips.size)
        assertEquals("flock.ear_tag.0", result.tips[0].id)
        assertEquals("flock.ear_tag.0", result.aliases["flock.ear_tag.1"])
        assertEquals("flock.ear_tag.0", result.aliases["flock.ear_tag.2"])
    }

    /** Des titres distincts d'une même famille restent des conseils distincts. */
    @Test
    fun distinctTitles_sameFamily_arePreserved() {
        val a = tip("lambing.artificial_milk.0", "Lait artificiel : 15 % PV", "Semaine 1.")
        val b = tip("lambing.artificial_milk.8", "Lait artificiel : 20 % PV", "Semaine 3.")
        val result = AdviceDedup.dedupe(listOf(a, b))
        assertEquals(2, result.tips.size)
        assertTrue(result.aliases.isEmpty())
    }

    @Test
    fun fingerprint_ignoresCaseSpacesAndUnicodeForms() {
        val a = tip("m.x.0", "  Eau   propre ", "Ligne\nunique")
        val b = tip("m.x.1", "eau PROPRE", "Ligne  unique")
        assertEquals(AdviceDedup.fingerprint(a), AdviceDedup.fingerprint(b))
        assertEquals(1, AdviceDedup.dedupe(listOf(a, b)).tips.size)
    }

    @Test
    fun uniqueCatalog_isUnchanged() {
        val tips = (0 until 5).map { tip("flock.f.$it", "Titre $it", "Corps $it") }
        val result = AdviceDedup.dedupe(tips)
        assertEquals(tips, result.tips)
        assertTrue(result.aliases.isEmpty())
    }

    @Test
    fun everyModuleCatalog_hasNoContentDuplicate_afterDedupe_inEveryLanguage() {
        listOf("fr", "ar", "en").forEach { lang ->
            AdviceCatalog.availableModules().forEach { module ->
                val raw = AdviceCatalog.build(module, lang)
                val result = AdviceDedup.dedupe(raw)
                val fingerprints = result.tips.map { AdviceDedup.fingerprint(it) }
                assertEquals(
                    "doublons restants ${module.key} ($lang)",
                    fingerprints.size, fingerprints.distinct().size,
                )
                assertTrue(result.tips.size <= raw.size)
                assertEquals(
                    "conseil distinct perdu ${module.key} ($lang)",
                    raw.map { AdviceDedup.fingerprint(it) }.distinct().size, result.tips.size,
                )
                val kept = result.tips.map { it.id }.toSet()
                result.aliases.values.forEach { assertTrue(it in kept) }
            }
        }
    }
}