package com.ovigest.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * Convention Compose : applique le compilateur Compose de Kotlin 2.x,
 * active buildFeatures.compose et câble le BOM + Material3 + outillage.
 * Fonctionne pour un module application ou bibliothèque.
 */
class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

            pluginManager.withPlugin("com.android.application") {
                extensions.configure<ApplicationExtension> {
                    buildFeatures { compose = true }
                }
            }
            pluginManager.withPlugin("com.android.library") {
                extensions.configure<LibraryExtension> {
                    buildFeatures { compose = true }
                }
            }

            val catalog = libs
            dependencies {
                val bom = platform(catalog.library("compose-bom"))
                add("implementation", bom)
                add("androidTestImplementation", bom)
                add("implementation", catalog.library("compose-ui"))
                add("implementation", catalog.library("compose-ui-graphics"))
                add("implementation", catalog.library("compose-foundation"))
                add("implementation", catalog.library("compose-ui-tooling-preview"))
                add("implementation", catalog.library("compose-material3"))
                add("debugImplementation", catalog.library("compose-ui-tooling"))
                add("debugImplementation", catalog.library("compose-ui-test-manifest"))
                add("androidTestImplementation", catalog.library("compose-ui-test-junit4"))
            }
        }
    }
}