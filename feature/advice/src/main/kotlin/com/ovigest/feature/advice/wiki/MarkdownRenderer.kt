package com.ovigest.feature.advice.wiki

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ovigest.core.advice.markdown.MarkdownParser
import com.ovigest.core.advice.markdown.MdBlock
import com.ovigest.core.advice.markdown.MdInline
import com.ovigest.feature.advice.AdviceDirection

/**
 * Rendu Compose du sous-ensemble Markdown du wiki (aucune dépendance externe).
 * Le sens d'écriture suit la langue de CONTENU (ar → RTL) via [AdviceDirection].
 * LOT ADVICE-MD : les blocs de CODE restent en LTR (chiffres, identifiants, extraits),
 * même quand le contenu est en arabe. Les liens sont délégués à [onLink].
 */
@Composable
fun MarkdownContent(
    blocks: List<MdBlock>,
    language: String,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AdviceDirection(language) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEach { block -> RenderBlock(block, language, onLink) }
        }
    }
}

@Composable
private fun RenderBlock(block: MdBlock, language: String, onLink: (String) -> Unit) {
    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Text(block.text, style = style, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
        is MdBlock.Paragraph -> InlineText(block.text, onLink, MaterialTheme.typography.bodyLarge)
        is MdBlock.Quote -> Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.padding(12.dp)) {
                InlineText(block.text, onLink, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        is MdBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { index, item ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        if (block.ordered) "${index + 1}." else "•",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(24.dp),
                    )
                    InlineText(item, onLink, MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
        is MdBlock.Table -> TableBlock(block, onLink)
        is MdBlock.CodeBlock -> Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    block.code,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        MdBlock.Divider -> HorizontalDivider()
    }
}

@Composable
private fun TableBlock(block: MdBlock.Table, onLink: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                block.header.forEach { cell ->
                    InlineText(cell, onLink, MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), bold = true)
                }
            }
            HorizontalDivider()
            block.rows.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cell -> InlineText(cell, onLink, MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun InlineText(
    text: String,
    onLink: (String) -> Unit,
    style: androidx.compose.ui.text.TextStyle,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val annotated = buildAnnotatedString {
        MarkdownParser.parseInline(text).forEach { seg ->
            when (seg) {
                is MdInline.Text -> append(seg.text)
                is MdInline.Bold -> withSpan(SpanStyle(fontWeight = FontWeight.Bold)) { append(seg.text) }
                is MdInline.Italic -> withSpan(SpanStyle(fontStyle = FontStyle.Italic)) { append(seg.text) }
                is MdInline.Code -> withSpan(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(seg.text) }
                is MdInline.Link -> {
                    pushStringAnnotation("LINK", seg.target)
                    withSpan(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) { append(seg.text) }
                    pop()
                }
            }
        }
    }
    ClickableText(
        text = annotated,
        style = style.copy(color = color, fontWeight = if (bold) FontWeight.Bold else style.fontWeight),
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations("LINK", offset, offset).firstOrNull()?.let { onLink(it.item) }
        },
    )
}

private inline fun AnnotatedString.Builder.withSpan(style: SpanStyle, block: AnnotatedString.Builder.() -> Unit) {
    pushStyle(style); block(); pop()
}