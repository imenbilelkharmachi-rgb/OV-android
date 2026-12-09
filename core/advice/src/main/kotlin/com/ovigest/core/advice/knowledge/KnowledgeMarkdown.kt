package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.KnowledgeFile
import com.ovigest.core.advice.TemplateText
import com.ovigest.core.advice.markdown.MarkdownParser

/**
 * Lecteur du format Markdown « knowledge » (cible de la phase 2 ; les JSON restent la
 * source active tant que les .md ne sont pas livrés — voir KnowledgeLoader).
 *
 * Structure stricte, vérifiée par tests de parité :
 * - frontmatter : type: knowledge, lang, scope (base ou clé module) ;
 * - `# Dictionary` : tableau `| key | text |` (une entrée par ligne) ;
 * - `# Templates` : une section `## <module.famille>` par modèle, avec `### title`
 *   (une ligne) et `### body` (lignes jointes par \n, comme dans les JSON d'origine).
 *
 * Parseur linéaire, sans regex ni sérialisation : même comportement JVM/Android.
 * Les modèles de données [TemplateText]/[KnowledgeFile] restent définis par le chargeur
 * JSON existant ; ce lecteur produit la même structure pour une transition sans régression.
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
                if (f == "t") title = content else templates[k] = TemplateText(title ?: "", content)
            }
            buf.clear()
        }
        for (raw in body.replace("\r\n", "\n").split("\n")) {
            when {
                raw == "# Dictionary" -> { flush(); mode = "dict"; key = null; field = null }
                raw == "# Templates" -> { flush(); mode = "tpl"; key = null; field = null }
                mode == "dict" && raw.startsWith("| ") && raw != "| key | text |" && raw != "| --- | --- |" -> {
                    val cells = raw.removePrefix("| ").removeSuffix(" |").split(" | ")
                    require(cells.size == 2) { "Ligne de dictionnaire invalide : $raw" }
                    dict[cells[0]] = cells[1]
                }
                mode == "tpl" && raw.startsWith("## ") -> { flush(); key = raw.substring(3); field = null; title = null }
                mode == "tpl" && raw == "### title" -> { flush(); field = "t" }
                mode == "tpl" && raw == "### body" -> { flush(); field = "b" }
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
