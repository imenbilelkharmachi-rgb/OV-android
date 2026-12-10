package com.ovigest.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ovigest.app.ui.OvigestApp
import com.ovigest.core.storage.SharedDraft
import com.ovigest.core.storage.SharedInbox
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Activité unique (single-activity, Navigation Compose).
 * Le RTL arabe est géré automatiquement par Compose via la locale système
 * ou la locale applicative (LocaleManager, LOT 4).
 *
 * CORRECTIF B3 — le thème est désormais appliqué DANS OvigestApp (et non ici) :
 * les préférences (couleurs dynamiques) y sont disponibles. Tant que le réglage
 * dynamicColor est à false (défaut), le rendu est strictement identique.
 *
 * LOT RESSOURCES — réception des partages entrants (ACTION_SEND / SEND_MULTIPLE) :
 * le contenu est publié dans SharedInbox ; OvigestApp ouvre l'écran d'enregistrement.
 * Seules les URI content:// sont acceptées (octroi temporaire de l'app source).
 * LOT INTEROP+ — ACTION_PROCESS_TEXT : le texte sélectionné dans une app tierce est
 * publié comme brouillon texte (note/lien), sans URI ni permission.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var sharedInbox: SharedInbox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)
        setContent {
            OvigestApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        // LOT INTEROP+ — texte SÉLECTIONNÉ dans une app tierce (YouTube, Gmail, navigateur…)
        // via ACTION_PROCESS_TEXT : publié comme note/lien dans SharedInbox, sans URI.
        if (intent.action == Intent.ACTION_PROCESS_TEXT) {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                ?.take(SharedInbox.MAX_TEXT_LENGTH)
            if (text.isNullOrBlank()) return
            sharedInbox.publish(
                SharedDraft(text = text, subject = null, uris = emptyList(), mimeType = "text/plain"),
            )
            return
        }
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }.filter { it.scheme == "content" }.take(SharedInbox.MAX_FILES)

        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(SharedInbox.MAX_TEXT_LENGTH)
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(SharedInbox.MAX_SUBJECT_LENGTH)
        if (text.isNullOrBlank() && uris.isEmpty()) return

        sharedInbox.publish(
            SharedDraft(text = text, subject = subject, uris = uris, mimeType = intent.type),
        )
    }
}