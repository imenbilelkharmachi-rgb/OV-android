package com.ovigest.feature.nutrition

import com.ovigest.core.domain.model.FeedCategory
import com.ovigest.core.domain.model.Feedstuff
import com.ovigest.core.zootech.NutrientRequirements
import com.ovigest.core.zootech.NutritionRequirements
import com.ovigest.core.zootech.RationEvaluation
import com.ovigest.core.zootech.RationIngredientInput
import com.ovigest.core.zootech.UndefinedReason
import com.ovigest.core.zootech.valueOrNull
import kotlin.math.abs
import kotlin.math.ceil

/**
 * LOT N3 — formulation de ration AU MOINDRE COÛT (pur, testé JVM, pattern NutritionPlanning).
 *
 * Problème résolu (programme linéaire, variables = kg tel quel / jour / tête) :
 *   minimiser  Σ prix_i × x_i
 *   sous       Énergie ME ≥ besoin, Protéines PB ≥ besoin,
 *              Ca ≥ besoin, P ≥ besoin, Ca:P ∈ [1,2 ; 2,5] (si données minérales complètes),
 *              MS totale ≤ capacité d'ingestion estimée (CMS, PAS la tolérance +10 %),
 *              part fourragère ≥ seuil choisi (garde-fou rumen, désactivable),
 *              0 ≤ x_i ≤ maximum optionnel par aliment.
 *
 * Garanties d'honnêteté (alignées sur core/zootech) :
 * - aliments SANS PRIX exclus du calcul (on ne minimise pas un coût inconnu) — comptés et signalés ;
 * - minéraux non garantis si un aliment candidat manque Ca/P : contraintes minérales désactivées,
 *   signalé dans la proposition (le drapeau MINERAL_DATA_MISSING de l'évaluation le rappelle) ;
 * - solveur simplexe deux phases, règle de Bland (anti-cyclage), borné et déterministe ;
 * - infaisable → AUCUNE ration inventée : diagnostic honnête (fourrage / maximums / aliments) ;
 * - quantités arrondies au GRAMME SUPÉRIEUR (pratique en élevage) ; l'évaluation affichée est
 *   RECALCULÉE depuis ces quantités arrondies via NutritionRequirements.evaluateRation (aucun doublon) ;
 * - résultat INDICATIF : ne remplace pas un avis nutritionnel/vétérinaire (modèle de besoins simplifié).
 *
 * Complémentaire de l'éditeur de ration (saisie manuelle + évaluation) : ici la PROPOSITION
 * chiffrée est calculée, puis enregistrable comme ration normale (saveRation) et distribuable
 * via le lot N2 existant — aucun doublon fonctionnel, aucune écriture directe.
 */

/** Contrainte linéaire : Σ a_j·x_j (LE ≤ | GE ≥) b. */
internal data class LpConstraint(val coefficients: DoubleArray, val relation: LpRelation, val rhs: Double)

internal enum class LpRelation { LE, GE }

/**
 * Solveur simplexe dense, deux phases, règle de Bland — taille bornée (≤ 24 variables).
 * Pur et déterministe : l'ordre des colonnes et des contraintes fixe la solution retournée.
 */
internal object LinearProgramSolver {

    sealed interface Solution {
        data class Optimal(val values: DoubleArray, val objective: Double) : Solution
        data object Infeasible : Solution
        /** Non-convergence numérique ou problème non borné : aucun résultat inventé. */
        data object Failed : Solution
    }

    private const val EPS_REDUCED_COST = 1e-9
    private const val EPS_PIVOT = 1e-9
    private const val EPS_RATIO = 1e-9
    private const val EPS_PHASE1 = 1e-7
    private const val MAX_ITERATIONS = 4000

    /** Minimise c·x sous les contraintes, x ≥ 0. */
    fun minimize(costs: DoubleArray, constraints: List<LpConstraint>): Solution {
        val n = costs.size
        if (costs.any { !it.isFinite() } || constraints.any {
                !it.rhs.isFinite() || it.coefficients.size != n || it.coefficients.any { c -> !c.isFinite() }
            }
        ) return Solution.Failed
        if (n == 0) {
            val feasible = constraints.all {
                if (it.relation == LpRelation.LE) it.rhs >= 0.0 else it.rhs <= 0.0
            }
            return if (feasible) Solution.Optimal(DoubleArray(0), 0.0) else Solution.Infeasible
        }

        // Normalisation : second membre ≥ 0 (× −1 et relation inversée si nécessaire).
        val rows = constraints.map { constraint ->
            if (constraint.rhs < 0.0) {
                LpConstraint(
                    DoubleArray(n) { -constraint.coefficients[it] },
                    if (constraint.relation == LpRelation.LE) LpRelation.GE else LpRelation.LE,
                    -constraint.rhs,
                )
            } else constraint
        }
        val m = rows.size
        val artificialRowIndices = rows.indices.filter { rows[it].relation == LpRelation.GE }
        val artificialCount = artificialRowIndices.size
        val varCount = n + m + artificialCount
        val rhsIndex = varCount
        val tableau = Array(m) { DoubleArray(varCount + 1) }
        val basis = IntArray(m)
        val artificialColumnOfRow = HashMap<Int, Int>()
        artificialRowIndices.forEachIndexed { k, rowIndex -> artificialColumnOfRow[rowIndex] = n + m + k }

        rows.forEachIndexed { i, row ->
            for (j in 0 until n) tableau[i][j] = row.coefficients[j]
            if (row.relation == LpRelation.LE) {
                tableau[i][n + i] = 1.0
                basis[i] = n + i
            } else {
                tableau[i][n + i] = -1.0
                val art = artificialColumnOfRow.getValue(i)
                tableau[i][art] = 1.0
                basis[i] = art
            }
            tableau[i][rhsIndex] = row.rhs
            // Mise à l'échelle de la ligne (équation équivalente) : conditionnement numérique.
            var scale = 1e-12
            for (j in 0..varCount) {
                val a = abs(tableau[i][j])
                if (a > scale) scale = a
            }
            for (j in 0..varCount) tableau[i][j] /= scale
        }

        // ---- Phase 1 : minimiser la somme des artificielles ----
        if (artificialCount > 0) {
            val phase1Cost = DoubleArray(varCount)
            artificialColumnOfRow.values.forEach { phase1Cost[it] = 1.0 }
            if (!simplexLoop(tableau, basis, varCount, phase1Cost)) return Solution.Failed
            var artificialSum = 0.0
            for (i in 0 until m) if (basis[i] >= n + m) artificialSum += tableau[i][rhsIndex]
            if (artificialSum > EPS_PHASE1) return Solution.Infeasible

            // Chasser les artificielles restées en base (dégénérescence) puis retirer les colonnes.
            val artificialColumns = artificialColumnOfRow.values.toSet()
            val redundantRows = mutableListOf<Int>()
            for (i in 0 until m) {
                if (basis[i] !in artificialColumns) continue
                val isBasic = BooleanArray(varCount)
                basis.forEach { isBasic[it] = true }
                var replacement = -1
                for (j in 0 until varCount) {
                    if (j in artificialColumns || isBasic[j]) continue
                    if (abs(tableau[i][j]) > EPS_PIVOT) { replacement = j; break }
                }
                if (replacement >= 0) pivot(tableau, basis, varCount, i, replacement) else redundantRows.add(i)
            }
            val keptRows = (0 until m).filter { it !in redundantRows }
            val keptColumns = (0 until varCount).filter { it !in artificialColumns }
            val newVarCount = keptColumns.size
            val newTableau = Array(keptRows.size) { i ->
                DoubleArray(newVarCount + 1).also { row ->
                    keptColumns.forEachIndexed { j, old -> row[j] = tableau[keptRows[i]][old] }
                    row[newVarCount] = tableau[keptRows[i]][rhsIndex]
                }
            }
            val newBasis = IntArray(keptRows.size) { i -> keptColumns.indexOf(basis[keptRows[i]]) }
            return phase2(costs, n, newTableau, newBasis, newVarCount)
        }
        return phase2(costs, n, tableau, basis, varCount)
    }

    /** Pivot de Gauss-Jordan normalisé ; maintient basis et nettoie le bruit numérique du RHS. */
    private fun pivot(tableau: Array<DoubleArray>, basis: IntArray, varCount: Int, rowIndex: Int, colIndex: Int) {
        val pivotValue = tableau[rowIndex][colIndex]
        for (j in 0..varCount) tableau[rowIndex][j] /= pivotValue
        for (i in tableau.indices) {
            if (i != rowIndex && tableau[i][colIndex] != 0.0) {
                val factor = tableau[i][colIndex]
                for (j in 0..varCount) tableau[i][j] -= factor * tableau[rowIndex][j]
                tableau[i][colIndex] = 0.0
            }
        }
        tableau[rowIndex][colIndex] = 1.0
        basis[rowIndex] = colIndex
        for (i in tableau.indices) if (abs(tableau[i][varCount]) < 1e-12) tableau[i][varCount] = 0.0
    }

    /**
     * Boucle simplexe primale commune aux deux phases : coûts réduits recalculés à chaque
     * itération, entrée = premier indice à coût réduit négatif (Bland), sortie = plus petit
     * ratio puis plus petit indice de base (Bland, anti-cyclage). true = optimal atteint.
     */
    private fun simplexLoop(tableau: Array<DoubleArray>, basis: IntArray, varCount: Int, cost: DoubleArray): Boolean {
        val m = tableau.size
        val rhsIndex = varCount
        var iterations = 0
        while (true) {
            iterations++
            if (iterations > MAX_ITERATIONS) return false
            val isBasic = BooleanArray(varCount)
            basis.forEach { isBasic[it] = true }
            val basicCost = DoubleArray(m) { cost[basis[it]] }
            var entering = -1
            for (j in 0 until varCount) {
                if (isBasic[j]) continue
                var reduced = cost[j]
                for (i in 0 until m) reduced -= basicCost[i] * tableau[i][j]
                if (reduced < -EPS_REDUCED_COST) { entering = j; break }
            }
            if (entering == -1) return true
            var leaving = -1
            var bestRatio = Double.MAX_VALUE
            for (i in 0 until m) {
                if (tableau[i][entering] > EPS_PIVOT) {
                    val ratio = tableau[i][rhsIndex] / tableau[i][entering]
                    if (ratio < bestRatio - EPS_RATIO ||
                        (abs(ratio - bestRatio) <= EPS_RATIO && (leaving == -1 || basis[i] < basis[leaving]))
                    ) {
                        bestRatio = ratio
                        leaving = i
                    }
                }
            }
            if (leaving == -1) return false // non borné (impossible dans notre formulation gardée)
            pivot(tableau, basis, varCount, leaving, entering)
        }
    }

    private fun phase2(
        originalCosts: DoubleArray,
        n: Int,
        tableau: Array<DoubleArray>,
        basis: IntArray,
        varCount: Int,
    ): Solution {
        val cost = DoubleArray(varCount)
        for (j in 0 until n) cost[j] = originalCosts[j]
        if (!simplexLoop(tableau, basis, varCount, cost)) return Solution.Failed
        val values = DoubleArray(n)
        for (i in tableau.indices) if (basis[i] < n) values[basis[i]] = maxOf(0.0, tableau[i][varCount])
        var objective = 0.0
        for (j in 0 until n) objective += originalCosts[j] * values[j]
        return Solution.Optimal(values, objective)
    }
}

/** Ingrédient proposé : kg tel quel / jour / tête (arrondi au gramme supérieur) + coût journalier. */
data class OptimizedIngredient(
    val feedstuffId: String,
    val feedName: String,
    val quantityAsFedKg: Double,
    val costPerDay: Double,
)

/** Proposition CALCULÉE : quantités, évaluation recalculée depuis les quantités arrondies, coût. */
data class RationProposal(
    val ingredients: List<OptimizedIngredient>,
    val requirements: NutrientRequirements,
    val evaluation: RationEvaluation,
    val costPerDay: Double,
    /** false = contraintes Ca/P désactivées (données minérales incomplètes) — affiché comme tel. */
    val mineralsGuaranteed: Boolean,
    /** Part fourragère RÉELLE de la proposition (% MS), null si MS totale nulle. */
    val forageShareActualPercent: Double?,
    /** Aliments inclus par l'éleveur mais exclus du calcul faute de prix. */
    val excludedUnpricedCount: Int,
)

/** Assouplissement qui rendrait le problème faisable (diagnostic, jamais appliqué d'office). */
enum class RelaxationHint { REDUCE_FORAGE_MIN, RAISE_CAPS, RELAX_BOTH, ADD_FEEDS }

sealed interface OptimizerResult {
    data class Success(val proposal: RationProposal) : OptimizerResult
    data class Infeasible(val hint: RelaxationHint) : OptimizerResult
    data class Undefined(val reason: UndefinedReason) : OptimizerResult
}

/** Moteur PUR de formulation — aucune lecture base, aucune écriture, testé JVM. */
internal object RationOptimizer {

    /** Borne de taille : au-delà, les aliments supplémentaires sont ignorés (runtime garanti). */
    const val MAX_CANDIDATE_FEEDS = 24
    const val DEFAULT_FORAGE_MIN_PERCENT = 30.0
    const val FORAGE_MIN_PERCENT_MAX = 90.0
    const val CA_P_RATIO_MIN = 1.2
    const val CA_P_RATIO_MAX = 2.5

    /**
     * Formule la ration la moins chère couvrant [requirements] avec les aliments actifs
     * non exclus. [capsKgPerDay] : maximum kg tel quel / jour / tête par aliment
     * (0 = aliment interdit ; valeur invalide ignorée). [forageMinPercent] : part minimale
     * de MS fourragère (null = désactivée ; bornée 0..90).
     */
    fun formulate(
        feedstuffs: List<Feedstuff>,
        requirements: NutrientRequirements,
        excludedFeedIds: Set<String> = emptySet(),
        capsKgPerDay: Map<String, Double> = emptyMap(),
        forageMinPercent: Double? = DEFAULT_FORAGE_MIN_PERCENT,
    ): OptimizerResult {
        if (!requirements.dryMatterIntakeKg.isFinite() || requirements.dryMatterIntakeKg <= 0.0 ||
            !requirements.energyMeMjPerDay.isFinite() || requirements.energyMeMjPerDay <= 0.0 ||
            !requirements.crudeProteinGPerDay.isFinite() || requirements.crudeProteinGPerDay <= 0.0 ||
            !requirements.calciumGPerDay.isFinite() || requirements.calciumGPerDay < 0.0 ||
            !requirements.phosphorusGPerDay.isFinite() || requirements.phosphorusGPerDay < 0.0
        ) return OptimizerResult.Undefined(UndefinedReason.INVALID_INPUT)

        val included = feedstuffs.filter { it.deletedAt == null && it.id !in excludedFeedIds }
        val unpricedCount = included.count { it.pricePerKgAsFed == null }
        val forageShare = forageMinPercent?.takeIf { it.isFinite() && it > 0.0 }
            ?.coerceAtMost(FORAGE_MIN_PERCENT_MAX)?.div(100.0)
        val candidates = included
            .filter { feed ->
                val price = feed.pricePerKgAsFed
                val cap = capsKgPerDay[feed.id]
                price != null && price.isFinite() && price >= 0.0 &&
                    feed.dryMatterPct.isFinite() && feed.dryMatterPct > 0.0 && feed.dryMatterPct <= 100.0 &&
                    feed.energyMeMjPerKgDm.isFinite() && feed.energyMeMjPerKgDm >= 0.0 &&
                    feed.crudeProteinPctDm.isFinite() && feed.crudeProteinPctDm >= 0.0 &&
                    !(cap != null && cap.isFinite() && cap == 0.0)
            }
            .sortedWith(compareBy({ it.name }, { it.id }))
            .take(MAX_CANDIDATE_FEEDS)
        if (candidates.isEmpty()) return OptimizerResult.Undefined(UndefinedReason.INSUFFICIENT_DATA)

        val n = candidates.size
        val dm = DoubleArray(n) { candidates[it].dryMatterPct / 100.0 }
        val me = DoubleArray(n) { dm[it] * candidates[it].energyMeMjPerKgDm }
        val cp = DoubleArray(n) { dm[it] * candidates[it].crudeProteinPctDm / 100.0 * 1000.0 }
        val mineralsGuaranteed = candidates.all {
            it.calciumPctDm != null && it.calciumPctDm!!.isFinite() && it.calciumPctDm!! >= 0.0 &&
                it.phosphorusPctDm != null && it.phosphorusPctDm!!.isFinite() && it.phosphorusPctDm!! >= 0.0
        }
        val ca = DoubleArray(n) { dm[it] * (candidates[it].calciumPctDm ?: 0.0) / 100.0 * 1000.0 }
        val p = DoubleArray(n) { dm[it] * (candidates[it].phosphorusPctDm ?: 0.0) / 100.0 * 1000.0 }
        val caps = candidates.map { feed ->
            capsKgPerDay[feed.id]?.takeIf { it.isFinite() && it > 0.0 }
        }
        val hasCaps = caps.any { it != null }
        val costs = DoubleArray(n) { candidates[it].pricePerKgAsFed!! }

        fun constraints(forageOn: Boolean, capsOn: Boolean): List<LpConstraint> = buildList {
            add(LpConstraint(me, LpRelation.GE, requirements.energyMeMjPerDay))
            add(LpConstraint(cp, LpRelation.GE, requirements.crudeProteinGPerDay))
            if (mineralsGuaranteed) {
                add(LpConstraint(ca, LpRelation.GE, requirements.calciumGPerDay))
                add(LpConstraint(p, LpRelation.GE, requirements.phosphorusGPerDay))
                add(LpConstraint(DoubleArray(n) { ca[it] - CA_P_RATIO_MAX * p[it] }, LpRelation.LE, 0.0))
                add(LpConstraint(DoubleArray(n) { ca[it] - CA_P_RATIO_MIN * p[it] }, LpRelation.GE, 0.0))
            }
            add(LpConstraint(dm, LpRelation.LE, requirements.dryMatterIntakeKg))
            if (forageOn && forageShare != null) {
                add(
                    LpConstraint(
                        DoubleArray(n) {
                            dm[it] * (if (candidates[it].category == FeedCategory.FORAGE) 1.0 - forageShare else -forageShare)
                        },
                        LpRelation.GE, 0.0,
                    )
                )
            }
            if (capsOn) {
                caps.forEachIndexed { index, cap ->
                    if (cap != null) {
                        add(LpConstraint(DoubleArray(n) { if (it == index) 1.0 else 0.0 }, LpRelation.LE, cap))
                    }
                }
            }
        }

        fun solve(forageOn: Boolean, capsOn: Boolean): LinearProgramSolver.Solution =
            LinearProgramSolver.minimize(costs, constraints(forageOn, capsOn))

        return when (val solution = solve(forageOn = true, capsOn = true)) {
            is LinearProgramSolver.Solution.Optimal ->
                buildProposal(candidates, solution.values, requirements, mineralsGuaranteed, unpricedCount)
            is LinearProgramSolver.Solution.Infeasible -> {
                // Diagnostic : quel assouplissement rendrait le problème faisable ?
                val hint = when {
                    forageShare != null && solve(forageOn = false, capsOn = true) is LinearProgramSolver.Solution.Optimal ->
                        RelaxationHint.REDUCE_FORAGE_MIN
                    hasCaps && solve(forageOn = true, capsOn = false) is LinearProgramSolver.Solution.Optimal ->
                        RelaxationHint.RAISE_CAPS
                    (forageShare != null || hasCaps) &&
                        solve(forageOn = false, capsOn = false) is LinearProgramSolver.Solution.Optimal ->
                        RelaxationHint.RELAX_BOTH
                    else -> RelaxationHint.ADD_FEEDS
                }
                OptimizerResult.Infeasible(hint)
            }
            is LinearProgramSolver.Solution.Failed ->
                OptimizerResult.Undefined(UndefinedReason.INSUFFICIENT_DATA)
        }
    }

    /** Arrondi au gramme supérieur, évaluation RECALCULÉE (evaluateRation), coût réel arrondi. */
    private fun buildProposal(
        candidates: List<Feedstuff>,
        values: DoubleArray,
        requirements: NutrientRequirements,
        mineralsGuaranteed: Boolean,
        unpricedCount: Int,
    ): OptimizerResult {
        val rounded = values.map { raw ->
            val grams = ceil(raw * 1000.0 - 1e-6)
            if (grams < 1.0) 0.0 else grams / 1000.0
        }
        val inputs = candidates.indices
            .filter { rounded[it] > 0.0 }
            .map { i ->
                val feed = candidates[i]
                RationIngredientInput(
                    name = feed.name,
                    quantityAsFedKg = rounded[i],
                    dryMatterPct = feed.dryMatterPct,
                    energyMeMjPerKgDm = feed.energyMeMjPerKgDm,
                    crudeProteinPctDm = feed.crudeProteinPctDm,
                    calciumPctDm = feed.calciumPctDm,
                    phosphorusPctDm = feed.phosphorusPctDm,
                    pricePerKgAsFed = feed.pricePerKgAsFed,
                )
            }
        if (inputs.isEmpty()) return OptimizerResult.Undefined(UndefinedReason.INSUFFICIENT_DATA)
        val evaluation = NutritionRequirements.evaluateRation(inputs, requirements).valueOrNull()
            ?: return OptimizerResult.Undefined(UndefinedReason.INVALID_INPUT)
        val ingredients = candidates.indices
            .filter { rounded[it] > 0.0 }
            .map { i ->
                OptimizedIngredient(
                    feedstuffId = candidates[i].id,
                    feedName = candidates[i].name,
                    quantityAsFedKg = rounded[i],
                    costPerDay = rounded[i] * candidates[i].pricePerKgAsFed!!,
                )
            }
            .sortedWith(compareByDescending<OptimizedIngredient> { it.quantityAsFedKg }.thenBy { it.feedName })
        val totalDm = evaluation.totals.dryMatterKg
        val forageDm = candidates.indices
            .filter { rounded[it] > 0.0 && candidates[it].category == FeedCategory.FORAGE }
            .sumOf { rounded[it] * candidates[it].dryMatterPct / 100.0 }
        return OptimizerResult.Success(
            RationProposal(
                ingredients = ingredients,
                requirements = requirements,
                evaluation = evaluation,
                costPerDay = ingredients.sumOf { it.costPerDay },
                mineralsGuaranteed = mineralsGuaranteed,
                forageShareActualPercent = if (totalDm > 0.0) forageDm / totalDm * 100.0 else null,
                excludedUnpricedCount = unpricedCount,
            )
        )
    }
}