/**
 * LOT DECISION — Moteur d'aide à la décision : JVM pur, fonctions pures, testé unitairement.
 *
 * Même convention que core:zootech :
 *  - core:domain en `api` (Animal, Kindling… apparaissent dans les signatures publiques) ;
 *  - core:zootech en `implementation` : AUCUN type zootech ne fuite dans l'API publique
 *    (les résultats ZootechResult sont convertis en types du module : EvidenceLevel, etc.).
 * Aucune dépendance Android : today est un paramètre, l'horloge reste côté feature.
 */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
}

dependencies {
    api(projects.core.domain)
    implementation(projects.core.zootech)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}