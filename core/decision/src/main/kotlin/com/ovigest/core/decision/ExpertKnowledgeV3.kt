package com.ovigest.core.decision

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT EXPERT v3 — socle scientifique ADDITIF (pur, JVM, déterministe, sans exception traversante).
 *
 * Ce fichier n'altère AUCUN type existant : il expose des fonctions pures réutilisables par
 * ActionPlanner / RationAdvisor / BreedingStrategyPlanner (cf. spécification d'intégration).
 * Chaque modèle porte sa source, sa formule, ses conditions de validité et son niveau de preuve.
 * Aucune valeur n'est inventée : donnée manquante -> null / INSUFFICIENT, jamais un chiffre fabriqué.
 *
 * Sources vérifiées (consultées) :
 *  - AHDB (2024) Managing breeding ewes : flushing NEC 2–4, scan 70–90 j, sevrage ~12 sem.
 *  - Teagasc : colostrum 50 ml/kg <= 6 h, 200 ml/kg/24 h ; BSE bélier 6–8 sem avant lutte.
 *  - Atti N., Thériez M., Abdennebi L. (2001) Anim. Res. 50:135–144 (Barbarine, INRAT/INRA).
 *  - FAO (2010) Breeding strategies for sustainable management of AnGR, APH Guidelines 3 (ΔF/Ne).
 *  - van Wyk & Bath (2002) Vet. Res. 33:509–529 (FAMACHA) — rappel, géré par l'existant.
 */
internal object ExpertKnowledgeV3 {

    /** Identifiants de sources (à ajouter à DecisionSourceIds + DecisionReferences, cf. intégration). */
    object Sources {
        const val AHDB = "ahdb2024"
        const val TEAGASC = "teagasc"
        const val ATTI = "atti2001"
        const val FAO = "fao"
    }

    // ─────────────────────────── COLOSTRUM (Teagasc) ───────────────────────────

    const val COLOSTRUM_FIRST_ML_PER_KG = 50.0
    const val COLOSTRUM_24H_ML_PER_KG = 200.0

    enum class ColostrumUrgency { FIRST_FEED_NOW, COMPLETE_24H }

    /**
     * Volume de colostrum calculé depuis le poids de naissance MESURÉ.
     * null si poids inconnu/invalide (aucun volume inventé) ou fenêtre dépassée ou déjà reçu.
     * Limite : LambBirth ne stocke pas l'heure de naissance -> on ne cible que « né aujourd'hui »
     * (ageDays == 0), urgence FIRST_FEED_NOW par prudence (Teagasc : 1er repas <= 6 h).
     */
    data class ColostrumAdvice(
        val firstFeedMl: Double,
        val total24hMl: Double,
        val urgency: ColostrumUrgency,
        val evidence: EvidenceLevel,
        val sourceIds: List<String>,
    )

    fun colostrumAdvice(birthWeightKg: Double?, ageDays: Int?, colostrumReceived: Boolean?): ColostrumAdvice? {
        if (ageDays == null || ageDays != 0) return null
        if (colostrumReceived == true) return null
        if (birthWeightKg == null || !birthWeightKg.isFinite() || birthWeightKg <= 0.0) return null
        return ColostrumAdvice(
            firstFeedMl = COLOSTRUM_FIRST_ML_PER_KG * birthWeightKg,
            total24hMl = COLOSTRUM_24H_ML_PER_KG * birthWeightKg,
            urgency = ColostrumUrgency.FIRST_FEED_NOW,
            evidence = EvidenceLevel.ESTABLISHED,
            sourceIds = listOf(Sources.TEAGASC),
        )
    }

    // ─────────────────────────── FLUSHING (AHDB + Atti) ───────────────────────────

    enum class FlushingBand { THIN, ELIGIBLE, FAT, UNKNOWN }

    /**
     * Ciblage du flushing : AHDB 2024 — effet maximal NEC 2–4, nul >= 4 ou <= 2 ;
     * prudence NEC 2–3 (risque de portées multiples chez des brebis encore maigres).
     * [breedKey] = clé du profil racial (BreedReference.Profile.key) ; null = race non reconnue.
     * Cibles raciales Barbarine/QFO d'après Atti 2001 (format-dépendant, plage prudente 2,0–3,0).
     */
    data class FlushingAssessment(
        val band: FlushingBand,
        val cautionMultiples: Boolean,
        val breedTargetMin: Double?,
        val breedTargetMax: Double?,
        val thinByBreed: Boolean?,
        val evidence: EvidenceLevel,
        val sourceIds: List<String>,
    )

    private val fatTailedNaKeys = setOf("barbarine", "qfo")

    fun flushingAssessment(bcs: Double?, breedKey: String?, weightKg: Double?): FlushingAssessment {
        val band = when {
            bcs == null || !bcs.isFinite() -> FlushingBand.UNKNOWN
            bcs < 2.0 -> FlushingBand.THIN
            bcs > 4.0 -> FlushingBand.FAT
            else -> FlushingBand.ELIGIBLE
        }
        val caution = bcs != null && bcs.isFinite() && bcs >= 2.0 && bcs < 3.0
        val na = breedKey != null && breedKey in fatTailedNaKeys
        val targetMin = if (na) 2.0 else null
        val targetMax = if (na) 3.0 else null
        val thinByBreed = if (na) {
            (bcs != null && bcs.isFinite() && bcs < 1.5) ||
                (weightKg != null && weightKg.isFinite() && weightKg < 35.0)
        } else null
        val evidence = if (band == FlushingBand.UNKNOWN) EvidenceLevel.INSUFFICIENT else EvidenceLevel.ESTIMATED
        return FlushingAssessment(
            band = band, cautionMultiples = caution,
            breedTargetMin = targetMin, breedTargetMax = targetMax, thinByBreed = thinByBreed,
            evidence = evidence,
            sourceIds = if (na) listOf(Sources.AHDB, Sources.ATTI) else listOf(Sources.AHDB),
        )
    }

    // ─────────────────────────── APTITUDE BÉLIER (Teagasc / AHDB) ───────────────────────────

    const val BSE_LEAD_DAYS = 56L
    const val BSE_TRIGGER_WINDOW_DAYS = 70L

    /** Échéance d'examen = début lutte − 8 semaines (Teagasc 6–8 sem ; AHDB >= 10 sem pour le MOT). */
    fun bseDueDate(campaignStart: LocalDate): LocalDate = campaignStart.minusDays(BSE_LEAD_DAYS)

    /** Déclenchement quand la lutte démarre dans [0, 70] jours (laisse le temps de réformer/remplacer). */
    fun bseWindowOpen(campaignStart: LocalDate, today: LocalDate): Boolean {
        val d = ChronoUnit.DAYS.between(today, campaignStart)
        return d in 0..BSE_TRIGGER_WINDOW_DAYS
    }

    // ─────────────────────────── CONSANGUINITÉ ΔF / Ne (FAO) ───────────────────────────

    const val DEFAULT_GENERATION_INTERVAL_YEARS = 2.5
    const val DELTA_F_ALERT_PERCENT = 1.0
    const val MIN_COHORT_SIZE = 5
    const val MIN_COHORTS = 2

    /** Moyenne de consanguinité (en %) d'une cohorte de naissance. */
    data class CohortF(val year: Int, val meanFPercent: Double, val n: Int)

    /**
     * ΔF par génération = pente de la régression linéaire F(%)~année × intervalle de génération.
     * Ne = 1 / (2 ΔF) avec ΔF en fraction (FAO). Alerte si ΔF > 1 %/génération.
     * LIMITES : régression sur MOYENNES de cohorte (pas individuelle) ; >= 2 cohortes >= 5 animaux,
     * années distinctes ; pedigree complet requis en amont (F calculé par GeneticsMetrics).
     * Une pente négative (diversité qui se rétablit) n'alerte pas et ne produit pas de Ne.
     */
    data class InbreedingTrend(
        val deltaPerGenerationPercent: Double?,
        val effectivePopulationSize: Double?,
        val alert: Boolean,
        val sampleCohorts: Int,
        val sampleAnimals: Int,
        val evidence: EvidenceLevel,
        val sourceIds: List<String>,
    )

    fun inbreedingTrend(
        cohorts: List<CohortF>,
        generationIntervalYears: Double = DEFAULT_GENERATION_INTERVAL_YEARS,
    ): InbreedingTrend {
        val valid = cohorts.filter { it.n >= MIN_COHORT_SIZE && it.meanFPercent.isFinite() }
            .groupBy { it.year }
            .map { (year, list) -> CohortF(year, list.map { it.meanFPercent }.average(), list.sumOf { it.n }) }
            .sortedBy { it.year }
        val animals = valid.sumOf { it.n }
        if (valid.size < MIN_COHORTS || generationIntervalYears <= 0.0) {
            return InbreedingTrend(null, null, false, valid.size, animals, EvidenceLevel.INSUFFICIENT, listOf(Sources.FAO))
        }
        val xs = valid.map { it.year.toDouble() }
        val ys = valid.map { it.meanFPercent }
        val mx = xs.average(); val my = ys.average()
        var sxy = 0.0; var sxx = 0.0
        for (i in xs.indices) { sxy += (xs[i] - mx) * (ys[i] - my); sxx += (xs[i] - mx) * (xs[i] - mx) }
        if (sxx <= 0.0) {
            return InbreedingTrend(null, null, false, valid.size, animals, EvidenceLevel.INSUFFICIENT, listOf(Sources.FAO))
        }
        val slopePerYear = sxy / sxx
        val deltaPerGen = slopePerYear * generationIntervalYears
        val ne = if (deltaPerGen > 0.0) 50.0 / deltaPerGen else null
        return InbreedingTrend(
            deltaPerGenerationPercent = deltaPerGen,
            effectivePopulationSize = ne,
            alert = deltaPerGen > DELTA_F_ALERT_PERCENT,
            sampleCohorts = valid.size, sampleAnimals = animals,
            evidence = EvidenceLevel.ESTIMATED, sourceIds = listOf(Sources.FAO),
        )
    }

    // ─────────────────────────── CLASSE DE PORTÉE (regroupement rations) ───────────────────────────

    /** "single" / "multiple" / "unknown" — clé stable traduite côté feature (jamais de portée inventée). */
    fun litterClass(litterSize: Int?): String = when {
        litterSize == null || litterSize < 1 -> "unknown"
        litterSize == 1 -> "single"
        else -> "multiple"
    }
}