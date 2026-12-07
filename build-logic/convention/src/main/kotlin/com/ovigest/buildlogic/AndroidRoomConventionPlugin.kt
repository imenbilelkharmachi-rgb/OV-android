package com.ovigest.buildlogic

import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * Convention Room : KSP, génération Kotlin, schémas exportés dans <module>/schemas
 * (obligatoire pour les migrations testées du LOT 2).
 */
class AndroidRoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.devtools.ksp")

            extensions.configure<KspExtension> {
                arg("room.schemaLocation", "$projectDir/schemas")
                arg("room.generateKotlin", "true")
            }

            val catalog = libs
            dependencies {
                add("implementation", catalog.library("room-runtime"))
                add("implementation", catalog.library("room-ktx"))
                add("ksp", catalog.library("room-compiler"))
                add("androidTestImplementation", catalog.library("room-testing"))
            }
        }
    }
}