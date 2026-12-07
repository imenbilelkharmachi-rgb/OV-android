/**
 * Moteur zootechnique : fonctions pures, documentées, testées unitairement (LOT 3).
 *
 * CORRECTIF BUILD-01 — `core:domain` est exposé en `api`, et non en `implementation`.
 *
 * Pourquoi : les types du domaine (Animal, Weighing, FeedStock, FeedDistribution,
 * Feedstuff, GrowthTarget, Vaccination, Treatment, Quarantine, PregnancyCheck,
 * MilkRecord, Ration, …) apparaissent dans les SIGNATURES PUBLIQUES des moteurs
 * (FlockMetrics, GrowthMetrics, GeneticsMetrics, MortalityMetrics, ReproductionMetrics,
 * ProductionMetrics, NutritionRequirements, DashboardDomainMetrics,
 * DashboardIntelligence, EconomicsMetrics).
 *
 * `implementation` étant non transitive à la compilation, ces types étaient masqués
 * du classpath des modules consommateurs : toute utilisation du moteur depuis un
 * module ne déclarant pas explicitement `core:domain` échouait en
 * « Unresolved reference ». Même convention que core:database, qui expose déjà
 * en `api` les types Room consommés par core:backup et core:sync.
 *
 * `core:common` reste en `implementation` : aucun de ses types (AppClock, AppResult,
 * Formatters, …) ne fuite dans l'API publique du moteur zootechnique.
 */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
}

dependencies {
    // Détail d'implémentation interne — non exposé aux consommateurs.
    implementation(projects.core.common)

    // API publique du moteur : types du domaine dans les paramètres et les retours.
    api(projects.core.domain)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}