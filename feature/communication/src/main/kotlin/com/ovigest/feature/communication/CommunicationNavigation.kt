// CommunicationNavigation.kt — version finale (remplace le bloc ci-dessus pour plus de simplicité)
package com.ovigest.feature.communication

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable
data class CommunicationRoute(
    val initialTab: Int = 0,
    val dossierContactId: String? = null,
    val dossierAnimalId: String? = null,
)

@Serializable
data class ContactEditRoute(val contactId: String? = null)

@Serializable
data class ContactDetailRoute(val contactId: String)

fun NavGraphBuilder.communicationScreen(
    onAddContact: () -> Unit,
    onOpenContact: (String) -> Unit,
) {
    composable<CommunicationRoute> { entry ->
        CommunicationScreen(
            initialTab = entry.toRoute<CommunicationRoute>().initialTab,
            onAddContact = onAddContact,
            onOpenContact = onOpenContact,
        )
    }
}

fun NavGraphBuilder.contactEditScreen(onDone: () -> Unit) {
    composable<ContactEditRoute> { ContactEditScreen(onDone = onDone) }
}

fun NavGraphBuilder.contactDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onPrepareDossier: (String) -> Unit,
) {
    composable<ContactDetailRoute> {
        ContactDetailScreen(onBack = onBack, onEdit = onEdit, onPrepareDossier = onPrepareDossier)
    }
}