// knowledge/KnowledgeMarkdownTest.kt
package com.ovigest.core.advice.knowledge
import org.junit.Assert.*
import org.junit.Test
class KnowledgeMarkdownTest {
    @Test fun parseRoundtrip() {
        val md = """---
type: knowledge
lang: fr
scope: health
---

# Dictionary

| key | text |
| --- | --- |
| th_x | Thème X |

# Templates

## health.fam

### title
Titre {a}

### body
Ligne 1
Ligne 2
"""
        val f = KnowledgeMarkdown.parse(md, "fr", "health")
        assertEquals("Thème X", f.dict["th_x"])
        assertEquals("Titre {a}", f.templates["health.fam"]!!.t)
        assertEquals("Ligne 1\nLigne 2", f.templates["health.fam"]!!.b)
    }
}