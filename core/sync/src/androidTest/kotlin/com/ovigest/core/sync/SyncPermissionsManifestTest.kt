package com.ovigest.core.sync

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * RÉGRESSION CRITIQUE SYNC-01 — permissions du transport RÉEL (Nearby Connections).
 *
 * SyncEngineLoopbackTest valide le moteur via LoopbackTransport : il ne touche jamais
 * au client Nearby et ne peut donc PAS détecter l'absence des permissions exigées sur
 * appareil réel. Ce test vérifie le MANIFESTE FUSIONNÉ de l'APK instrumenté
 * (bibliothèque core/sync + ses dépendances) :
 *
 * - minSdk 34 → BLUETOOTH_ADVERTISE / BLUETOOTH_CONNECT / BLUETOOTH_SCAN (API 31+)
 *   et NEARBY_WIFI_DEVICES (API 33+) sont OBLIGATOIRES ; sans déclaration,
 *   startAdvertising / startDiscovery échouent systématiquement et toute demande
 *   runtime est refusée d'office par le framework.
 * - ACCESS_WIFI_STATE / CHANGE_WIFI_STATE : transport Wi-Fi LAN / point d'accès.
 *
 * Dépendances : androidx.test.ext.junit / androidx.test.core / runner — déjà déclarées
 * dans core/sync/build.gradle.kts (aucune modification Gradle requise).
 *
 * Exécution : ./gradlew :core:sync:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class SyncPermissionsManifestTest {

    private fun mergedManifestPermissions(): Set<String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        return info.requestedPermissions?.toSet().orEmpty()
    }

    @Test
    fun bluetoothLePermissions_areDeclared() {
        val declared = mergedManifestPermissions()
        assertTrue(
            "BLUETOOTH_ADVERTISE absent du manifeste fusionné : startAdvertising sera refusé.",
            android.Manifest.permission.BLUETOOTH_ADVERTISE in declared,
        )
        assertTrue(
            "BLUETOOTH_CONNECT absent du manifeste fusionné : connexions GATT refusées.",
            android.Manifest.permission.BLUETOOTH_CONNECT in declared,
        )
        assertTrue(
            "BLUETOOTH_SCAN absent du manifeste fusionné : startDiscovery sera refusé.",
            android.Manifest.permission.BLUETOOTH_SCAN in declared,
        )
    }

    @Test
    fun nearbyWifiPermission_isDeclared() {
        val declared = mergedManifestPermissions()
        assertTrue(
            "NEARBY_WIFI_DEVICES absent du manifeste fusionné : découverte Wi-Fi refusée (API 33+).",
            android.Manifest.permission.NEARBY_WIFI_DEVICES in declared,
        )
    }

    @Test
    fun wifiStatePermissions_areDeclared() {
        val declared = mergedManifestPermissions()
        assertTrue(
            "ACCESS_WIFI_STATE absent du manifeste fusionné.",
            android.Manifest.permission.ACCESS_WIFI_STATE in declared,
        )
        assertTrue(
            "CHANGE_WIFI_STATE absent du manifeste fusionné.",
            android.Manifest.permission.CHANGE_WIFI_STATE in declared,
        )
    }
}