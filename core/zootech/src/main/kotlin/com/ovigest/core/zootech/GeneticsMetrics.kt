package com.ovigest.core.zootech

/** Nœud de pedigree : père/mère null = animal de base (fondateur supposé non apparenté). */
data class PedigreeAnimal(val id: String, val sireId: String?, val damId: String?)

enum class RiskLevel { LOW, MODERATE, HIGH, UNKNOWN }

enum class RiskReason {
    PARENT_OFFSPRING, FULL_SIBS, HALF_SIBS, ELEVATED_INBREEDING, UNKNOWN_PEDIGREE,
}

/**
 * Évaluation d'un accouplement.
 * @param offspringInbreedingCoefficient consanguinité attendue du produit (= kinship père/mère),
 *   null si le pedigree est incomplet (un des deux animaux absent) ou cyclique.
 * @param commonAncestors ancêtres communs expliquant le risque.
 */
data class MatingRiskAssessment(
    val offspringInbreedingCoefficient: Double?,
    val level: RiskLevel,
    val reasons: List<RiskReason>,
    val commonAncestors: Set<String>,
)

/**
 * Consanguinité (Wright) et détection d'accouplements à risque.
 *
 * Méthode tabulaire :
 * - F(x) = kinship(père(x), mère(x)) ; 0 si un parent est inconnu.
 * - kinship(a,a) = (1 + F(a)) / 2
 * - kinship(a,b) = (kinship(a, père(b)) + kinship(a, mère(b))) / 2, où b est le plus "récent"
 *   (ordre topologique parents-avant-descendants). Fondateurs : kinship = 0 entre non-apparentés.
 * Mémoïsation des paires + détection de cycles (pedigree impossible → INVALID_INPUT).
 *
 * Seuils de risque (configurables) :
 * - MODERATE : F ≥ 6,25 % (0.0625) et F ≤ 12,5 % (0.125), ou demi-fratrie.
 * - HIGH : F STRICTEMENT > 12,5 % (0.125), ou parent-descendant / pleins frères-sœurs d'office.
 *   La demi-fratrie (F = 12,5 % exactement) reste donc MODERATE : la borne haute est exclusive.
 * - UNKNOWN : pedigree incomplet (animal absent) ou cyclique → coefficient null,
 *   AUCUNE exception ne traverse cette API.
 *
 * LOT GÉNÉTIQUE 2 — extensions internes SANS changement de comportement :
 * - [solverOrNull] : solveur tabulaire réutilisable par [HerdGenetics] (un seul passage
 *   topologique pour tout un troupeau, au lieu d'un solveur par paire) ;
 * - [directRelationshipReasons] / [riskLevelFor] : factorisation STRICTE de la logique
 *   de relation et de niveau utilisée par [assessMatingRisk], partagée avec le classement
 *   de béliers et le plan de lutte (aucune duplication de règle métier).
 * Les fonctions publiques existantes conservent exactement leurs signatures, leur ordre
 * de raisons et leurs seuils (couvertes par GeneticsMetricsTest, inchangé).
 */
object GeneticsMetrics {

    fun inbreedingCoefficient(animalId: String, pedigree: Map<String, PedigreeAnimal>): ZootechResult<Double> {
        if (animalId !in pedigree) return insufficientData()
        val solver = solverOrNull(pedigree) ?: return invalidInput()
        return ZootechResult.Calculated(solver.inbreeding(animalId), Units.FRACTION)
    }

    fun assessMatingRisk(
        sireId: String,
        damId: String,
        pedigree: Map<String, PedigreeAnimal>,
        moderateThreshold: Double = 0.0625,
        highThreshold: Double = 0.125,
    ): MatingRiskAssessment {
        val reasons = mutableListOf<RiskReason>()
        val known = sireId in pedigree && damId in pedigree
        if (!known) reasons += RiskReason.UNKNOWN_PEDIGREE
        val relationship = directRelationshipReasons(sireId, damId, pedigree)
        reasons += relationship
        // CORRECTIF A : le solveur tabulaire n'accepte que des identifiants présents dans
        // le pedigree (orderIndex.getValue lèverait NoSuchElementException sinon).
        // Pedigree incomplet → coefficient null, niveau UNKNOWN, jamais d'exception.
        val coefficient = if (known) solverOrNull(pedigree)?.kinship(sireId, damId) else null
        if (coefficient != null && coefficient >= moderateThreshold) reasons += RiskReason.ELEVATED_INBREEDING
        // CORRECTIF B : borne haute EXCLUSIVE (>). La demi-fratrie (F = 0.125 exactement)
        // est MODERATE ; HIGH uniquement au-delà du seuil ou relation directe prohibée.
        val level = riskLevelFor(known, coefficient, relationship, moderateThreshold, highThreshold)
        val common = if (known) commonAncestors(sireId, damId, pedigree) else emptySet()
        return MatingRiskAssessment(coefficient, level, reasons, common)
    }

    /** Ancêtres communs (explication pédagogique du risque), hors l'animal lui-même. */
    fun commonAncestors(a: String, b: String, pedigree: Map<String, PedigreeAnimal>): Set<String> {
        fun ancestorsOf(id: String): Set<String> {
            val result = mutableSetOf<String>()
            val stack = ArrayDeque<String>()
            val visited = mutableSetOf<String>()
            stack.addLast(id)
            while (stack.isNotEmpty()) {
                val current = stack.removeLast()
                if (!visited.add(current)) continue
                val node = pedigree[current] ?: continue
                listOfNotNull(node.sireId, node.damId).forEach { parent ->
                    result += parent
                    stack.addLast(parent)
                }
            }
            return result
        }
        return ancestorsOf(a) intersect ancestorsOf(b)
    }

    /** Solveur réutilisable, ou null si le pedigree est cyclique (jamais d'exception). */
    internal fun solverOrNull(pedigree: Map<String, PedigreeAnimal>): PedigreeSolver? = try {
        PedigreeSolver(pedigree)
    } catch (_: CycleException) {
        null
    }

    /**
     * Relations directes prohibées ou à risque entre les deux parents candidats,
     * dans l'ordre canonique PARENT_OFFSPRING, FULL_SIBS, HALF_SIBS.
     * Extrait à l'identique de [assessMatingRisk] pour être partagé sans duplication.
     */
    internal fun directRelationshipReasons(
        sireId: String,
        damId: String,
        pedigree: Map<String, PedigreeAnimal>,
    ): List<RiskReason> {
        val sire = pedigree[sireId]
        val dam = pedigree[damId]
        val parentOffspring =
            sire?.sireId == damId || sire?.damId == damId || dam?.sireId == sireId || dam?.damId == sireId
        val fullSibs = sire != null && dam != null &&
            sire.sireId != null && sire.sireId == dam.sireId &&
            sire.damId != null && sire.damId == dam.damId
        val sharedSire = sire?.sireId != null && sire?.sireId == dam?.sireId
        val sharedDam = sire?.damId != null && sire?.damId == dam?.damId
        val halfSibs = (sharedSire xor sharedDam)
        val result = mutableListOf<RiskReason>()
        if (parentOffspring) result += RiskReason.PARENT_OFFSPRING
        if (fullSibs) result += RiskReason.FULL_SIBS
        if (halfSibs) result += RiskReason.HALF_SIBS
        return result
    }

    /** Niveau de risque — logique STRICTEMENT identique à celle d'[assessMatingRisk]. */
    internal fun riskLevelFor(
        known: Boolean,
        coefficient: Double?,
        relationship: List<RiskReason>,
        moderateThreshold: Double,
        highThreshold: Double,
    ): RiskLevel = when {
        !known || coefficient == null -> RiskLevel.UNKNOWN
        RiskReason.PARENT_OFFSPRING in relationship ||
            RiskReason.FULL_SIBS in relationship ||
            coefficient > highThreshold -> RiskLevel.HIGH
        RiskReason.HALF_SIBS in relationship || coefficient >= moderateThreshold -> RiskLevel.MODERATE
        else -> RiskLevel.LOW
    }

    internal class CycleException : Exception()

    /**
     * Solveur tabulaire mémoïsé sur un pedigree donné.
     * Interne au module : [HerdGenetics] réutilise le MÊME solveur pour tout un troupeau
     * (coefficients, classement de béliers, plan de lutte) — un seul tri topologique.
     */
    internal class PedigreeSolver(pedigree: Map<String, PedigreeAnimal>) {
        private val nodes: Map<String, PedigreeAnimal>
        private val orderIndex: Map<String, Int>
        private val inbreeding = HashMap<String, Double>()
        private val kinshipMemo = HashMap<Pair<String, String>, Double>()
        private val topoOrder: List<String>

        init {
            val allIds = linkedSetOf<String>()
            pedigree.keys.forEach { allIds += it }
            pedigree.values.forEach { node ->
                node.sireId?.let { allIds += it }
                node.damId?.let { allIds += it }
            }
            nodes = allIds.associateWith { pedigree[it] ?: PedigreeAnimal(it, null, null) }
            val order = mutableListOf<String>()
            val permanent = mutableSetOf<String>()
            val visiting = mutableSetOf<String>()
            fun visit(id: String) {
                if (id in permanent) return
                if (!visiting.add(id)) throw CycleException()
                val node = nodes.getValue(id)
                node.sireId?.let { visit(it) }
                node.damId?.let { visit(it) }
                visiting.remove(id)
                permanent += id
                order += id
            }
            allIds.forEach { visit(it) }
            orderIndex = order.withIndex().associate { (index, id) -> id to index }
            topoOrder = order.toList()
            order.forEach { id ->
                val node = nodes.getValue(id)
                val f = if (node.sireId != null && node.damId != null) kinship(node.sireId, node.damId) else 0.0
                inbreeding[id] = f
            }
        }

        fun inbreeding(id: String): Double = inbreeding.getValue(id)

        /** Ordre topologique parents-avant-descendants (pour la propagation de contributions). */
        fun order(): List<String> = topoOrder

        /** Nœud normalisé (parents absents du pedigree = fondateurs implicites). */
        fun node(id: String): PedigreeAnimal = nodes.getValue(id)

        fun kinship(a: String?, b: String?): Double {
            if (a == null || b == null) return 0.0
            if (a == b) return (1.0 + inbreeding.getValue(a)) / 2.0
            val (earlier, later) = if (orderIndex.getValue(a) < orderIndex.getValue(b)) a to b else b to a
            val key = earlier to later
            kinshipMemo[key]?.let { return it }
            val laterNode = nodes.getValue(later)
            val value = if (laterNode.sireId == null && laterNode.damId == null) {
                0.0
            } else {
                (kinship(earlier, laterNode.sireId) + kinship(earlier, laterNode.damId)) / 2.0
            }
            kinshipMemo[key] = value
            return value
        }
    }
}