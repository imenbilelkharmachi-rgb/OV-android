package com.ovigest.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ovigest.app.ui.OvigestApp
import dagger.hilt.android.AndroidEntryPoint

/**
 * Activité unique (single-activity, Navigation Compose).
 * Le RTL arabe est géré automatiquement par Compose via la locale système
 * ou la locale applicative (LocaleManager, LOT 4).
 *
 * CORRECTIF B3 — le thème est désormais appliqué DANS OvigestApp (et non ici) :
 * les préférences (couleurs dynamiques) y sont disponibles. Tant que le réglage
 * dynamicColor est à false (défaut), le rendu est strictement identique.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OvigestApp()
        }
    }
}