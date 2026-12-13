package com.ovigest.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/** Accès au version catalog "libs" depuis un convention plugin. */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** Résout une bibliothèque du catalogue par son alias TOML (ex : "compose-bom"). */
internal fun VersionCatalog.library(alias: String): MinimalExternalModuleDependency =
    findLibrary(alias).orElseThrow {
        IllegalArgumentException("Alias introuvable dans libs.versions.toml : $alias")
    }.get()

/** Cible JVM 17 pour toutes les compilations Kotlin du module (Android ou JVM pur). */
internal fun Project.configureKotlinJvmTarget() {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}