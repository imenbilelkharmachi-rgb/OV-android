package com.ovigest.feature.reports

/**
 * Destinataires professionnels d'un rapport — PUR (testé JVM).
 * Chaque audience définit ses modèles autorisés (catalogue de templates) et ses règles
 * de confidentialité : un acheteur ne voit jamais l'économie de l'exploitation, le public
 * ne voit jamais le détail médical individuel. La confidentialité est appliquée PAR
 * CONSTRUCTION : l'assembleur ne fournit aux builders que les données autorisées.
 */
enum class ReportAudience(
    val types: List<ReportType>,
    val showsEconomics: Boolean,
    val showsMedicalDetails: Boolean,
    val confidentialByDefault: Boolean,
) {
    MANAGER(
        types = listOf(
            ReportType.ZOOTECH, ReportType.HEALTH, ReportType.ECONOMICS, ReportType.PRODUCTION,
            ReportType.NUTRITION, ReportType.FLOCK_INVENTORY, ReportType.SANITARY_REGISTER,
            ReportType.ANIMAL_DOSSIER,
        ),
        showsEconomics = true, showsMedicalDetails = true, confidentialByDefault = true,
    ),
    VETERINARIAN(
        types = listOf(
            ReportType.HEALTH, ReportType.SANITARY_REGISTER, ReportType.ANIMAL_DOSSIER,
            ReportType.ZOOTECH, ReportType.FLOCK_INVENTORY,
        ),
        showsEconomics = false, showsMedicalDetails = true, confidentialByDefault = true,
    ),
    STAFF(
        types = listOf(ReportType.STAFF_ACTIVITY, ReportType.FLOCK_INVENTORY, ReportType.HEALTH),
        showsEconomics = false, showsMedicalDetails = true, confidentialByDefault = true,
    ),
    BUYER(
        types = listOf(ReportType.BUYER_SHEET, ReportType.FARM_CATALOG),
        showsEconomics = false, showsMedicalDetails = false, confidentialByDefault = false,
    ),
    SUPPLIER(
        types = listOf(ReportType.SUPPLIER_REVIEW, ReportType.NUTRITION),
        showsEconomics = false, showsMedicalDetails = false, confidentialByDefault = true,
    ),
    PUBLIC(
        types = listOf(ReportType.FARM_CATALOG, ReportType.FARM_OVERVIEW),
        showsEconomics = false, showsMedicalDetails = false, confidentialByDefault = false,
    );

    fun allows(type: ReportType): Boolean = type in types

    companion object {
        /** Première audience autorisant ce type (ordre = priorité d'affichage). */
        fun forType(type: ReportType): ReportAudience = entries.first { type in it.types }

        /** Tout type doit être accessible à au moins une audience (garde du catalogue). */
        fun coversAllTypes(): Boolean = ReportType.entries.all { t -> entries.any { t in it.types } }
    }
}