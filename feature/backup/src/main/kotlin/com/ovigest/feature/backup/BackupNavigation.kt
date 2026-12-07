package com.ovigest.feature.backup

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Route type-safe du module Sauvegarde & restauration (LOT 1). */
@Serializable
data object BackupRoute

fun NavGraphBuilder.backupScreen() {
    composable<BackupRoute> { BackupScreen() }
}