package com.ovigest.core.decision

import java.time.LocalDate

/**
 * LOT COPILOT TRANSVERSAL — séquence optimale des actions (pur, JVM, déterministe).
 *
 * Ordonnancement chronologique des recommandations du moteur Décision :
 *  - date de base = échéance réelle, sinon aujourd'hui pour IMMEDIATE / COURT TERME
 *    (même convention que TaskProgramPlanner) ; moyen/long terme sans échéance =
 *    « à planifier » (AUCUNE date inventée) ;
 *  - dépendances DOCUMENTÉES (prérequis zootechniques, sources INRA/Pugh/WOAH/NRC) :
 *    diagnostic de gestation avant préparation d'agnelage estimé, vaccination
 *    pré-agnelage avant agnelage (immunité colostrale), pesée à jour avant vente,
 *    sevrage avant tarissement, prix aliment avant commande chiffrée, commande
 *    avant reformulation de ration ;
 *  - propagation des prérequis : la date effective d'une action ne peut précéder
 *    celle de ses prérequis OUVERTS (une action décalée est marquée « shifted ») ;
 *  - tri topologique (Kahn) + priorité + horizon ; garde anti-cycle (ajout en fin) ;
 *  - durées indicatives : ActionCatalog (catalogue Assistant prioritaire, ESTIMATED) ;
 *  - [overrides] : décisions de l'éleveur (report daté, réalisée, ignorée/exclue) —
 *    la séquence se réactualise à chaque changement de données ou de décision.
 *
 * [trackingKey] : identité STABLE d'une action à travers les analyses (kind + horizon +
 * lot + ensemble d'animaux, SANS date ni libellé) : une décision (valider/reporter/ignorer)
 * survit au glissement des échéances ; un changement d'effectif concerné = situation
 * nouvelle = nouvelle clé (re-déclenchement légitime).
 */
val Recommendation.trackingKey: String
    get() = kind.name + ":" + horizon.name + ":" + (lotId ?: "-") + ":" +
        animalIds.sorted().joinToString(",")

/** Décision de l'éleveur appliquée à la séquence (clé = [trackingKey]). */
data class SequenceOverride(
    val scheduledDate: LocalDate? = null,
    val done: Boolean = false,
    val excluded: Boolean = false,
)

data class SequenceNode(
    val trackingKey: String,
    val recommendation: Recommendation,
    val dueDate: LocalDate?,
    val baseDate: LocalDate?,
    val effectiveDate: LocalDate?,
    val estimatedMinutes: Int,
    val dependsOn: List<String>,
    val waitingOn: List<String>,
    val shifted: Boolean,
    val overdue: Boolean,
    val done: Boolean,
    val postponed: Boolean,
)

data class SequenceDay(
    val date: LocalDate,
    val nodes: List<SequenceNode>,
    val totalMinutes: Int,
)

data class ActionSequence(
    val today: LocalDate,
    val days: List<SequenceDay>,
    val unscheduled: List<SequenceNode>,
    val totalMinutes: Int,
    val priorityKeys: Set<String>,
    val shiftedCount: Int,
)

object SequencePlanner {

    /**
     * Règles de prérequis (prérequis → dépendantes). [animalOverlap] = true : l'arête
     * n'existe que si les effectifs se recoupent (un prérequis SANS effectif est global).
     */
    private data class Rule(val prerequisites: Set<ActionKind>, val dependents: Set<ActionKind>, val animalOverlap: Boolean)

    private val rules = listOf(
        Rule(
            setOf(ActionKind.PREGNANCY_CHECK_DUE, ActionKind.PREGNANCY_CHECK_OVERDUE),
            setOf(ActionKind.KINDLING_ESTIMATED), true,
        ),
        Rule(
            setOf(ActionKind.PRE_LAMBING_VACCINE),
            setOf(ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED), true,
        ),
        Rule(
            setOf(ActionKind.WEIGHING_STALE, ActionKind.DATA_WEIGHING),
            setOf(ActionKind.COMMERCIAL_READY), true,
        ),
        Rule(setOf(ActionKind.WEAN_PLAN, ActionKind.WEAN_OVERDUE), setOf(ActionKind.DRY_OFF_PLAN), true),
        Rule(setOf(ActionKind.DATA_FEED_PRICES), setOf(ActionKind.STOCK_ORDER), false),
        Rule(
            setOf(ActionKind.STOCK_ORDER),
            setOf(ActionKind.RATION_IMBALANCE, ActionKind.RATION_TRANSITION, ActionKind.RATION_COST_SWAP), false,
        ),
    )

    fun plan(report: DecisionReport, overrides: Map<String, SequenceOverride> = emptyMap()): ActionSequence {
        val today = report.today
        val recs = report.recommendations
            .filter { overrides[it.trackingKey]?.excluded != true }
            .distinctBy { it.trackingKey }
        val byKey = recs.associateBy { it.trackingKey }
        val doneKeys = byKey.keys.filter { overrides[it]?.done == true }.toSet()

        fun baseDate(rec: Recommendation): LocalDate? =
            overrides[rec.trackingKey]?.scheduledDate ?: rec.dueDate
                ?: today.takeIf { rec.horizon == DecisionHorizon.IMMEDIATE || rec.horizon == DecisionHorizon.SHORT_TERM }

        // ---- Arêtes de dépendance (uniquement entre nœuds PRÉSENTS) ----
        val prereqs = mutableMapOf<String, MutableSet<String>>()
        for (rule in rules) {
            val ps = recs.filter { it.kind in rule.prerequisites }
            val ds = recs.filter { it.kind in rule.dependents }
            for (d in ds) for (p in ps) {
                if (p.trackingKey == d.trackingKey) continue
                val overlap = !rule.animalOverlap || p.animalIds.isEmpty() ||
                    p.animalIds.any { it in d.animalIds }
                if (overlap) prereqs.getOrPut(d.trackingKey) { mutableSetOf() }.add(p.trackingKey)
            }
        }

        // ---- Tri topologique (Kahn), ordre déterministe ; garde anti-cycle ----
        val indegree = byKey.keys.associateWith { prereqs[it]?.size ?: 0 }.toMutableMap()
        val dependents = mutableMapOf<String, MutableList<String>>()
        prereqs.forEach { (d, ps) -> ps.forEach { p -> dependents.getOrPut(p) { mutableListOf() }.add(d) } }
        val nodeOrder = compareBy<String>(
            { baseDate(byKey.getValue(it)) ?: LocalDate.MAX },
            { byKey.getValue(it).priority.ordinal },
            { byKey.getValue(it).horizon.ordinal },
            { it },
        )
        val ready = java.util.TreeSet<String>(nodeOrder).apply { addAll(indegree.filterValues { it == 0 }.keys) }
        val topo = mutableListOf<String>()
        while (ready.isNotEmpty()) {
            val k = ready.pollFirst()
            topo += k
            dependents[k]?.forEach { d ->
                indegree[d] = (indegree[d] ?: 1) - 1
                if (indegree[d] == 0) ready.add(d)
            }
        }
        // Cycle impossible par construction (règles acycliques) — garde : reste ajouté en fin.
        byKey.keys.filter { it !in topo }.sortedWith(nodeOrder).forEach { topo += it }

        // ---- Propagation des dates effectives (prérequis OUVERTS contraignants) ----
        val effective = mutableMapOf<String, LocalDate?>()
        for (k in topo) {
            val base = baseDate(byKey.getValue(k))
            val constraints = prereqs[k].orEmpty()
                .filter { it !in doneKeys }
                .mapNotNull { effective[it] }
            effective[k] = when {
                base == null -> null
                constraints.isEmpty() -> base
                else -> maxOf(base, constraints.max())
            }
        }

        val nodes = topo.map { k ->
            val rec = byKey.getValue(k)
            val base = baseDate(rec)
            val eff = effective[k]
            val waiting = prereqs[k].orEmpty().filter { it !in doneKeys }.sorted()
            SequenceNode(
                trackingKey = k,
                recommendation = rec,
                dueDate = rec.dueDate,
                baseDate = base,
                effectiveDate = eff,
                estimatedMinutes = ActionCatalog.estimatedMinutesFor(rec.kind),
                dependsOn = prereqs[k].orEmpty().sorted(),
                waitingOn = waiting,
                shifted = base != null && eff != null && eff.isAfter(base),
                overdue = base != null && base.isBefore(today) && k !in doneKeys,
                done = k in doneKeys,
                postponed = overrides[k]?.scheduledDate != null,
            )
        }

        val nodeSort = compareBy<SequenceNode>({ it.recommendation.priority.ordinal }, { it.recommendation.horizon.ordinal }, { it.trackingKey })
        val days = nodes.filter { it.effectiveDate != null }
            .groupBy { it.effectiveDate!! }
            .toSortedMap()
            .map { (date, list) ->
                val sorted = list.sortedWith(nodeSort)
                SequenceDay(date, sorted, sorted.filter { !it.done }.sumOf { it.estimatedMinutes })
            }
        val unscheduled = nodes.filter { it.effectiveDate == null }.sortedWith(nodeSort)
        return ActionSequence(
            today = today,
            days = days,
            unscheduled = unscheduled,
            totalMinutes = nodes.filter { !it.done }.sumOf { it.estimatedMinutes },
            priorityKeys = nodes.filter {
                !it.done && (it.recommendation.priority == DecisionPriority.CRITICAL || it.recommendation.priority == DecisionPriority.HIGH)
            }.map { it.trackingKey }.toSet(),
            shiftedCount = nodes.count { it.shifted },
        )
    }
}