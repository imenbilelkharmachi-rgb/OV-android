package com.ovigest.core.zootech

import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex
import kotlin.math.pow

/**
 * Entrées du modèle de besoins.
 * @param weightKg poids vif (kg)
 * @param lateGestation true si derniers 6 semaines de gestation
 * @param litterSize nombre d'agneaux attendus/allaités (1 par défaut)
 * @param milkYieldKgPerDay production laitière mesurée si disponible (sinon estimée)
 * @param flushing true si flushing alimentaire (pré-lutte)
 * @param matingSeasonRam true si bélier en période de lutte
 */
data class RequirementsInput(
    val weightKg: Double,
    val sex: Sex,
    val physiologicalStatus: PhysiologicalStatus,
    val ageDays: Int? = null,
    val targetDailyGainKg: Double? = null,
    val litterSize: Int? = null,
    val milkYieldKgPerDay: Double? = null,
    val flushing: Boolean = false,
    val matingSeasonRam: Boolean = false,
    val lateGestation: Boolean = false,
)

/** Besoins journaliers estimés (MS kg, énergie MJ, protéines/minéraux g). */
data class NutrientRequirements(
    val dryMatterIntakeKg: Double,
    val energyMeMjPerDay: Double,
    val crudeProteinGPerDay: Double,
    val calciumGPerDay: Double,
    val phosphorusGPerDay: Double,
)

/** Ingrédient de ration pour évaluation (valeurs nutritionnelles par kg MS, prix par kg tel quel). */
data class RationIngredientInput(
    val name: String,
    val quantityAsFedKg: Double,
    val dryMatterPct: Double,
    val energyMeMjPerKgDm: Double,
    val crudeProteinPctDm: Double,
    val calciumPctDm: Double?,
    val phosphorusPctDm: Double?,
    val pricePerKgAsFed: Double?,
)

data class RationTotals(
    val dryMatterKg: Double,
    val energyMeMj: Double,
    val crudeProteinG: Double,
    val calciumG: Double,
    val phosphorusG: Double,
    val costPerDay: Double?,
)

enum class RationFlag {
    ENERGY_DEFICIT, ENERGY_EXCESS,
    PROTEIN_DEFICIT, PROTEIN_EXCESS,
    CA_P_RATIO_LOW, CA_P_RATIO_HIGH,
    CALCIUM_DEFICIT, PHOSPHORUS_DEFICIT,
    MINERAL_DATA_MISSING,

    /**
     * LOT N2 — la ration dépasse la capacité d'ingestion physique estimée
     * (MS totale > CMS estimé × 1,10). Une ration non ingestible ne peut pas
     * couvrir les besoins, même si ses totaux théoriques sont corrects.
     * Valeur AJOUTÉE en fin d'enum : aucune valeur existante renommée/déplacée.
     */
    DM_INTAKE_EXCEEDED,
}

data class RationEvaluation(
    val totals: RationTotals,
    val caPRatio: Double?,
    val energyCoveragePercent: Double?,
    val proteinCoveragePercent: Double?,
    val flags: List<RationFlag>,
)

/**
 * MODÈLE SIMPLIFIÉ DE BESOINS — INDICATIF.
 * Ne remplace pas un avis nutritionnel/vétérinaire ; les constantes sont documentées
 * et devront être affinées (race, climat, parcours) dans les réglages (LOT 7/11).
 *
 * Constantes (ordres de grandeur ovins, littérature NRC/INRA simplifiée) :
 * - Entretien ME : 0,45 MJ EM / kg^0,75 / jour
 * - Ingestion MS : 2,5 % PV (entretien), 2,8 % (fin gestation), 4 % (lactation),
 *   3,5 % (croissance), 3,2 % (engraissement)
 * - Gestation : fin = 1,5 × entretien (simple) / 1,7 × (multiple) ; début = 1,1 ×
 * - Lactation : + 6,5 MJ EM / kg lait ; lait estimé = 1,2 kg / agneau allaité si non mesuré
 * - Croissance : + 20 MJ EM / kg gain ; engraissement : + 22 MJ EM / kg gain
 * - Flushing : +15 % énergie ; bélier en lutte : +20 % entretien
 * - Protéines (g PB / MJ EM) : 7 entretien, 8 début gestation, 10 fin gestation,
 *   12 lactation, 11 croissance, 9 engraissement
 * - Calcium (g / kg MS ingérée) : 3 entretien, 4 gestation/croissance, 5 lactation ;
 *   Phosphore = Ca / 1,5 (ratio Ca:P cible 1,5:1, plage acceptable ~1,2–2,5)
 */
object NutritionRequirements {

    /** LOT N2 — tolérance au-delà du CMS estimé avant de juger la ration non ingestible. */
    const val INTAKE_CAPACITY_TOLERANCE = 1.10

    fun estimate(input: RequirementsInput): ZootechResult<NutrientRequirements> {
        if (input.weightKg <= 0.0) return invalidInput()
        if (input.targetDailyGainKg != null && input.targetDailyGainKg < 0.0) return invalidInput()
        if (input.milkYieldKgPerDay != null && input.milkYieldKgPerDay < 0.0) return invalidInput()
        if (input.litterSize != null && input.litterSize < 1) return invalidInput()

        val metabolicWeight = input.weightKg.pow(0.75)
        val maintenanceMe = 0.45 * metabolicWeight
        val litter = (input.litterSize ?: 1).coerceAtLeast(1)

        var energyMe: Double
        var dmiPct: Double
        var proteinGPerMj: Double
        var calciumGPerKgDm: Double

        when (input.physiologicalStatus) {
            PhysiologicalStatus.LACTATING -> {
                val milkKg = input.milkYieldKgPerDay ?: (1.2 * litter)
                energyMe = maintenanceMe + milkKg * 6.5
                dmiPct = 0.04
                proteinGPerMj = 12.0
                calciumGPerKgDm = 5.0
            }
            PhysiologicalStatus.PREGNANT -> {
                if (input.lateGestation) {
                    energyMe = maintenanceMe * (if (litter >= 2) 1.7 else 1.5)
                    dmiPct = 0.028
                    proteinGPerMj = 10.0
                    calciumGPerKgDm = 4.0
                } else {
                    energyMe = maintenanceMe * 1.1
                    dmiPct = 0.025
                    proteinGPerMj = 8.0
                    calciumGPerKgDm = 3.0
                }
            }
            PhysiologicalStatus.GROWING -> {
                val gain = input.targetDailyGainKg ?: 0.20
                energyMe = maintenanceMe + gain * 20.0
                dmiPct = 0.035
                proteinGPerMj = 11.0
                calciumGPerKgDm = 4.0
            }
            PhysiologicalStatus.FATTENING -> {
                val gain = input.targetDailyGainKg ?: 0.25
                energyMe = maintenanceMe + gain * 22.0
                dmiPct = 0.032
                proteinGPerMj = 9.0
                calciumGPerKgDm = 3.5
            }
            PhysiologicalStatus.OPEN, PhysiologicalStatus.DRY, PhysiologicalStatus.RESTING -> {
                energyMe = maintenanceMe
                dmiPct = 0.025
                proteinGPerMj = 7.0
                calciumGPerKgDm = 3.0
            }
        }

        if (input.flushing) {
            energyMe *= 1.15
            dmiPct *= 1.05
        }
        if (input.matingSeasonRam && input.sex == Sex.MALE) {
            energyMe *= 1.20
        }

        val dmiKg = input.weightKg * dmiPct
        val proteinG = energyMe * proteinGPerMj
        val calciumG = dmiKg * calciumGPerKgDm
        val phosphorusG = calciumG / 1.5

        return ZootechResult.Estimated(
            NutrientRequirements(
                dryMatterIntakeKg = dmiKg,
                energyMeMjPerDay = energyMe,
                crudeProteinGPerDay = proteinG,
                calciumGPerDay = calciumG,
                phosphorusGPerDay = phosphorusG,
            ),
            Units.PER_DAY,
        )
    }

    /**
     * Évaluation d'une ration (CALCULATED depuis les aliments saisis) :
     * totaux MS/énergie/PB/Ca/P, coût journalier (null si un prix manque),
     * ratio Ca:P, couvertures énergie/protéines et alertes de déséquilibre.
     * Seuils : énergie déficit < 95 % / excès > 115 % ; protéines déficit < 95 % / excès > 130 % ;
     * Ca:P bas < 1,2 / haut > 2,5 ; minéraux déficitaires < 90 % du besoin.
     * LOT N2 : drapeau DM_INTAKE_EXCEEDED si la MS totale dépasse la capacité
     * d'ingestion estimée × [INTAKE_CAPACITY_TOLERANCE] (ration physiquement non ingestible).
     */
    fun evaluateRation(
        ingredients: List<RationIngredientInput>,
        requirements: NutrientRequirements,
    ): ZootechResult<RationEvaluation> {
        if (ingredients.any {
                it.quantityAsFedKg < 0.0 || it.dryMatterPct !in 0.0..100.0 ||
                    it.energyMeMjPerKgDm < 0.0 || it.crudeProteinPctDm < 0.0
            }
        ) return invalidInput()

        var dm = 0.0; var me = 0.0; var cp = 0.0; var ca = 0.0; var p = 0.0
        var cost = 0.0
        var allPriced = true
        var mineralMissing = false

        ingredients.forEach { ing ->
            val dmKg = ing.quantityAsFedKg * ing.dryMatterPct / 100.0
            dm += dmKg
            me += dmKg * ing.energyMeMjPerKgDm
            cp += dmKg * ing.crudeProteinPctDm / 100.0 * 1000.0
            if (ing.calciumPctDm != null) ca += dmKg * ing.calciumPctDm / 100.0 * 1000.0 else mineralMissing = true
            if (ing.phosphorusPctDm != null) p += dmKg * ing.phosphorusPctDm / 100.0 * 1000.0 else mineralMissing = true
            if (ing.pricePerKgAsFed != null) cost += ing.quantityAsFedKg * ing.pricePerKgAsFed else allPriced = false
        }

        val totals = RationTotals(dm, me, cp, ca, p, if (allPriced) cost else null)
        val caPRatio = if (p > 0.0) ca / p else null
        val energyCoverage = if (requirements.energyMeMjPerDay > 0.0) me / requirements.energyMeMjPerDay * 100.0 else null
        val proteinCoverage = if (requirements.crudeProteinGPerDay > 0.0) cp / requirements.crudeProteinGPerDay * 100.0 else null

        val flags = mutableListOf<RationFlag>()
        if (mineralMissing) flags += RationFlag.MINERAL_DATA_MISSING
        energyCoverage?.let {
            if (it < 95.0) flags += RationFlag.ENERGY_DEFICIT
            if (it > 115.0) flags += RationFlag.ENERGY_EXCESS
        }
        proteinCoverage?.let {
            if (it < 95.0) flags += RationFlag.PROTEIN_DEFICIT
            if (it > 130.0) flags += RationFlag.PROTEIN_EXCESS
        }
        caPRatio?.let {
            if (it < 1.2) flags += RationFlag.CA_P_RATIO_LOW
            if (it > 2.5) flags += RationFlag.CA_P_RATIO_HIGH
        }
        if (requirements.calciumGPerDay > 0.0 && ca < requirements.calciumGPerDay * 0.9) flags += RationFlag.CALCIUM_DEFICIT
        if (requirements.phosphorusGPerDay > 0.0 && p < requirements.phosphorusGPerDay * 0.9) flags += RationFlag.PHOSPHORUS_DEFICIT
        if (requirements.dryMatterIntakeKg > 0.0 && dm > requirements.dryMatterIntakeKg * INTAKE_CAPACITY_TOLERANCE) {
            flags += RationFlag.DM_INTAKE_EXCEEDED
        }

        return ZootechResult.Calculated(
            RationEvaluation(totals, caPRatio, energyCoverage, proteinCoverage, flags),
            Units.PER_DAY,
        )
    }

    /**
     * Prévision saisonnière des besoins = besoin MS/j/tête × effectif × jours.
     * Unité : kg MS (CALCULATED depuis un besoin estimé). Entrées négatives → INVALID_INPUT.
     */
    fun seasonalDryMatterNeedKg(dailyDmPerHeadKg: Double, headCount: Int, days: Int): ZootechResult<Double> {
        if (dailyDmPerHeadKg < 0.0 || headCount < 0 || days < 0) return invalidInput()
        return ZootechResult.Calculated(dailyDmPerHeadKg * headCount * days, Units.KG_DM)
    }

    /**
     * LOT N2 — autonomie d'un stock d'aliment (CALCULATED) :
     * jours restants = quantité en stock / consommation journalière moyenne observée.
     * - entrées non finies ou négatives → INVALID_INPUT ;
     * - consommation nulle → ZERO_DENOMINATOR (pas de prévision inventée :
     *   un stock sans consommation tracée n'a pas d'autonomie mesurable) ;
     * - stock nul avec consommation > 0 → 0 jour (rupture immédiate).
     * La consommation moyenne est fournie par l'appelant (mouvements OUT tracés) ;
     * le moteur reste pur et ne lit aucune base.
     */
    fun stockAutonomyDays(quantityKg: Double, dailyConsumptionKg: Double): ZootechResult<Double> {
        if (!quantityKg.isFinite() || !dailyConsumptionKg.isFinite() ||
            quantityKg < 0.0 || dailyConsumptionKg < 0.0
        ) return invalidInput()
        if (dailyConsumptionKg == 0.0) return zeroDenominator()
        return ZootechResult.Calculated(quantityKg / dailyConsumptionKg, Units.DAYS)
    }
}