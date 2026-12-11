package com.ovigest.feature.reports

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import com.ovigest.core.common.interop.DeepLinks
import kotlinx.serialization.Serializable

/** Route type-safe du centre de rapports (création + bibliothèque, 100 % hors ligne). */
@Serializable
data object ReportsRoute

/** Route de l'aperçu PDF intégré (nom de fichier privé validé par le ViewModel). */
@Serializable
data class ReportPreviewRoute(val fileName: String)

fun NavGraphBuilder.reportsScreen(onOpenReport: (String) -> Unit) {
    composable<ReportsRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.REPORTS }),
    ) {
        ReportsScreen(onOpenReport = onOpenReport)
    }
}

fun NavGraphBuilder.reportPreviewScreen(onBack: () -> Unit) {
    composable<ReportPreviewRoute> {
        ReportPreviewScreen(onBack = onBack)
    }
}