package com.ovigest.feature.communication

import androidx.core.content.FileProvider

/** Sous-classe vide : le merger identifie les <provider> par android:name.
 *  Autorité et chemins inchangés (comm_file_paths), aucun impact sur le code de partage. */
class CommunicationFileProvider : FileProvider()