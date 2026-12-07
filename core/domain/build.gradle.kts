/** Domaine JVM pur : modèles métier, interfaces de repositories, use cases. */
plugins {
    alias(libs.plugins.ovigest.kotlin.library)
    // LOT ASSISTANT — TaskRecurrence est @Serializable (contrat de sync JSON polymorphe).
    // Le plugin doit être appliqué au module DÉCLARANT pour générer TaskRecurrence.serializer()
    // (consommé par core:database/TaskMappers). Sans lui : « Unresolved reference 'serializer' ».
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.core.common)
}