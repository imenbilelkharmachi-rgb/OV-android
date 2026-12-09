package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.KnowledgeFile
import com.ovigest.core.advice.TemplateText
import com.ovigest.core.advice.markdown.MarkdownParser

/**
 * Lecteur du format Markdown « knowledge » — source UNIQUE et active du catalogue
 * (la prise en charge JSON a été entièrement retirée, aucune dépendance kotlinx.serialization).
 *
 * Structure stricte, vérifiée par tests de parité :
 * - frontmatter : type: knowledge, lang, scope (base ou clé module) ;
 * - `# Dictionary` : tableau `| key | text |` (une entrée par ligne) ;
 * - `# Templates` : une section `## <module.famille>` par modèle, avec `### title`
 *   (une ligne) et `### body` (lignes jointes par \n).
 *
 * Parseur linéaire, sans regex ni sérialisation : même comportement JVM/Android.
 * LOT ADVICE-MD — validation durcie : clés de dictionnaire et modèles dupliqués refusés,
 * lignes malformées signalées avec leur numéro. Échec explicite plutôt qu'un catalogue
 * silencieusement corrompu (philosophie du module).
 */
internal object KnowledgeMarkdown {

    fun parse(text: String, expectedLang: String, expectedScope: String): KnowledgeFile {
        val (meta, body) = MarkdownParser.parseFrontmatter(text)
        require(meta["type"] == "knowledge") { "Fichier knowledge sans frontmatter type: knowledge" }
        require(meta["lang"] == expectedLang) { "Langue attendue $expectedLang, trouvée ${meta["lang"]}" }
        require(meta["scope"] == expectedScope) { "Portée attendue $expectedScope, trouvée ${meta["scope"]}" }
        val dict = LinkedHashMap<String, String>()
        val templates = LinkedHashMap<String, TemplateText>()
        var mode = ""
        var key: String? = null
        var field: String? = null
        var title: String? = null
        val buf = mutableListOf<String>()
        fun flush() {
            val k = key; val f = field
            if (k != null && f != null) {
                while (buf.isNotEmpty() && buf.last().isEmpty()) buf.removeAt(buf.size - 1)
                val content = buf.joinToString("\n")
                if (f == "t") {
                    title = content
                } else {
                    require(k !in templates) { "Modèle dupliqué : $k" }
                    templates[k] = TemplateText(title ?: "", content)
                }
            }
            buf.clear()
        }
        var lineNo = 0
        for (raw in body.replace("\r\n", "\n").split("\n")) {
            lineNo++
            val line = raw.trimEnd()
            when {
                line == "# Dictionary" -> { flush(); mode = "dict"; key = null; field = null }
                line == "# Templates" -> { flush(); mode = "tpl"; key = null; field = null }
                mode == "dict" && line.startsWith("| ") && line != "| key | text |" && line != "| --- | --- |" -> {
                    // Coupe sur le PREMIER « | » : le texte peut contenir des pipes (extensible).
                    val payload = line.removePrefix("| ").removeSuffix(" |")
                    val sep = payload.indexOf(" | ")
                    require(sep > 0) { "Ligne de dictionnaire invalide (ligne $lineNo) : $raw" }
                    val dk = payload.substring(0, sep)
                    require(dk !in dict) { "Clé de dictionnaire dupliquée (ligne $lineNo) : $dk" }
                    dict[dk] = payload.substring(sep + 3)
                }
                mode == "tpl" && line.startsWith("## ") -> { flush(); key = line.substring(3); field = null; title = null }
                mode == "tpl" && line == "### title" -> { flush(); field = "t" }
                mode == "tpl" && line == "### body" -> { flush(); field = "b" }
                mode == "tpl" && field != null -> { if (buf.isNotEmpty() || raw.isNotEmpty()) buf += raw }
            }
        }
        flush()
        require(templates.isNotEmpty() || dict.isNotEmpty()) { "Fichier knowledge vide" }
        templates.forEach { (k, t) ->
            require(t.t.isNotEmpty() && t.b.isNotEmpty()) { "Modèle incomplet : $k" }
        }
        return KnowledgeFile(templates, dict)
    }
}