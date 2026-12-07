/** Couche données Room : entities, DAOs, migrations exportées, seeds, identité appareil. */
plugins {
    alias(libs.plugins.ovigest.android.library)
    alias(libs.plugins.ovigest.android.hilt)
    alias(libs.plugins.ovigest.android.room)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ovigest.core.database"
    sourceSets {
        // Schémas exportés accessibles aux tests de migration (androidTest).
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

val roomSchemaProducerTasks = tasks.matching {
    it.name.startsWith("ksp") && it.name.endsWith("Kotlin")
}
tasks.matching {
    it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets")
}.configureEach {
    dependsOn(roomSchemaProducerTasks)
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Exposés aux consommateurs (core:backup, core:sync) : withTransaction,
    // SupportSQLiteDatabase, Room.inMemoryDatabaseBuilder des tests instrumentés.
    api(libs.room.runtime)
    api(libs.room.ktx)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(projects.core.testing)
}