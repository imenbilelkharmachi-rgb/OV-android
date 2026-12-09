package com.ovigest.core.advice.wiki

import com.ovigest.core.advice.AdviceCategory
import com.ovigest.core.advice.AdviceModule
import com.ovigest.core.advice.AdvicePriority
import com.ovigest.core.advice.AdviceSource
import com.ovigest.core.advice.AdviceSources
import com.ovigest.core.advice.markdown.MarkdownParser
import com.ovigest.core.advice.markdown.MdBlock
import com.ovigest.core.advice.markdown.TextNormalizer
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
 * Ressources : `advice/wiki/manifest.md`, `advice/wiki/<lang>/<section>/_section.md`,
 * `advice/wiki/<lang>/<section>/<article>.md`, `advice/wiki/<lang>/index.md`.
 *
 * LOT ADVICE-MD — dégradation gracieuse ÉTENDUE : un manifeste ou un article malformé
 * (frontmatter invalide) est ignoré sans lever d'exception, comme une ressource absente.
 * Recherche plein texte normalisée (diacritiques/chiffres arabes, casse, espaces) via
 * [TextNormalizer], identique à la recherche des conseils.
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
        if (meta["type"] != "wiki-manifest") { manifestPresent = false; manifestResolved = true; return null }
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
        val m = Manifest(sections.distinctBy { it.first }, articles.distinctBy { it.first })
        manifestCache["manifest"] = m
        manifestPresent = true; manifestResolved = true
        return m
    }

    fun isAvailable(): Boolean = manifestOrNull() != null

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
        if (meta["type"] != "wiki-article" || meta["id"] != id) return null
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

    fun articleMetas(lang: String): List<WikiArticleMeta> = articleIds().mapNotNull { article(it, lang)?.meta }

    fun articlesInSection(sectionId: String, lang: String): List<WikiArticleMeta> =
        articleMetas(lang).filter { it.section == sectionId }.sortedBy { it.order }

    /** Recherche plein texte normalisée (titre, résumé, corps) — tous mots requis. */
    fun search(lang: String, query: String): List<WikiArticleMeta> {
        val terms = TextNormalizer.searchFold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return articleMetas(lang)
        return articleIds().mapNotNull { article(it, lang) }
            .filter { a ->
                val haystack = TextNormalizer.searchFold(a.meta.title + " " + a.meta.summary + " " + a.plainBody)
                terms.all { it in haystack }
            }
            .map { it.meta }
    }

    /**
     * Article le plus pertinent pour un conseil contextuel : même module ET même catégorie
     * d'abord, puis même module, puis même catégorie. Déterministe (ordre du manifeste).
     */
    fun forContext(module: AdviceModule, category: AdviceCategory, lang: String): WikiArticleMeta? {
        val metas = articleMetas(lang)
        return metas.firstOrNull { module in it.modules && it.category == category }
            ?: metas.firstOrNull { module in it.modules }
            ?: metas.firstOrNull { it.category == category }
    }

    fun related(meta: WikiArticleMeta, lang: String): List<WikiArticleMeta> =
        meta.related.mapNotNull { article(it, lang)?.meta }

    /** Résout un lien Markdown relatif vers un identifiant d'article (null si inexistant/externe). */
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