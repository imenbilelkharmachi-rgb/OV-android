/**
 * OVIGEST PRO — Gestion intelligente d'élevage ovin, 100 % hors ligne.
 * IMPORTANT : pluginManagement doit être le PREMIER bloc du script settings.
 */
pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "OVIGEST-PRO"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
include(":app")
include(
    ":core:common",
    ":core:designsystem",
    ":core:database",
    ":core:datastore",
    ":core:domain",
    ":core:zootech",
    ":core:security",
    ":core:storage",
    ":core:sync",
    ":core:backup",
    ":core:advice",
    ":core:decision",
    // LOT COPILOT TRANSVERSAL — orchestration intelligente post-CRUD (ajout strictement additif).
    ":core:copilot",
    ":core:testing",
)
include(
    ":feature:dashboard",
    ":feature:flock",
    ":feature:genetics",
    ":feature:reproduction",
    ":feature:lambing",
    ":feature:growth",
    ":feature:health",
    ":feature:nutrition",
    ":feature:production",
    ":feature:infrastructure",
    ":feature:economics",
    ":feature:reports",
    ":feature:settings",
    ":feature:backup",
    ":feature:sync",
    ":feature:advice",
    ":feature:decision",
    ":feature:screenstreaming",
    ":feature:communication",
    ":feature:taskassistant",
    ":feature:resources",
)