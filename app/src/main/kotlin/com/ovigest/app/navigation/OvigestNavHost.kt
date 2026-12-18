package com.ovigest.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.ovigest.app.ui.MoreScreen
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.feature.advice.AdviceRoute
import com.ovigest.feature.advice.AdviceWikiRoute
import com.ovigest.feature.advice.adviceScreen
import com.ovigest.feature.advice.adviceWikiScreen
import com.ovigest.feature.backup.BackupRoute
import com.ovigest.feature.backup.backupScreen
import com.ovigest.feature.communication.CommunicationRoute
import com.ovigest.feature.communication.ContactDetailRoute
import com.ovigest.feature.communication.ContactEditRoute
import com.ovigest.feature.communication.communicationScreen
import com.ovigest.feature.communication.contactDetailScreen
import com.ovigest.feature.communication.contactEditScreen
import com.ovigest.feature.dashboard.DashboardDomain
import com.ovigest.feature.dashboard.DashboardQuickAction
import com.ovigest.feature.dashboard.DashboardRoute
import com.ovigest.feature.dashboard.dashboardScreen
// LOT DECISION — enregistrement de la destination Décision (ajout strictement additif).
import com.ovigest.feature.decision.DecisionShortcut
import com.ovigest.feature.decision.DecisionShortcutKind
import com.ovigest.feature.decision.DecisionTarget
import com.ovigest.feature.decision.decisionScreen
import com.ovigest.feature.economics.EconomicsRoute
import com.ovigest.feature.economics.economicsScreen
import com.ovigest.feature.flock.AnimalDetailRoute
import com.ovigest.feature.flock.AnimalEditRoute
import com.ovigest.feature.flock.FlockRoute
import com.ovigest.feature.flock.animalDetailScreen
import com.ovigest.feature.flock.animalEditScreen
import com.ovigest.feature.flock.flockScreen
import com.ovigest.feature.genetics.GeneticsRoute
import com.ovigest.feature.genetics.geneticsScreen
import com.ovigest.feature.growth.GrowthEntryRoute
import com.ovigest.feature.growth.GrowthRoute
import com.ovigest.feature.growth.growthScreen
import com.ovigest.feature.health.HealthRoute
import com.ovigest.feature.health.healthScreen
import com.ovigest.feature.infrastructure.InfrastructureRoute
import com.ovigest.feature.infrastructure.infrastructureScreen
import com.ovigest.feature.lambing.LambingDetailRoute
import com.ovigest.feature.lambing.LambingRecordRoute
import com.ovigest.feature.lambing.LambingRoute
import com.ovigest.feature.lambing.lambingDetailScreen
import com.ovigest.feature.lambing.lambingRecordScreen
import com.ovigest.feature.lambing.lambingScreen
import com.ovigest.feature.nutrition.NutritionRoute
import com.ovigest.feature.nutrition.nutritionScreen
import com.ovigest.feature.production.ProductionRoute
import com.ovigest.feature.production.productionScreen
import com.ovigest.feature.reports.ReportPreviewRoute
import com.ovigest.feature.reports.ReportsRoute
import com.ovigest.feature.reports.reportPreviewScreen
import com.ovigest.feature.reports.reportsScreen
import com.ovigest.feature.reproduction.ReproductionRoute
import com.ovigest.feature.reproduction.reproductionScreen
import com.ovigest.feature.resources.ResourcesRoute
import com.ovigest.feature.resources.resourceSaveScreen
import com.ovigest.feature.resources.resourcesScreen
import com.ovigest.feature.screenstreaming.screenStreamingScreen
import com.ovigest.feature.settings.settingsScreen
import com.ovigest.feature.sync.SyncRoute
import com.ovigest.feature.sync.syncScreen
import kotlinx.serialization.Serializable
import com.ovigest.feature.taskassistant.TaskAssistantRoute
import com.ovigest.feature.taskassistant.TaskExecutionRoute
import com.ovigest.feature.taskassistant.TaskPlanEditRoute
import com.ovigest.feature.taskassistant.TaskTemplateEditRoute
import com.ovigest.feature.taskassistant.taskAssistantGraph

/** Route de l'écran « Plus » (accès aux modules secondaires). */
@Serializable
data object MoreRoute

/**
 * Graphe de navigation unique de l'application (single-activity, routes type-safe).
 *
 * CORRECTIF A3/B4 conservé : launchSingleTop sur toutes les navigations intra-module.
 * LOT 3 DASHBOARD — le centre de pilotage navigue vers la fiche animal (anomalies, GMQ,
 * pipeline) et vers le module métier de chaque alerte/agenda (routes type-safe, découplées :
 * le dashboard ne connaît que son propre enum de domaine, l'app fait la correspondance).
 *
 * LOT COMMUNICATION — ajout strictement additif de trois destinations :
 * CommunicationRoute (liste/onglets), ContactEditRoute (création/édition),
 * ContactDetailRoute (fiche interlocuteur). Aucun graphe existant n'est modifié.
 *
 * LOT ASSISTANT — taskAssistantGraph(navController) enregistre les 4 routes du module
 * (agenda, édition plan, édition modèle, exécution) ; le module navigue en interne.
 *
 * LOT INTEROP — onQuickAction / onSearchFlock : raccourcis du centre de pilotage et
 * recherche express, mappés ici vers les routes type-safe (features découplées).
 *
 * LOT RESSOURCES — resourcesScreen / resourceSaveScreen + entrée « Ressources liées »
 * depuis la fiche animal (callback mappé vers ResourcesRoute filtré, features découplées).
 *
 * LOT RESSOURCES+ — resourcesScreen reçoit onOpenOwner : ouverture de la fiche animal
 * depuis la puce d'association d'une ressource/fichier (même route AnimalDetailRoute,
 * launchSingleTop). Les autres types de propriétaire restent affichés en libellé simple.
 *
 * CENTRE DE RAPPORTS — reportsScreen reçoit onOpenReport (aperçu PDF intégré) ;
 * reportPreviewScreen est enregistré avec retour arrière. Le deep link ovigest://reports
 * et les raccourcis existants restent inchangés.
 *
 * LOT CHEPTEL+ — animalDetailScreen reçoit onOpenAnimal : ouverture de la fiche d'un
 * descendant depuis l'onglet Généalogie (même route AnimalDetailRoute, launchSingleTop).
 *
 * LOT L5 AGNELAGE — lambingScreen reçoit onOpenAnimal : ouverture de la fiche animal
 * depuis l'onglet Brebis (performance maternelle), même route AnimalDetailRoute.
 *
 * LOT DECISION — decisionScreen enregistré : accès direct aux fiches animaux et aux
 * modules métier via l'enum découplé DecisionTarget (même pattern que DashboardDomain).
 *
 * LOT DECISION RACCOURCIS — onShortcut mappe les cibles typées du module Décision vers
 * les écrans EXISTANTS : fiche/édition animal préremplie, entrée Croissance paramétrée
 * (onglet + animal + dialogue de pesée), saisie d'agnelage, plan de tâche prérempli par
 * clé catalogue, modules métier. Aucune route existante modifiée, aucun écran dupliqué.
 *
 * LOT COPILOT TRANSVERSAL — les deux cartographies typées ci-dessous passent en
 * visibilité `internal` pour être RÉUTILISÉES par la coquille (popup du copilote dans
 * OvigestApp) : aucune duplication de mapping ; branche additive TASK_EXECUTION →
 * exécution directe d'une occurrence créée par validation d'une recommandation.
 */
@Composable
fun OvigestNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = DashboardRoute,
        modifier = modifier,
    ) {
        // ── Centre de pilotage ────────────────────────────────────────────────────
        dashboardScreen(
            onAddAnimal = {
                navController.navigate(AnimalEditRoute()) { launchSingleTop = true }
            },
            onOpenFlock = {
                navController.navigate(FlockRoute()) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onOpenAnimal = { animalId ->
                navController.navigate(AnimalDetailRoute(animalId)) { launchSingleTop = true }
            },
            onOpenDomain = { domain ->
                domain.toRouteOrNull()?.let { route ->
                    navController.navigate(route) { launchSingleTop = true }
                }
            },
            // LOT INTEROP — raccourcis du centre de pilotage (enum découplé → routes).
            onQuickAction = { action ->
                val route: Any = when (action) {
                    DashboardQuickAction.ADD_ANIMAL -> AnimalEditRoute()
                    DashboardQuickAction.TASKS -> TaskAssistantRoute
                    DashboardQuickAction.REPORTS -> ReportsRoute
                    DashboardQuickAction.COMMUNICATION -> CommunicationRoute()
                    DashboardQuickAction.BACKUP -> BackupRoute
                    DashboardQuickAction.SYNC -> SyncRoute
                }
                navController.navigate(route) { launchSingleTop = true }
            },
            onSearchFlock = { query ->
                navController.navigate(FlockRoute(search = query)) { launchSingleTop = true }
            },
        )

        // ── Cheptel : liste, fiche, édition ───────────────────────────────────────
        flockScreen(
            onAnimalClick = { animalId ->
                navController.navigate(AnimalDetailRoute(animalId)) { launchSingleTop = true }
            },
            onAddAnimal = {
                navController.navigate(AnimalEditRoute()) { launchSingleTop = true }
            },
        )
        animalDetailScreen(
            onEdit = { animalId ->
                navController.navigate(AnimalEditRoute(animalId)) { launchSingleTop = true }
            },
            onBack = { navController.popBackStack() },
            onOpenResources = { animalId ->
                navController.navigate(ResourcesRoute(ownerType = EntityTypes.ANIMAL, ownerId = animalId)) { launchSingleTop = true }
            },
            onOpenAnimal = { animalId ->
                navController.navigate(AnimalDetailRoute(animalId)) { launchSingleTop = true }
            },
        )
        animalEditScreen(onDone = { navController.popBackStack() })

        // ── Modules métier autonomes (onglets internes, aucune sortie de navigation) ──
        healthScreen()
        nutritionScreen()
        reproductionScreen()
        growthScreen()
        geneticsScreen()
        productionScreen()
        economicsScreen()
        infrastructureScreen()

        // ── LOT DECISION : aide à la décision multicritère + raccourcis contextuels ──
        decisionScreen(
            onOpenAnimal = { animalId ->
                navController.navigate(AnimalDetailRoute(animalId)) { launchSingleTop = true }
            },
            onOpenTarget = { target ->
                navController.navigate(target.toRoute()) { launchSingleTop = true }
            },
            onShortcut = { shortcut ->
                shortcut.toRouteOrNull()?.let { route ->
                    navController.navigate(route) { launchSingleTop = true }
                }
            },
        )

        // ── Centre de rapports : création, bibliothèque, aperçu PDF intégré ─────────
        reportsScreen(
            onOpenReport = { fileName ->
                navController.navigate(ReportPreviewRoute(fileName)) { launchSingleTop = true }
            },
        )
        reportPreviewScreen(onBack = { navController.popBackStack() })

        // ── Agnelage : liste, détail, saisie ───────────────────────────────────────
        lambingScreen(
            onKindlingClick = { kindlingId ->
                navController.navigate(LambingDetailRoute(kindlingId)) { launchSingleTop = true }
            },
            onRecord = {
                navController.navigate(LambingRecordRoute) { launchSingleTop = true }
            },
            onOpenAnimal = { animalId ->
                navController.navigate(AnimalDetailRoute(animalId)) { launchSingleTop = true }
            },
        )
        lambingDetailScreen()
        lambingRecordScreen(onDone = { navController.popBackStack() })

        // ── LOT COMMUNICATION : Communication & partage ───────────────────────────
        communicationScreen(
            onAddContact = {
                navController.navigate(ContactEditRoute()) { launchSingleTop = true }
            },
            onOpenContact = { contactId ->
                navController.navigate(ContactDetailRoute(contactId)) { launchSingleTop = true }
            },
        )
        contactEditScreen(
            onDone = { navController.popBackStack() },
        )
        contactDetailScreen(
            onBack = { navController.popBackStack() },
            onEdit = { contactId ->
                navController.navigate(ContactEditRoute(contactId)) { launchSingleTop = true }
            },
            onPrepareDossier = { contactId ->
                navController.navigate(
                    CommunicationRoute(initialTab = 2, dossierContactId = contactId),
                ) { launchSingleTop = true }
            },
        )

        // ── Réglages, conseils, sauvegarde, synchronisation, streaming ────────────
        settingsScreen()
        adviceScreen(
            onOpenWiki = { articleId ->
                navController.navigate(AdviceWikiRoute(articleId)) { launchSingleTop = true }
            },
        )
        adviceWikiScreen(
            onOpenArticle = { articleId ->
                navController.navigate(AdviceWikiRoute(articleId)) { launchSingleTop = true }
            },
            onBack = { navController.popBackStack() },
        )
        backupScreen()
        syncScreen()
        screenStreamingScreen()
        taskAssistantGraph(navController)

        // ── LOT RESSOURCES : bibliothèque + enregistrement d'un partage entrant ───
        // LOT RESSOURCES+ — puce d'association → fiche animal (autres types : libellé simple).
        resourcesScreen(
            onOpenOwner = { type, id ->
                if (type == EntityTypes.ANIMAL) {
                    navController.navigate(AnimalDetailRoute(id)) { launchSingleTop = true }
                }
            },
        )
        resourceSaveScreen(onDone = { navController.popBackStack() })

        // ── Écran « Plus » (modules secondaires) ──────────────────────────────────
        composable<MoreRoute> {
            MoreScreen(
                onModuleClick = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
            )
        }
    }
}

/**
 * Correspondance domaine du tableau de bord → route type-safe du module métier.
 * `else -> null` garantit qu'un domaine sans écran dédié ne casse ni la compilation
 * ni la navigation.
 */
private fun DashboardDomain.toRouteOrNull(): Any? = when (this) {
    DashboardDomain.FLOCK -> FlockRoute()
    DashboardDomain.HEALTH -> HealthRoute
    DashboardDomain.NUTRITION -> NutritionRoute
    DashboardDomain.REPRODUCTION -> ReproductionRoute
    DashboardDomain.GROWTH -> GrowthRoute
    DashboardDomain.ECONOMICS -> EconomicsRoute
    else -> null // domaine ajouté ultérieurement : navigation ignorée, aucun crash
}

/** Correspondance unique DecisionTarget → route (modules métier, pattern découplé).
 *  LOT COPILOT TRANSVERSAL : `internal` — réutilisée par la popup copilot (OvigestApp). */
internal fun DecisionTarget.toRoute(): Any = when (this) {
    DecisionTarget.HEALTH -> HealthRoute
    DecisionTarget.NUTRITION -> NutritionRoute
    DecisionTarget.REPRODUCTION -> ReproductionRoute
    DecisionTarget.GROWTH -> GrowthRoute
    DecisionTarget.GENETICS -> GeneticsRoute
    DecisionTarget.ECONOMICS -> EconomicsRoute
    DecisionTarget.FLOCK -> FlockRoute()
    DecisionTarget.LAMBING -> LambingRoute
    DecisionTarget.TASKS -> TaskAssistantRoute
    DecisionTarget.ADVICE -> AdviceRoute()
}

/**
 * LOT DECISION RACCOURCIS — cibles typées → écrans EXISTANTS (aucun doublon) :
 * formulaire animal prérempli, pesée/NEC via l'entrée Croissance paramétrée, saisie
 * d'agnelage, plan de tâche prérempli (clé catalogue), modules métier. `null` = cible
 * sans identifiant requis : navigation ignorée, aucun crash.
 * LOT COPILOT TRANSVERSAL : `internal` (réutilisée par la popup) + branche additive
 * TASK_EXECUTION → exécution directe de l'occurrence liée à une recommandation validée.
 */
internal fun DecisionShortcut.toRouteOrNull(): Any? = when (kind) {
    DecisionShortcutKind.ANIMAL_FICHE -> animalId?.let { AnimalDetailRoute(it) }
    DecisionShortcutKind.ANIMAL_EDIT, DecisionShortcutKind.PEDIGREE -> AnimalEditRoute(animalId)
    DecisionShortcutKind.WEIGHING -> GrowthEntryRoute(initialTab = 0, animalId = animalId, openWeighing = true)
    DecisionShortcutKind.BCS -> GrowthEntryRoute(initialTab = 2, animalId = animalId)
    DecisionShortcutKind.HEALTH_CARE, DecisionShortcutKind.HEALTH_VACCINE, DecisionShortcutKind.HEALTH_COPRO -> HealthRoute
    DecisionShortcutKind.MATING, DecisionShortcutKind.PREGNANCY_CHECK -> ReproductionRoute
    DecisionShortcutKind.KINDLING_RECORD -> LambingRecordRoute
    DecisionShortcutKind.WEANING -> LambingRoute
    DecisionShortcutKind.MILK_RECORD -> ProductionRoute
    DecisionShortcutKind.TRANSACTION -> EconomicsRoute
    DecisionShortcutKind.FEED_EDITOR, DecisionShortcutKind.FEED_STOCK,
    DecisionShortcutKind.FEED_DISTRIBUTION, DecisionShortcutKind.RATION -> NutritionRoute
    DecisionShortcutKind.TASK_PLAN -> TaskPlanEditRoute(catalogKey = catalogKey)
    DecisionShortcutKind.MODULE -> module?.toRoute()
    // LOT COPILOT TRANSVERSAL (additif).
    DecisionShortcutKind.TASK_EXECUTION -> occurrenceId?.let { TaskExecutionRoute(it) }
}