package com.ovigest.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.ovigest.app.navigation.MoreRoute
import com.ovigest.app.navigation.OvigestNavHost
import com.ovigest.app.navigation.TopLevelDestination
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.R as AdviceR
import com.ovigest.core.designsystem.R as R
import com.ovigest.core.designsystem.theme.OvigestTheme
import com.ovigest.feature.advice.AdviceRoute
import com.ovigest.feature.advice.AdviceWikiRoute
import com.ovigest.feature.advice.ContextualAdviceCard
import com.ovigest.feature.backup.BackupRoute
import com.ovigest.feature.communication.CommunicationRoute
import com.ovigest.feature.communication.ContactDetailRoute
import com.ovigest.feature.communication.ContactEditRoute
import com.ovigest.feature.communication.R as CommunicationR
import com.ovigest.feature.dashboard.DashboardRoute
import com.ovigest.feature.economics.EconomicsRoute
import com.ovigest.feature.flock.AnimalDetailRoute
import com.ovigest.feature.flock.AnimalEditRoute
import com.ovigest.feature.flock.FlockRoute
import com.ovigest.feature.genetics.GeneticsRoute
import com.ovigest.feature.growth.GrowthRoute
import com.ovigest.feature.health.HealthRoute
import com.ovigest.feature.infrastructure.InfrastructureRoute
import com.ovigest.feature.lambing.LambingDetailRoute
import com.ovigest.feature.lambing.LambingRecordRoute
import com.ovigest.feature.lambing.LambingRoute
import com.ovigest.feature.nutrition.NutritionRoute
import com.ovigest.feature.production.ProductionRoute
import com.ovigest.feature.reports.ReportsRoute
import com.ovigest.feature.reproduction.ReproductionRoute
import com.ovigest.feature.resources.ResourceSaveRoute
import com.ovigest.feature.resources.ResourcesRoute
import com.ovigest.feature.resources.R as ResourcesR
import com.ovigest.feature.screenstreaming.ScreenStreamingRoute
import com.ovigest.feature.settings.SettingsRoute
import com.ovigest.feature.sync.SyncRoute
import com.ovigest.feature.taskassistant.TaskAssistantRoute
import com.ovigest.feature.taskassistant.TaskExecutionRoute
import com.ovigest.feature.taskassistant.TaskPlanEditRoute
import com.ovigest.feature.taskassistant.TaskTemplateEditRoute
import com.ovigest.feature.taskassistant.R as TaskAssistantR

/**
 * Racine Compose de l'application.
 *
 * CORRECTIF B3 — le thème est appliqué ici (et non dans MainActivity).
 * Insets : le Scaffold consomme les insets système ; le contenu applique imePadding().
 * LOT COMMUNICATION — titres des trois destinations + rattachement conseils.
 * LOT ASSISTANT+ — titres des 4 routes de l'assistant (barre supérieure cohérente).
 * LOT RESSOURCES — titres des deux destinations + ouverture de l'écran d'enregistrement
 * lorsqu'un partage entrant est publié dans SharedInbox.
 */
@Composable
fun OvigestApp(viewModel: AppViewModel = hiltViewModel()) {
    val preferences = viewModel.preferences.collectAsStateWithLifecycle().value
    val sharePending by viewModel.sharedNavigationPending.collectAsStateWithLifecycle()

    if (preferences == null) {
        OvigestTheme {
            Box(Modifier.fillMaxSize())
        }
        return
    }

    OvigestTheme(
        dynamicColor = preferences.dynamicColor,
        highContrast = preferences.highContrast,
    ) {
        if (!preferences.onboardingCompleted) {
            OnboardingScreen()
            return@OvigestTheme
        }

        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = backStackEntry?.destination
        val isTopLevel = currentDestination != null &&
            TopLevelDestination.entries.any { currentDestination.hasRoute(it.route::class) }

        // LOT RESSOURCES — un partage entrant ouvre l'écran d'enregistrement (une seule fois).
        LaunchedEffect(sharePending) {
            if (sharePending) {
                viewModel.acknowledgeShareNavigation()
                navController.navigate(ResourceSaveRoute) { launchSingleTop = true }
            }
        }

        Scaffold(
            topBar = {
                OvigestTopBar(
                    titleRes = titleResFor(backStackEntry),
                    showBack = !isTopLevel,
                    onBack = { navController.popBackStack() },
                )
            },
            bottomBar = {
                if (isTopLevel) {
                    NavigationBar {
                        TopLevelDestination.entries.forEach { destination ->
                            val selected = currentDestination
                                ?.hierarchy
                                ?.any { it.hasRoute(destination.route::class) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navController.navigateToTopLevel(destination.route) },
                                icon = {
                                    Icon(
                                        imageVector = destination.icon,
                                        contentDescription = stringResource(destination.labelRes),
                                    )
                                },
                                label = { Text(stringResource(destination.labelRes)) },
                                alwaysShowLabel = true,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding(),
            ) {
                val adviceModule = adviceModuleFor(currentDestination)
                if (adviceModule != null && preferences.adviceEnabled) {
                    ContextualAdviceCard(
                        module = adviceModule,
                        onOpen = { _, tipId ->
                            navController.navigate(AdviceRoute(tipId = tipId)) {
                                launchSingleTop = true
                            }
                        },
                    )
                }

                OvigestNavHost(
                    navController = navController,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OvigestTopBar(
    @StringRes titleRes: Int,
    showBack: Boolean,
    onBack: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = stringResource(titleRes),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
            }
        },
    )
}

@StringRes
private fun titleResFor(entry: NavBackStackEntry?): Int {
    val destination = entry?.destination ?: return R.string.app_name
    return when {
        destination.hasRoute(DashboardRoute::class) -> R.string.module_dashboard
        destination.hasRoute(FlockRoute::class) -> R.string.module_flock
        destination.hasRoute(AnimalDetailRoute::class) -> R.string.module_flock
        destination.hasRoute(AnimalEditRoute::class) -> R.string.module_flock
        destination.hasRoute(HealthRoute::class) -> R.string.module_health
        destination.hasRoute(NutritionRoute::class) -> R.string.module_nutrition
        destination.hasRoute(ReproductionRoute::class) -> R.string.module_reproduction
        destination.hasRoute(LambingRoute::class) -> R.string.module_lambing
        destination.hasRoute(LambingDetailRoute::class) -> R.string.module_lambing
        destination.hasRoute(LambingRecordRoute::class) -> R.string.module_lambing
        destination.hasRoute(GrowthRoute::class) -> R.string.module_growth
        destination.hasRoute(GeneticsRoute::class) -> R.string.module_genetics
        destination.hasRoute(ProductionRoute::class) -> R.string.module_production
        destination.hasRoute(EconomicsRoute::class) -> R.string.module_economics
        destination.hasRoute(InfrastructureRoute::class) -> R.string.module_infrastructure
        destination.hasRoute(ReportsRoute::class) -> R.string.module_reports

        // LOT COMMUNICATION
        destination.hasRoute(CommunicationRoute::class) -> R.string.module_communication
        destination.hasRoute(ContactDetailRoute::class) -> R.string.module_communication
        destination.hasRoute(ContactEditRoute::class) ->
            if (entry.toRoute<ContactEditRoute>().contactId == null) {
                CommunicationR.string.comm_contact_add
            } else {
                CommunicationR.string.comm_contact_edit
            }

        destination.hasRoute(SettingsRoute::class) -> R.string.module_settings
        destination.hasRoute(AdviceRoute::class) -> AdviceR.string.advice_module_title
        destination.hasRoute(AdviceWikiRoute::class) -> AdviceR.string.advice_wiki_title
        destination.hasRoute(BackupRoute::class) -> R.string.module_backup
        destination.hasRoute(SyncRoute::class) -> R.string.module_sync
        destination.hasRoute(ScreenStreamingRoute::class) -> R.string.module_screen_streaming
        destination.hasRoute(MoreRoute::class) -> R.string.nav_more

        // LOT ASSISTANT+
        destination.hasRoute(TaskAssistantRoute::class) -> TaskAssistantR.string.ta_title
        destination.hasRoute(TaskPlanEditRoute::class) -> TaskAssistantR.string.ta_add_plan
        destination.hasRoute(TaskTemplateEditRoute::class) -> TaskAssistantR.string.ta_add_template
        destination.hasRoute(TaskExecutionRoute::class) -> TaskAssistantR.string.ta_execute

        // LOT RESSOURCES
        destination.hasRoute(ResourcesRoute::class) -> ResourcesR.string.resources_module_title
        destination.hasRoute(ResourceSaveRoute::class) -> ResourcesR.string.resources_save_title

        else -> R.string.app_name
    }
}

private fun adviceModuleFor(destination: NavDestination?): AdviceModule? {
    if (destination == null) return null
    return when {
        destination.hasRoute(DashboardRoute::class) -> AdviceModule.DASHBOARD
        destination.hasRoute(FlockRoute::class) -> AdviceModule.FLOCK
        destination.hasRoute(AnimalDetailRoute::class) -> AdviceModule.FLOCK
        destination.hasRoute(AnimalEditRoute::class) -> AdviceModule.FLOCK
        destination.hasRoute(HealthRoute::class) -> AdviceModule.HEALTH
        destination.hasRoute(NutritionRoute::class) -> AdviceModule.NUTRITION
        destination.hasRoute(ReproductionRoute::class) -> AdviceModule.REPRODUCTION
        destination.hasRoute(LambingRoute::class) -> AdviceModule.LAMBING
        destination.hasRoute(LambingDetailRoute::class) -> AdviceModule.LAMBING
        destination.hasRoute(LambingRecordRoute::class) -> AdviceModule.LAMBING
        destination.hasRoute(GrowthRoute::class) -> AdviceModule.GROWTH
        destination.hasRoute(GeneticsRoute::class) -> AdviceModule.GENETICS
        destination.hasRoute(ProductionRoute::class) -> AdviceModule.PRODUCTION
        destination.hasRoute(EconomicsRoute::class) -> AdviceModule.ECONOMICS
        destination.hasRoute(InfrastructureRoute::class) -> AdviceModule.INFRASTRUCTURE
        destination.hasRoute(ReportsRoute::class) -> AdviceModule.REPORTS

        // LOT COMMUNICATION
        destination.hasRoute(CommunicationRoute::class) -> AdviceModule.REPORTS
        destination.hasRoute(ContactDetailRoute::class) -> AdviceModule.REPORTS
        destination.hasRoute(ContactEditRoute::class) -> AdviceModule.REPORTS

        destination.hasRoute(SettingsRoute::class) -> AdviceModule.SETTINGS
        destination.hasRoute(BackupRoute::class) -> AdviceModule.BACKUP
        destination.hasRoute(SyncRoute::class) -> AdviceModule.SYNC
        destination.hasRoute(AdviceRoute::class) -> null
        destination.hasRoute(AdviceWikiRoute::class) -> null
        destination.hasRoute(ScreenStreamingRoute::class) -> null
        else -> null
    }
}

private fun NavController.navigateToTopLevel(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}