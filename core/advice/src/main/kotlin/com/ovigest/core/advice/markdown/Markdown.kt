package com.ovigest.core.advice.markdown

/**
 * AST Markdown minimal, 100 % hors ligne, sans dépendance externe.
 * Sous-ensemble volontaire (titres, paragraphes, listes, tableaux, citations,
 * code, séparateurs ; gras/italique/code/liens en ligne) : suffisant pour le
 * wiki pédagogique, testable sur JVM, identique sur Android (regex ICU-safe).
 *
 * LOT ADVICE-MD — tolérance élargie SANS changer le contrat : titres jusqu'à 6 niveaux,
 * séparateurs de tableau à partir d'un tiret, cellules à pipe échappé (\|), listes
 * ordonnées acceptant les chiffres arabo-indiens. Le rendu Compose n'a pas à re-parser.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletList(val items: List<String>, val ordered: Boolean) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data object Divider : MdBlock
}

/** Segment inline : le rendu Compose applique styles et liens sans re-parser. */
sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val text: String) : MdInline
    data class Italic(val text: String) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val text: String, val target: String) : MdInline
}

object MarkdownParser {

    // CORRECTIF ICU (leçon du module) : parenthèses/accolades fermantes échappées dans les classes.
    private val inlineRegex = Regex("\\*\\*(.+?)\\*\\*|\\*(.+?)\\*|`(.+?)`|\\[([^\\]]+)\\]\\(([^\\)]+)\\)")
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val orderedRegex = Regex("^[0-9\u0660-\u0669\u06F0-\u06F9]+\\.\\s+(.*)$")
    private val separatorCellRegex = Regex("^:?-+:?$")
    private const val FENCE = "```"
    private const val PIPE_TOKEN = "\u0000"

    /** Frontmatter « --- … --- » : paires clé/valeur + corps restant. */
    fun parseFrontmatter(text: String): Pair<Map<String, String>, String> {
        val lines = text.replace("\r\n", "\n").split("\n")
        if (lines.firstOrNull() != "---") return emptyMap<String, String>() to text
        val end = lines.drop(1).indexOf("---")
        if (end < 0) return emptyMap<String, String>() to text
        val meta = LinkedHashMap<String, String>()
        for (i in 1..end) {
            val line = lines[i]
            val idx = line.indexOf(": ")
            if (idx > 0) meta[line.substring(0, idx).trim()] = line.substring(idx + 2).trim()
        }
        val body = lines.drop(end + 2).joinToString("\n")
        return meta to body
    }

    /** Blocs du corps (frontmatter déjà retiré). Les lignes vides séparent les blocs. */
    fun parseBlocks(body: String): List<MdBlock> {
        val lines = body.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MdBlock>()
        val paragraph = mutableListOf<String>()
        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MdBlock.Paragraph(paragraph.joinToString(" "))
                paragraph.clear()
            }
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> { flushParagraph(); i++ }
                trimmed == "---" -> { flushParagraph(); blocks += MdBlock.Divider; i++ }
                trimmed.startsWith(FENCE) -> {
                    flushParagraph()
                    val code = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith(FENCE)) { code += lines[i]; i++ }
                    if (i < lines.size) i++
                    blocks += MdBlock.CodeBlock(code.joinToString("\n"))
                }
                headingRegex.matches(trimmed) -> {
                    flushParagraph()
                    val m = headingRegex.matchEntire(trimmed)!!
                    blocks += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2])
                    i++
                }
                trimmed.startsWith(">") -> {
                    flushParagraph()
                    val quote = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quote += lines[i].trim().removePrefix(">").trim()
                        i++
                    }
                    blocks += MdBlock.Quote(quote.joinToString(" "))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flushParagraph()
                    val items = mutableListOf<String>()
                    while (i < lines.size) {
                        val t = lines[i].trim()
                        if (t.startsWith("- ") || t.startsWith("* ")) { items += t.substring(2); i++ } else break
                    }
                    blocks += MdBlock.BulletList(items, ordered = false)
                }
                orderedRegex.matches(trimmed) -> {
                    flushParagraph()
                    val items = mutableListOf<String>()
                    while (i < lines.size && orderedRegex.matches(lines[i].trim())) {
                        items += orderedRegex.matchEntire(lines[i].trim())!!.groupValues[1]
                        i++
                    }
                    blocks += MdBlock.BulletList(items, ordered = true)
                }
                trimmed.startsWith("|") -> {
                    flushParagraph()
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) { tableLines += lines[i].trim(); i++ }
                    val rows = tableLines.map { splitRow(it) }
                    val isSeparator = rows.size >= 2 && rows[1].isNotEmpty() && rows[1].all { separatorCellRegex.matches(it) }
                    if (isSeparator) {
                        blocks += MdBlock.Table(rows[0], rows.drop(2))
                    } else {
                        tableLines.forEach { paragraph += it }
                        flushParagraph()
                    }
                }
                else -> { paragraph += trimmed; i++ }
            }
        }
        flushParagraph()
        return blocks
    }

    /** Découpe une ligne de tableau en respectant les pipes échappés (\|). */
    private fun splitRow(line: String): List<String> =
        line.removePrefix("|").removeSuffix("|")
            .replace("\\|", PIPE_TOKEN)
            .split("|")
            .map { it.trim().replace(PIPE_TOKEN, "|") }

    /** Segments inline (gras, italique, code, liens) — pas d'imbrication (sous-ensemble documenté). */
    fun parseInline(text: String): List<MdInline> {
        val result = mutableListOf<MdInline>()
        var last = 0
        for (m in inlineRegex.findAll(text)) {
            if (m.range.first > last) result += MdInline.Text(text.substring(last, m.range.first))
            val g = m.groupValues
            result += when {
                g[1].isNotEmpty() -> MdInline.Bold(g[1])
                g[2].isNotEmpty() -> MdInline.Italic(g[2])
                g[3].isNotEmpty() -> MdInline.Code(g[3])
                else -> MdInline.Link(g[4], g[5])
            }
            last = m.range.last + 1
        }
        if (last < text.length) result += MdInline.Text(text.substring(last))
        return result
    }

    /** Texte brut d'un bloc (recherche plein texte, résumé). */
    fun plainText(block: MdBlock): String = when (block) {
        is MdBlock.Heading -> block.text
        is MdBlock.Paragraph -> block.text
        is MdBlock.BulletList -> block.items.joinToString(" ")
        is MdBlock.Quote -> block.text
        is MdBlock.Table -> (block.header + block.rows.flatten()).joinToString(" ")
        is MdBlock.CodeBlock -> block.code
        MdBlock.Divider -> ""
    }
}