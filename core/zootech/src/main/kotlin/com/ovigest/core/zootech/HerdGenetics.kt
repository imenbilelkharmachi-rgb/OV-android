package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.Sex

/** Classement d'un bélier candidat pour une brebis donnée (évaluation complète du couple). */
data class SireRanking(val sireId: String, val assessment: MatingRiskAssessment)

/** Animal vivant et son coefficient de consanguinité (fraction de Wright). */
data class InbredAnimal(val animalId: String, val coefficient: Double)

/** Usage génétique d'un bélier : descendants vivants et part dans la descendance connue. */
data class SireUsage(val sireId: String, val offspringCount: Int, val share: Double)

/**
 * Synthèse génétique du troupeau (LOT GÉNÉTIQUE 2).
 *
 * @param coefficients F de Wright de CHAQUE animal vivant présent dans le pedigree
 *   (vide si la généalogie est cyclique — jamais d'exception).
 * @param meanInbreeding / maxInbreeding null si aucun coefficient calculable.
 * @param elevatedCount animaux vivants avec F ≥ 6,25 % ; [highCount] F STRICTEMENT > 12,5 %
 *   (mêmes bornes que [GeneticsMetrics.assessMatingRisk]).
 * @param knownSireShare / knownDamShare part des vivants dont le père / la mère est renseigné
 *   ET présent dans la lignée (null si troupeau vide).
 * @param completenessByGeneration complétude moyenne par génération (1 = parents, 2 =
 *   grands-parents, 3 = arrière-grands-parents) : slots connus / 2^g, moyenne sur les vivants.
 * @param founderCount fondateurs de la lignée (animaux sans parents connus, y compris
 *   parents référencés absents et ancêtres supprimés logiquement).
 * @param effectiveFounders nombre effectif de fondateurs (Boichard) fe = 1 / Σ q², calculé
 *   sur les contributions NORMALISÉES à la fraction de génome connue (pedigree incomplet :
 *   fe conditionnel aux ancêtres renseignés, 1 ≤ fe ≤ fondateurs contributeurs). Mesure la
 *   LARGEUR de la base génétique (null si vide ou cyclique).
 * @param topInbred les 10 animaux vivants les plus consanguins (F > 0, décroissant).
 * @param sireUsage les 10 béliers les plus utilisés parmi les pères des vivants.
 * @param pedigreeCyclic true si la généalogie contient un cycle (coefficients indisponibles).
 */
data class HerdGeneticsSummary(
    val aliveCount: Int,
    val coefficients: Map<String, Double>,
    val meanInbreeding: Double?,
    val maxInbreeding: Double?,
    val elevatedCount: Int,
    val highCount: Int,
    val knownSireShare: Double?,
    val knownDamShare: Double?,
    val completenessByGeneration: List<Double>,
    val founderCount: Int,
    val effectiveFounders: Double?,
    val topInbred: List<InbredAnimal>,
    val sireUsage: List<SireUsage>,
    val pedigreeCyclic: Boolean,
)

/** Affectation proposée d'un bélier à une brebis (plan de lutte). */
data class MatingPlanEntry(
    val eweId: String,
    val sireId: String,
    val offspringInbreeding: Double?,
    val level: RiskLevel,
)

/**
 * Plan de lutte glouton : chaque brebis reçoit le bélier compatible le MOINS apparenté
 * (consanguinité attendue du produit minimale), sous contrainte optionnelle de capacité
 * par bélier. Heuristique déterministe (paires triées par F croissant, puis identifiants) :
 * excellente en pratique, sans prétention d'optimum global type hongrois.
 * Les couples à pedigree inconnu ne sont affectés qu'en dernier recours (niveau UNKNOWN).
 */
data class MatingPlan(
    val entries: List<MatingPlanEntry>,
    val unassignedEweIds: List<String>,
    val averageOffspringInbreeding: Double?,
    val moderateCount: Int,
    val highCount: Int,
    val unknownCount: Int,
    val ramLoads: List<Pair<String, Int>>,
)

/** Anomalie d'intégrité de la généalogie (diagnostic en lecture seule, jamais bloquant). */
enum class PedigreeIssueKind { CYCLE, SELF_PARENT, UNKNOWN_PARENT, SEX_MISMATCH, PARENT_NOT_OLDER }

/**
 * Anomalie localisée : [animalId] = fiche à corriger, [parentId] = parent fautif si applicable.
 * Ces anomalies proviennent typiquement de données importées ou synchronisées : les gardes
 * locales à la saisie (FlockRepository) ne couvrent pas tous les historiques distants.
 */
data class PedigreeIssue(val kind: PedigreeIssueKind, val animalId: String, val parentId: String? = null)

/**
 * Génétique de troupeau (LOT GÉNÉTIQUE 2) — fonctions PURES, testées, sans exception
 * traversante, réutilisant le solveur tabulaire de [GeneticsMetrics] (aucune duplication
 * de la méthode de Wright ni des règles de risque).
 *
 * Complexité : un seul tri topologique O(N) par appel, kinship mémoïsé ; le classement
 * de B béliers pour une brebis coûte O(B × A) (A = taille du pedigree) et le plan
 * E brebis × B béliers O(E × B × A) au pire — borné et exécuté hors thread principal
 * par le ViewModel (mapLatest + Dispatchers.Default, annulable).
 */
object HerdGenetics {

    /** Mêmes bornes par défaut que [GeneticsMetrics.assessMatingRisk] (6,25 % / 12,5 %). */
    const val MODERATE_THRESHOLD: Double = 0.0625
    const val HIGH_THRESHOLD: Double = 0.125

    // ==================== Synthèse du troupeau ====================

    fun herdSummary(
        pedigree: Map<String, PedigreeAnimal>,
        aliveIds: Set<String>,
        generations: Int = 3,
    ): HerdGeneticsSummary {
        val solver = GeneticsMetrics.solverOrNull(pedigree)
        val alive = aliveIds.filter { it in pedigree }
        val coefficients: Map<String, Double> =
            if (solver == null) emptyMap() else alive.associateWith { solver.inbreeding(it) }
        val values = coefficients.values
        val mean = values.takeIf { it.isNotEmpty() }?.average()
        val max = values.maxOrNull()
        val elevated = values.count { it >= MODERATE_THRESHOLD }
        val high = values.count { it > HIGH_THRESHOLD }

        val knownSire = alive.count { id -> pedigree[id]?.sireId?.let { it in pedigree } == true }
        val knownDam = alive.count { id -> pedigree[id]?.damId?.let { it in pedigree } == true }
        val sireShare = if (alive.isEmpty()) null else knownSire.toDouble() / alive.size
        val damShare = if (alive.isEmpty()) null else knownDam.toDouble() / alive.size

        val completeness = if (alive.isEmpty() || generations <= 0) {
            emptyList()
        } else {
            val perAnimal = alive.map { completenessByGeneration(it, pedigree, generations) }
            (0 until generations).map { g -> perAnimal.map { it[g] }.average() }
        }

        // Fondateurs : nœuds sans parents connus dans l'univers du pedigree (clés + parents référencés).
        val universe = linkedSetOf<String>()
        universe.addAll(pedigree.keys)
        pedigree.values.forEach { node ->
            node.sireId?.let { universe += it }
            node.damId?.let { universe += it }
        }
        val founders = universe.filter { id ->
            val node = pedigree[id]
            node == null || (node.sireId == null && node.damId == null)
        }

        val effectiveFounders = if (solver == null || alive.isEmpty()) {
            null
        } else {
            effectiveFounderCount(solver, alive)
        }

        val topInbred = coefficients.entries
            .filter { it.value > 0.0 }
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(10)
            .map { InbredAnimal(it.key, it.value) }

        val sireCounts = HashMap<String, Int>()
        alive.forEach { id ->
            val sire = pedigree[id]?.sireId
            if (sire != null && sire in pedigree) sireCounts[sire] = (sireCounts[sire] ?: 0) + 1
        }
        val totalKnown = sireCounts.values.sum()
        val usage = sireCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { SireUsage(it.key, it.value, if (totalKnown == 0) 0.0 else it.value.toDouble() / totalKnown) }

        return HerdGeneticsSummary(
            aliveCount = alive.size,
            coefficients = coefficients,
            meanInbreeding = mean,
            maxInbreeding = max,
            elevatedCount = elevated,
            highCount = high,
            knownSireShare = sireShare,
            knownDamShare = damShare,
            completenessByGeneration = completeness,
            founderCount = founders.size,
            effectiveFounders = effectiveFounders,
            topInbred = topInbred,
            sireUsage = usage,
            pedigreeCyclic = solver == null,
        )
    }

    /**
     * Contributions génétiques des fondateurs à la population de référence, puis
     * fe = 1 / Σ q² (Boichard 1997). Propagation en ordre topologique :
     * vecteur(x) = ½ vecteur(père) + ½ vecteur(mère) ; fondateur → {lui-même: 1}.
     * Normalisation à la fraction de génome CONNUE : Σ q = 1 même si le pedigree
     * est incomplet, donc 1 ≤ fe ≤ nombre de fondateurs contributeurs.
     */
    private fun effectiveFounderCount(
        solver: GeneticsMetrics.PedigreeSolver,
        reference: List<String>,
    ): Double? {
        val contributions = HashMap<String, Map<String, Double>>()
        for (id in solver.order()) {
            val node = solver.node(id)
            if (node.sireId == null && node.damId == null) {
                contributions[id] = mapOf(id to 1.0)
            } else {
                val acc = HashMap<String, Double>()
                listOfNotNull(node.sireId, node.damId).forEach { parent ->
                    contributions[parent]?.forEach { (founder, part) ->
                        acc[founder] = (acc[founder] ?: 0.0) + part / 2.0
                    }
                }
                contributions[id] = acc
            }
        }
        val totals = HashMap<String, Double>()
        reference.forEach { id ->
            contributions[id]?.forEach { (founder, part) ->
                totals[founder] = (totals[founder] ?: 0.0) + part
            }
        }
        val totalKnown = totals.values.sum()
        if (totalKnown <= 0.0) return null
        val sumSquares = totals.values.sumOf { part ->
            val q = part / totalKnown
            q * q
        }
        return if (sumSquares <= 0.0) null else 1.0 / sumSquares
    }

    // ==================== Complétude par génération ====================

    /**
     * Complétude du pedigree d'un animal : pour chaque génération g (1..[generations]),
     * fraction des 2^g slots d'ancêtres renseignés ET présents dans la lignée.
     * L'implexe (ancêtre répété) est compté dans CHAQUE slot où il apparaît ; un cycle
     * stoppe l'expansion de la branche (jamais de récursion infinie). Liste vide si
     * l'animal est absent du pedigree ou si [generations] ≤ 0.
     */
    fun completenessByGeneration(
        animalId: String,
        pedigree: Map<String, PedigreeAnimal>,
        generations: Int = 3,
    ): List<Double> {
        if (animalId !in pedigree || generations <= 0) return emptyList()
        val known = IntArray(generations)
        fun walk(id: String?, depth: Int, path: Set<String>) {
            if (depth > generations) return
            if (id == null || id !in pedigree) return
            known[depth - 1] += 1
            if (id in path) return
            val node = pedigree.getValue(id)
            val nextPath = path + id
            walk(node.sireId, depth + 1, nextPath)
            walk(node.damId, depth + 1, nextPath)
        }
        val root = pedigree.getValue(animalId)
        walk(root.sireId, 1, setOf(animalId))
        walk(root.damId, 1, setOf(animalId))
        return (1..generations).map { g -> known[g - 1].toDouble() / (1 shl g) }
    }

    // ==================== Classement de béliers pour une brebis ====================

    /**
     * Classe tous les béliers candidats pour [damId] par consanguinité attendue du produit
     * CROISSANTE (inconnus en fin). Chaque évaluation est STRICTEMENT identique à
     * [GeneticsMetrics.assessMatingRisk] (mêmes raisons, mêmes seuils) mais calculée avec
     * UN SEUL solveur pour tout le classement. Le bélier égal à la brebis est ignoré.
     */
    fun rankSires(
        damId: String,
        sireIds: List<String>,
        pedigree: Map<String, PedigreeAnimal>,
        moderateThreshold: Double = MODERATE_THRESHOLD,
        highThreshold: Double = HIGH_THRESHOLD,
    ): List<SireRanking> {
        val candidates = sireIds.distinct().filter { it != damId }
        if (candidates.isEmpty()) return emptyList()
        val knownDam = damId in pedigree
        val solver = if (knownDam) GeneticsMetrics.solverOrNull(pedigree) else null
        val rankings = candidates.map { sireId ->
            val known = knownDam && sireId in pedigree
            val relationship = GeneticsMetrics.directRelationshipReasons(sireId, damId, pedigree)
            val coefficient = if (known) solver?.kinship(sireId, damId) else null
            val reasons = mutableListOf<RiskReason>()
            if (!known) reasons += RiskReason.UNKNOWN_PEDIGREE
            reasons += relationship
            if (coefficient != null && coefficient >= moderateThreshold) reasons += RiskReason.ELEVATED_INBREEDING
            val level = GeneticsMetrics.riskLevelFor(known, coefficient, relationship, moderateThreshold, highThreshold)
            val common = if (known) GeneticsMetrics.commonAncestors(sireId, damId, pedigree) else emptySet()
            SireRanking(sireId, MatingRiskAssessment(coefficient, level, reasons, common))
        }
        return rankings.sortedWith(
            compareBy({ it.assessment.offspringInbreedingCoefficient ?: Double.MAX_VALUE }, { it.sireId }),
        )
    }

    // ==================== Plan de lutte ====================

    /**
     * Affectation gloutonne déterministe : toutes les paires (brebis × béliers) sont triées
     * par consanguinité attendue croissante (inconnues en dernier), puis affectées si la
     * brebis est libre et le bélier sous sa capacité. [capacityPerRam] null ou < 1 = illimité.
     * Sans capacité, chaque brebis reçoit simplement son meilleur bélier. Les listes vides
     * produisent un plan vide (toutes brebis non affectées), jamais d'exception.
     */
    fun matingPlan(
        eweIds: List<String>,
        sireIds: List<String>,
        pedigree: Map<String, PedigreeAnimal>,
        capacityPerRam: Int? = null,
        moderateThreshold: Double = MODERATE_THRESHOLD,
        highThreshold: Double = HIGH_THRESHOLD,
    ): MatingPlan {
        val ewes = eweIds.distinct()
        val rams = sireIds.distinct()
        if (ewes.isEmpty() || rams.isEmpty()) {
            return MatingPlan(emptyList(), ewes, null, 0, 0, 0, emptyList())
        }
        val solver = GeneticsMetrics.solverOrNull(pedigree)
        val capacity = capacityPerRam?.takeIf { it >= 1 }

        data class Pairing(val eweId: String, val sireId: String, val coefficient: Double?, val level: RiskLevel)

        val pairings = ArrayList<Pairing>(ewes.size * rams.size)
        for (ewe in ewes) {
            for (ram in rams) {
                if (ram == ewe) continue
                val known = ewe in pedigree && ram in pedigree
                val coefficient = if (known) solver?.kinship(ram, ewe) else null
                val relationship = GeneticsMetrics.directRelationshipReasons(ram, ewe, pedigree)
                val level = GeneticsMetrics.riskLevelFor(known, coefficient, relationship, moderateThreshold, highThreshold)
                pairings += Pairing(ewe, ram, coefficient, level)
            }
        }
        val sorted = pairings.sortedWith(
            compareBy({ it.coefficient ?: Double.MAX_VALUE }, { it.eweId }, { it.sireId }),
        )
        val assigned = HashMap<String, Pairing>()
        val loads = HashMap<String, Int>()
        for (pairing in sorted) {
            if (pairing.eweId in assigned) continue
            if (capacity != null && (loads[pairing.sireId] ?: 0) >= capacity) continue
            assigned[pairing.eweId] = pairing
            loads[pairing.sireId] = (loads[pairing.sireId] ?: 0) + 1
        }
        val entries = ewes.mapNotNull { ewe ->
            assigned[ewe]?.let { MatingPlanEntry(it.eweId, it.sireId, it.coefficient, it.level) }
        }
        val unassigned = ewes.filter { it !in assigned }
        val knownValues = entries.mapNotNull { it.offspringInbreeding }
        return MatingPlan(
            entries = entries,
            unassignedEweIds = unassigned,
            averageOffspringInbreeding = knownValues.takeIf { it.isNotEmpty() }?.average(),
            moderateCount = entries.count { it.level == RiskLevel.MODERATE },
            highCount = entries.count { it.level == RiskLevel.HIGH },
            unknownCount = entries.count { it.level == RiskLevel.UNKNOWN },
            ramLoads = loads.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key to it.value },
        )
    }

    // ==================== Audit d'intégrité ====================

    /**
     * Diagnostic en lecture seule de la généalogie (données importées / synchronisées) :
     * - CYCLE : animal ancêtre de lui-même (solveur indisponible → coefficients masqués) ;
     * - SELF_PARENT : animal déclaré comme son propre père ou sa propre mère ;
     * - UNKNOWN_PARENT : parent référencé absent de la lignée ;
     * - SEX_MISMATCH : père de sexe FEMALE ou mère de sexe MALE (UNKNOWN toléré) ;
     * - PARENT_NOT_OLDER : parent né le même jour ou après son descendant.
     * [animals] fournit les métadonnées (sexe, date de naissance) des fiches actives ;
     * les ancêtres supprimés logiquement restent dans [pedigree] mais sans métadonnées
     * (checks sexe/âge ignorés pour eux). Résultat trié, déterministe, jamais bloquant.
     */
    fun audit(pedigree: Map<String, PedigreeAnimal>, animals: List<Animal>): List<PedigreeIssue> {
        val issues = mutableListOf<PedigreeIssue>()
        val meta = animals.associateBy { it.id }
        val cycleMembers = findCycleMembers(pedigree)
        for (id in pedigree.keys.sorted()) {
            val node = pedigree.getValue(id)
            if (id in cycleMembers) issues += PedigreeIssue(PedigreeIssueKind.CYCLE, id)
            if (node.sireId == id || node.damId == id) issues += PedigreeIssue(PedigreeIssueKind.SELF_PARENT, id)
            val childBirth = meta[id]?.birthDate
            listOfNotNull(node.sireId, node.damId).distinct().forEach { parentId ->
                if (parentId !in pedigree) {
                    issues += PedigreeIssue(PedigreeIssueKind.UNKNOWN_PARENT, id, parentId)
                }
                if (parentId != id) {
                    val parentMeta = meta[parentId]
                    // Sexe INCOHÉRENT pour le rôle : un père ne peut être FEMALE, une mère MALE.
                    val wrongSex = if (parentId == node.sireId) Sex.FEMALE else Sex.MALE
                    if (parentMeta != null && parentMeta.sex == wrongSex) {
                        issues += PedigreeIssue(PedigreeIssueKind.SEX_MISMATCH, id, parentId)
                    }
                    val parentBirth = parentMeta?.birthDate
                    if (childBirth != null && parentBirth != null && !parentBirth.isBefore(childBirth)) {
                        issues += PedigreeIssue(PedigreeIssueKind.PARENT_NOT_OLDER, id, parentId)
                    }
                }
            }
        }
        return issues.sortedWith(compareBy({ it.kind.ordinal }, { it.animalId }, { it.parentId ?: "" }))
    }

    /** Membres de cycles par DFS itératif à trois couleurs (blanc/gris/noir), sans récursion ni exception. */
    private fun findCycleMembers(pedigree: Map<String, PedigreeAnimal>): Set<String> {
        val color = HashMap<String, Int>()
        val members = mutableSetOf<String>()
        fun parentsOf(id: String): Iterator<String> {
            val node = pedigree[id] ?: return emptyList<String>().iterator()
            return listOfNotNull(node.sireId, node.damId).iterator()
        }
        for (root in pedigree.keys) {
            if (color[root] == 2) continue
            val path = ArrayList<String>()
            val stack = ArrayDeque<Pair<String, Iterator<String>>>()
            color[root] = 1
            path += root
            stack.addLast(root to parentsOf(root))
            while (stack.isNotEmpty()) {
                val (node, iterator) = stack.last()
                if (iterator.hasNext()) {
                    val next = iterator.next()
                    when (color[next] ?: 0) {
                        1 -> {
                            val index = path.indexOf(next)
                            if (index >= 0) for (i in index until path.size) members += path[i]
                        }
                        0 -> {
                            color[next] = 1
                            path += next
                            stack.addLast(next to parentsOf(next))
                        }
                        else -> Unit
                    }
                } else {
                    color[node] = 2
                    path.removeAt(path.size - 1)
                    stack.removeLast()
                }
            }
        }
        return members
    }

    // ==================== Périmètre du plan de lutte ====================

    /**
     * Brebis éligibles au plan : actives, vivantes, femelles, du lot demandé (null = toutes),
     * gestantes exclues si [excludePregnant]. Tri par code interne (affichage stable).
     * Les garde-fous physiologiques fins (âge, doublons de cycle…) restent du ressort du
     * module Reproduction lors de la saisie de la saillie — aucune duplication ici.
     */
    fun eweScope(animals: List<Animal>, lotId: String?, excludePregnant: Boolean): List<Animal> =
        animals.filter { animal ->
            animal.deletedAt == null &&
                animal.lifeStatus == LifeStatus.ALIVE &&
                animal.sex == Sex.FEMALE &&
                (lotId == null || animal.lotId == lotId) &&
                (!excludePregnant || animal.physiologicalStatus != PhysiologicalStatus.PREGNANT)
        }.sortedBy { it.internalCode }
}