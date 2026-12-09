package com.ovigest.app.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.ovigest.core.designsystem.R
import com.ovigest.feature.dashboard.DashboardRoute
import com.ovigest.feature.flock.FlockRoute
import com.ovigest.feature.health.HealthRoute
import com.ovigest.feature.settings.SettingsRoute

/**
 * Destinations de la barre de navigation principale.
 * [route] est l'objet de route type-safe (kotlinx.serialization).
 * Les grands libellés toujours visibles sont adaptés à l'usage en ferme.
 *
 * CORRECTIF B5 : alias d'import unique pour R (le double alias R/DesignSystemR
 * du même fichier de ressources était redondant et source de confusion).
 * Toutes les icônes font partie du set material-icons-CORE (aucune dépendance
 * material-icons-extended requise).
 *
 * CORRECTIF CRASH (LOT INTEROP) — FlockRoute est une data class @Serializable :
 * elle possède un Companion généré. `FlockRoute` nu résoudrait vers ce Companion
 * (et non une instance), ce qui faisait planter hasRoute(route::class) avec
 * « Serializer for class 'Companion' is not found ». On instancie donc FlockRoute().
 */
enum class TopLevelDestination(
    val route: Any,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
) {
    DASHBOARD(DashboardRoute, Icons.Filled.Home, R.string.module_dashboard),
    FLOCK(FlockRoute(), Icons.AutoMirrored.Filled.List, R.string.module_flock),
    HEALTH(HealthRoute, Icons.Filled.Favorite, R.string.module_health),
    MORE(MoreRoute, Icons.Filled.Menu, R.string.nav_more),
    SETTINGS(SettingsRoute, Icons.Filled.Settings, R.string.module_settings),
}