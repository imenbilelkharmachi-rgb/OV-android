import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    `kotlin-dsl`
}

group = "com.ovigest.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

/*
 * CORRECTIF B1 — kotlin-dsl utilise le Kotlin EMBARQUÉ de Gradle (1.9.24 avec Gradle 8.10.2).
 * L'extension de projet `kotlin { compilerOptions { … } }` n'existe qu'à partir de Kotlin 2.0 :
 * elle provoquait « Unresolved reference: compilerOptions » et bloquait la compilation de
 * build-logic (donc de TOUT le projet).
 * L'API de TÂCHE `KotlinCompile.compilerOptions` existe depuis Kotlin 1.8 : elle est compatible
 * avec le compilateur embarqué 1.9.24 ET avec KGP 2.0.21 utilisé par les modules du projet.
 * Sans cet alignement explicite, java(17) vs kotlin(1.8 par défaut) déclenche
 * « Inconsistent JVM-target compatibility » sur :convention:compileKotlin.
 */
tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "ovigest.android.application"
            implementationClass = "com.ovigest.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "ovigest.android.library"
            implementationClass = "com.ovigest.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = "ovigest.android.compose"
            implementationClass = "com.ovigest.buildlogic.AndroidComposeConventionPlugin"
        }
        register("androidHilt") {
            id = "ovigest.android.hilt"
            implementationClass = "com.ovigest.buildlogic.AndroidHiltConventionPlugin"
        }
        register("androidRoom") {
            id = "ovigest.android.room"
            implementationClass = "com.ovigest.buildlogic.AndroidRoomConventionPlugin"
        }
        register("androidFeature") {
            id = "ovigest.android.feature"
            implementationClass = "com.ovigest.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("kotlinLibrary") {
            id = "ovigest.kotlin.library"
            implementationClass = "com.ovigest.buildlogic.KotlinLibraryConventionPlugin"
        }
    }
}