package com.ovigest.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Convention module application : Android 14+ (minSdk 34), Java 17,
 * release minifiée, runner de tests instrumentés.
 *
 * CORRECTIF A5 (LOT 1) — hygiène packaging des jars multi-release :
 * bcprov-jdk18on (core/security, Argon2id) embarque META-INF/versions/...
 * (variantes Java 9+ jamais dexées par D8 : poids mort) et les descripteurs
 * Maven META-INF/DEPENDENCIES / INDEX.LIST. Leur exclusion :
 * - supprime le poids mort de l'APK release ;
 * - prévient toute collision de fusion (« 2 files found with path … ») si un
 *   second jar multi-release est ajouté plus tard ;
 * - sans effet runtime : seul le code JVM 8 de BouncyCastle est utilisé
 *   (Argon2BytesGenerator), les variantes Java 9 n'étant pas chargées sur Android.
 * Complète le correctif B2 (règles R8 -dontwarn) sur le volet packaging.
 */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            pluginManager.apply("org.jetbrains.kotlin.android")
            extensions.configure<ApplicationExtension> {
                compileSdk = 35
                defaultConfig {
                    minSdk = 34
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                    vectorDrawables { useSupportLibrary = true }
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                buildTypes {
                    getByName("release") {
                        isMinifyEnabled = true
                        isShrinkResources = true
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro",
                        )
                    }
                }
                packaging {
                    resources {
                        excludes += "/META-INF/{AL2.0,LGPL2.1}"
                        excludes += "/META-INF/versions/**"
                        excludes += "/META-INF/DEPENDENCIES"
                        excludes += "/META-INF/INDEX.LIST"
                    }
                }
            }
            configureKotlinJvmTarget()
        }
    }
}