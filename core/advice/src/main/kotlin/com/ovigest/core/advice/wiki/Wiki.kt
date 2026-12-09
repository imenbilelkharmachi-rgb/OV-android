package com.ovigest.core.advice.wiki

import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.AdviceSource
import com.ovigest.core.advice.AdviceSources
import com.ovigest.core.advice.markdown.MarkdownParser
import com.ovigest.core.advice.markdown.MdBlock
import java.util.concurrent.ConcurrentHashMap

/** Métadonnées d'un article (frontmatter) : identité stable, indépendante de la langue. */
data class WikiArticleMeta(
    val id: String,
    val section: String,
    val title: String,
    val summary: String,
    val category: AdviceCategory,
    val modules: Set<AdviceModule>,
    val priority: AdvicePriority,
    val sources: List<AdviceSource>,
    val related: List<String>,
    val order: Int,
)

/** Article complet : métadonnées + blocs Markdown prêts au rendu + texte brut (recherche). */
data class WikiArticle(val meta: WikiArticleMeta, val blocks: List<MdBlock>, val plainBody: String, val lang: String)

/** Section de navigation (répertoire) : titre et description localisés, ordre du manifeste. */
data class WikiSection(val id: String, val title: String, val description: String, val category: AdviceCategory, val order: Int)

/**
 * Wiki pédagogique embarqué : articles Markdown trilingues (fr/ar/en), 100 % hors ligne.
 *
 * PHASE 1 : ce dépôt est prêt mais les ressources `advice/wiki/…` ne sont pas encore livrées.
 * [isAvailable] vaut alors false et toutes les lectures renvoient vide/null SANS lever
 * d'exception : l'application fonctionne exactement comme avant (conseils JSON inchangés).
 * La phase 2 ajoute les ressources ; le wiki s'active alors automatiquement.
 *
 * Organisation cible des ressources :
 * - `advice/wiki/manifest.md` : sections + articles ordonnés, identifiants neutres communs
 *   aux trois langues (la navigation survit au changement de langue) ;
 * - `advice/wiki/<lang>/<section>/_section.md` : titre + description de section ;
 * - `advice/wiki/<lang>/<section>/<article>.md` : frontmatter + corps Markdown ;
 * - `advice/wiki/<lang>/index.md` : introduction de l'accueil.
 *
 * Évolutif : ajouter un article = 3 fichiers (fr/ar/en) + 1 ligne au manifeste ; ajouter une
 * langue = un répertoire parallèle (mêmes identifiants) + l'ajouter à [LANGUAGES].
 * Repli systématique sur « fr » si une traduction manque (jamais d'écran vide).
 */
object WikiRepository {

    val LANGUAGES: List<String> = listOf("fr", "ar", "en")
    private const val ROOT = "/advice/wiki"

    private data class Manifest(val sections: List<Pair<String, Int>>, val articles: List<Pair<String, Int>>)

    private val manifestCache = ConcurrentHashMap<String, Manifest>()
    private val articleCache = ConcurrentHashMap<String, WikiArticle>()
    private val sectionCache = ConcurrentHashMap<String, WikiSection>()
    private val homeCache = ConcurrentHashMap<String, List<MdBlock>>()
    @Volatile private var manifestResolved = false
    @Volatile private var manifestPresent = false

    private fun safe(lang: String): String = if (lang in LANGUAGES) lang else "fr"

    private fun read(path: String): String? =
        WikiRepository::class.java.getResourceAsStream(path)?.use { it.readBytes().decodeToString() }

    private fun manifestOrNull(): Manifest? {
        if (manifestResolved) return if (manifestPresent) manifestCache["manifest"] else null
        val text = read("$ROOT/manifest.md")
        if (text == null) { manifestPresent = false; manifestResolved = true; return null }
        val (meta, body) = MarkdownParser.parseFrontmatter(text)
        require(meta["type"] == "wiki-manifest") { "manifest.md : frontmatter type: wiki-manifest requis" }
        val sections = mutableListOf<Pair<String, Int>>()
        val articles = mutableListOf<Pair<String, Int>>()
        var current: MutableList<Pair<String, Int>>? = null
        for (block in MarkdownParser.parseBlocks(body)) {
            when {
                block is MdBlock.Heading && block.text == "Sections" -> current = sections
                block is MdBlock.Heading && block.text == "Articles" -> current = articles
                block is MdBlock.Table && current != null ->
                    block.rows.forEach { row -> if (row.size >= 2) current!! += row[0] to (row[1].toIntOrNull() ?: 0) }
            }
        }
        val m = Manifest(sections, articles)
        manifestCache["manifest"] = m
        manifestPresent = true; manifestResolved = true
        return m
    }

    /** Le wiki est-il livré (manifeste présent) ? False en phase 1 → UI wiki masquée. */
    fun isAvailable(): Boolean = manifestOrNull() != null

    /** Identifiants d'articles dans l'ordre du manifeste (indépendant de la langue). */
    fun articleIds(): List<String> = manifestOrNull()?.articles?.map { it.first } ?: emptyList()

    fun sections(lang: String): List<WikiSection> {
        val m = manifestOrNull() ?: return emptyList()
        val l = safe(lang)
        return m.sections.sortedBy { it.second }.mapNotNull { (id, order) ->
            sectionCache.getOrPut("$l:$id") {
                val text = read("$ROOT/$l/$id/_section.md") ?: read("$ROOT/fr/$id/_section.md") ?: return@mapNotNull null
                val (meta, body) = MarkdownParser.parseFrontmatter(text)
                val description = MarkdownParser.parseBlocks(body)
                    .filterIsInstance<MdBlock.Paragraph>().joinToString(" ") { it.text }
                WikiSection(id, meta["title"] ?: id, description, parseCategory(meta["category"]), order)
            }
        }
    }

    /** Accueil : blocs d'introduction localisés (index.md). */
    fun homeIntro(lang: String): List<MdBlock> {
        if (!isAvailable()) return emptyList()
        return homeCache.getOrPut(safe(lang)) {
            val text = read("$ROOT/${safe(lang)}/index.md") ?: read("$ROOT/fr/index.md") ?: return@getOrPut emptyList()
            MarkdownParser.parseBlocks(MarkdownParser.parseFrontmatter(text).second)
        }
    }

    fun article(id: String, lang: String): WikiArticle? {
        if (!isAvailable()) return null
        val l = safe(lang)
        articleCache["$l:$id"]?.let { return it }
        val primary = read("$ROOT/$l/$id.md")
        val text = primary ?: if (l != "fr") read("$ROOT/fr/$id.md") else null
        val resolvedLang = if (primary != null) l else "fr"
        if (text == null) return null
        val (meta, body) = MarkdownParser.parseFrontmatter(text)
        require(meta["type"] == "wiki-article") { "Article $id : frontmatter type: wiki-article requis" }
        require(meta["id"] == id) { "Article $id : identifiant frontmatter ${meta["id"]} incohérent" }
        val blocks = MarkdownParser.parseBlocks(body)
        val order = manifestOrNull()?.articles?.firstOrNull { it.first == id }?.second ?: 0
        val article = WikiArticle(
            meta = WikiArticleMeta(
                id = id,
                section = id.substringBefore('/'),
                title = meta["title"] ?: id,
                summary = meta["summary"] ?: "",
                category = parseCategory(meta["category"]),
                modules = (meta["modules"] ?: "").split(",").mapNotNull { AdviceModule.fromKey(it.trim()) }.toSet(),
                priority = parsePriority(meta["priority"]),
                sources = (meta["sources"] ?: "").split(",").mapNotNull { key -> AdviceSources.ALL.firstOrNull { it.id == key.trim() } },
                related = (meta["related"] ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() },
                order = order,
            ),
            blocks = blocks,
            plainBody = blocks.joinToString(" ") { MarkdownParser.plainText(it) },
            lang = resolvedLang,
        )
        articleCache["$l:$id"] = article
        return article
    }

    /** Tous les articles (métadonnées) dans l'ordre du manifeste, pour la langue demandée. */
    fun articleMetas(lang: String): List<WikiArticleMeta> = articleIds().mapNotNull { article(it, lang)?.meta }

    fun articlesInSection(sectionId: String, lang: String): List<WikiArticleMeta> =
        articleMetas(lang).filter { it.section == sectionId }.sortedBy { it.order }

    /** Recherche plein texte (titre, résumé, corps) — insensible à la casse, tous mots requis. */
    fun search(lang: String, query: String): List<WikiArticleMeta> {
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return articleMetas(lang)
        return articleIds().mapNotNull { article(it, lang) }
            .filter { a ->
                val haystack = (a.meta.title + " " + a.meta.summary + " " + a.plainBody).lowercase()
                terms.all { it in haystack }
            }
            .map { it.meta }
    }

    /**
     * Article le plus pertinent pour un conseil contextuel : même module ET même catégorie
     * d'abord, puis même module, puis même catégorie. Déterministe (ordre du manifeste),
     * sans table de correspondance à maintenir : le lien conseil → wiki évolue avec le contenu.
     */
    fun forContext(module: AdviceModule, category: AdviceCategory, lang: String): WikiArticleMeta? {
        val metas = articleMetas(lang)
        return metas.firstOrNull { module in it.modules && it.category == category }
            ?: metas.firstOrNull { module in it.modules }
            ?: metas.firstOrNull { it.category == category }
    }

    /** Articles liés (références croisées du frontmatter), existants uniquement. */
    fun related(meta: WikiArticleMeta, lang: String): List<WikiArticleMeta> =
        meta.related.mapNotNull { article(it, lang)?.meta }

    /**
     * Résout un lien Markdown relatif (`../reproduction/mating.md`, `water.md`) vers un
     * identifiant d'article. Retourne null si la cible n'existe pas (lien externe, ancre…).
     */
    fun resolveLink(fromId: String, target: String): String? {
        val clean = target.substringBefore('#').trim()
        if (clean.isEmpty() || clean.contains("://")) return null
        val base = fromId.substringBeforeLast('/', "")
        val parts = ArrayDeque<String>()
        if (base.isNotEmpty()) base.split('/').forEach { parts.addLast(it) }
        for (segment in clean.split('/')) {
            when (segment) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        val id = parts.joinToString("/").removeSuffix(".md")
        return if (id in articleIds()) id else null
    }

    private fun parseCategory(raw: String?): AdviceCategory =
        AdviceCategory.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: AdviceCategory.MANAGEMENT

    private fun parsePriority(raw: String?): AdvicePriority =
        AdvicePriority.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: AdvicePriority.RECOMMENDED
}
