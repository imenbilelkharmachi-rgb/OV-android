package com.ovigest.core.datastore

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import com.ovigest.core.domain.model.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applique la langue applicative via le LocaleManager framework (API 33+, minSdk 34).
 * null = liste vide = suivre le système. Le framework persiste le choix ; aucune recreation
 * n'est déclenchée si la langue cible est déjà appliquée (garde anti-boucle).
 * Compose bascule automatiquement en RTL pour l'arabe.
 */
@Singleton
class LocaleController @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun apply(language: AppLanguage?) {
        val manager = context.getSystemService(LocaleManager::class.java)
        val target = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
        if (manager.applicationLocales.toLanguageTags() != target.toLanguageTags()) {
            manager.applicationLocales = target
        }
    }

    fun current(): AppLanguage {
        val manager = context.getSystemService(LocaleManager::class.java)
        val tag = if (!manager.applicationLocales.isEmpty) {
            manager.applicationLocales[0]!!.toLanguageTag()
        } else {
            Locale.getDefault().toLanguageTag()
        }
        return AppLanguage.fromTag(tag)
    }
}