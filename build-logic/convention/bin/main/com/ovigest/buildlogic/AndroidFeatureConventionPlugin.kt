package com.ovigest.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.project

/**
 * Convention module fonctionnel : bibliothèque Android + Compose + Hilt
 * + sérialisation (routes type-safe) + dépendances communes des features.
 * Un module feature n'a plus qu'à déclarer son namespace.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("ovigest.android.library")
                apply("ovigest.android.compose")
                apply("ovigest.android.hilt")
                apply("org.jetbrains.kotlin.plugin.serialization")
            }

            val catalog = libs
            dependencies {
                add("implementation", project(":core:common"))
                add("implementation", project(":core:designsystem"))
                add("implementation", project(":core:domain"))
                add("implementation", catalog.library("androidx-navigation-compose"))
                add("implementation", catalog.library("androidx-hilt-navigation-compose"))
                add("implementation", catalog.library("androidx-lifecycle-runtime-compose"))
                add("implementation", catalog.library("androidx-lifecycle-viewmodel-compose"))
                add("implementation", catalog.library("kotlinx-serialization-json"))
                add("implementation", catalog.library("kotlinx-collections-immutable"))
                add("testImplementation", catalog.library("junit"))
            }
        }
    }
}