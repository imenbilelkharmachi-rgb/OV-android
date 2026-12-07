# OVIGEST PRO — règles R8 spécifiques.
# Room, Hilt, Compose et kotlinx.serialization embarquent leurs règles consommateur ;
# seules les garanties complémentaires sont listées ici.

# Lisibilité des stacks de crash (aucune donnée métier dans les logs).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Enums utilisés par les TypeConverters Room et la sync (valueOf réflexif).
-keepclassmembers enum com.ovigest.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# kotlinx.serialization — résolution RUNTIME des serializers des classes de l'app.
# Les règles consommateur de la bibliothèque ne couvrent que kotlinx.serialization.** ;
# Navigation Compose type-safe (serializer(KType)) et la lookup réflexive exigent que
# les Companion et les classes $$serializer générées de com.ovigest.** soient conservés.
-keepattributes InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keep,includedescriptorclasses class com.ovigest.**$$serializer { *; }
-keepclassmembers class com.ovigest.** {
    *** Companion;
}
-keepclasseswithmembers class com.ovigest.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Sécurité navigation type-safe : les routes @Serializable et leurs serializers.
-keep class com.ovigest.**Route { *; }
-keepclassmembers class com.ovigest.**Route {
    public static ** serializer();
}

# CORRECTIF B2 — BouncyCastle (bcprov-jdk18on, utilisé par core/security pour Argon2id).
# Ce jar JVM complet référence des classes JDK absentes d'Android (javax.naming.*).
# Seul Argon2BytesGenerator est utilisé : ces chemins ne sont jamais exécutés.
# Sans ces règles, R8 (full mode, AGP 8) ÉCHOUE au build release sur classes manquantes.
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**