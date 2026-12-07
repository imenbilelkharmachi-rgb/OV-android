package com.ovigest.feature.communication

import java.io.File
import java.util.Locale

/** Sections sélectionnables du dossier — la confidentialité passe par un choix EXPLICITE. */
data class DossierContent(
    val identity: Boolean = true,
    val treatments: Boolean = true,
    val vaccinations: Boolean = true,
    val observations: Boolean = true,
    val photos: Boolean = true,
    val notes: Boolean = true,
) {
    fun anySelected(): Boolean = identity || treatments || vaccinations || observations || photos || notes
}

/** État PUR de la composition (testé JVM). Rien n'est partagé sans sélection explicite. */
data class DossierSelection(
    val animalIds: Set<String> = emptySet(),
    val content: DossierContent = DossierContent(),
    val mediaIds: Set<String> = emptySet(),
    val contactId: String? = null,
) {
    fun toggleAnimal(id: String): DossierSelection =
        copy(animalIds = if (id in animalIds) animalIds - id else animalIds + id)

    fun toggleMedia(id: String): DossierSelection =
        copy(mediaIds = if (id in mediaIds) mediaIds - id else mediaIds + id)

    fun isValid(): Boolean = animalIds.isNotEmpty() && content.anySelected()
}

// - Projections du rendu PDF : toutes les chaînes sont DÉJÀ localisées (fr/ar/en) -

data class DossierTreatment(
    val date: String, val product: String, val dose: String?,
    val routeLabel: String?, val waitMeatDays: Int?, val waitMilkDays: Int?,
)

data class DossierVaccination(val date: String, val vaccine: String, val nextDue: String?)

data class DossierObservation(val date: String, val typeLabel: String, val text: String)

data class DossierPhoto(val file: File, val caption: String)

data class DossierAnimal(
    val code: String,
    val name: String?,
    val earTag: String?,
    val sexLabel: String,
    val categoryLabel: String,
    val lifeStatusLabel: String,
    val birthDate: String?,
    val notes: String?,
    val treatments: List<DossierTreatment>,
    val vaccinations: List<DossierVaccination>,
    val observations: List<DossierObservation>,
    val photos: List<DossierPhoto>,
)

data class DossierDocument(
    val title: String,
    val generatedLine: String,
    val footer: String,
    val pageLabel: String,      // "Page %1$d" déjà localisé
    val labels: DossierLabels,
    val locale: Locale,
    val animals: List<DossierAnimal>,
    val content: DossierContent,
)

/** Libellés de section/ champs, résolus dans la langue de l'app avant le rendu. */
data class DossierLabels(
    val identity: String, val treatments: String, val vaccinations: String,
    val observations: String, val photos: String, val notes: String,
    val code: String, val name: String, val earTag: String, val sex: String,
    val category: String, val birth: String, val status: String,
    val dose: String, val route: String,
    val wait: String,           // "Attente viande %1$d j · lait %2$d j"
    val nextDue: String,        // "Rappel : %1$s"
    val none: String,
)