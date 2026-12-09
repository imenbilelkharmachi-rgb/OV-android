// MarkdownParserTest.kt
package com.ovigest.core.advice

import com.ovigest.core.advice.markdown.*
import org.junit.Assert.*
import org.junit.Test

class MarkdownParserTest {
    @Test fun frontmatter() {
        val (m, b) = MarkdownParser.parseFrontmatter("---\ntype: x\nid: a/b\n---\n\nHello")
        assertEquals("x", m["type"]); assertEquals("a/b", m["id"]); assertTrue(b.contains("Hello"))
    }
    @Test fun blocks() {
        val bs = MarkdownParser.parseBlocks("## Titre\n\nUn paragraphe.\n\n- a\n- b\n\n> note\n\n| h1 | h2 |\n| --- | --- |\n| 1 | 2 |")
        assertTrue(bs.any { it is MdBlock.Heading && it.level == 2 })
        assertTrue(bs.any { it is MdBlock.BulletList && !it.ordered && it.items.size == 2 })
        assertTrue(bs.any { it is MdBlock.Quote })
        assertTrue(bs.any { it is MdBlock.Table && it.rows.size == 1 })
    }
    @Test fun inline() {
        val segs = MarkdownParser.parseInline("gras **bold** et *it* et [lien](../x/y.md)")
        assertTrue(segs.any { it is MdInline.Bold && it.text == "bold" })
        assertTrue(segs.any { it is MdInline.Italic })
        assertTrue(segs.any { it is MdInline.Link && it.target == "../x/y.md" })
    }
}