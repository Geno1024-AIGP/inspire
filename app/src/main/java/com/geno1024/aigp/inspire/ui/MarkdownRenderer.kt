@file:Suppress("DEPRECATION")

package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.markdown.BlockMarkdown
import com.geno1024.aigp.inspire.core.markdown.InlineMarkdown
import com.geno1024.aigp.inspire.core.markdown.parseMarkdown
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val InlineCodeFontScale = 0.85f

@Composable
fun MarkdownMessage(
    content: String,
    modifier: Modifier = Modifier,
    baseStyle: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    val blocks = remember(content) { parseMarkdown(content) }
    val uriHandler = LocalUriHandler.current
    val onLinkClick: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }
    SelectionContainer {
        Column(modifier = modifier.fillMaxWidth()) {
            for (block in blocks) {
                BlockContent(block, baseStyle, onLinkClick)
            }
        }
    }
}

@Composable
private fun BlockContent(
    block: BlockMarkdown,
    baseStyle: TextStyle,
    onLinkClick: (String) -> Unit,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    when (block) {
        is BlockMarkdown.Heading -> {
            val (style, padding) = when (block.hLevel) {
                1 -> MaterialTheme.typography.headlineSmall to 6.dp
                2 -> MaterialTheme.typography.titleLarge to 5.dp
                3 -> MaterialTheme.typography.titleMedium to 4.dp
                4 -> MaterialTheme.typography.titleSmall to 3.dp
                5 -> MaterialTheme.typography.labelLarge to 2.dp
                else -> MaterialTheme.typography.labelLarge to 2.dp
            }
            InlineMarkdownNodes(
                nodes = block.content,
                style = style,
                modifier = Modifier.padding(vertical = padding),
                linkColor = linkColor,
                onLinkClick = onLinkClick,
            )
        }

        is BlockMarkdown.Paragraph -> InlineMarkdownNodes(
            nodes = block.content,
            style = baseStyle,
            modifier = Modifier.padding(vertical = 2.dp),
            linkColor = linkColor,
            onLinkClick = onLinkClick,
        )

        is BlockMarkdown.Bullet -> InlineMarkdownNodes(
            nodes = block.content,
            style = baseStyle,
            modifier = Modifier.padding(start = 12.dp + (block.level * 16).dp, top = 2.dp, bottom = 2.dp),
            linkColor = linkColor,
            prefix = "•  ",
            onLinkClick = onLinkClick,
        )

        is BlockMarkdown.Ordered -> InlineMarkdownNodes(
            nodes = block.content,
            style = baseStyle,
            modifier = Modifier.padding(start = 12.dp + (block.level * 16).dp, top = 2.dp, bottom = 2.dp),
            linkColor = linkColor,
            prefix = "${block.num}.  ",
            onLinkClick = onLinkClick,
        )

        is BlockMarkdown.Task -> InlineMarkdownNodes(
            nodes = block.content,
            style = baseStyle,
            modifier = Modifier.padding(start = 12.dp + (block.level * 16).dp, top = 2.dp, bottom = 2.dp),
            linkColor = linkColor,
            prefix = if (block.checked) "☑  " else "☐  ",
            onLinkClick = onLinkClick,
        )

        is BlockMarkdown.Quote -> InlineMarkdownNodes(
            nodes = block.content,
            style = baseStyle,
            modifier = Modifier
                .padding(start = 12.dp, top = 2.dp, bottom = 2.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    RoundedCornerShape(4.dp),
                )
                .padding(8.dp),
            linkColor = linkColor,
            onLinkClick = onLinkClick,
        )

        is BlockMarkdown.CodeFence -> CodeBlockRenderer(block.code, block.lang)
        is BlockMarkdown.Table -> TableRenderer(block, onLinkClick)
        is BlockMarkdown.Hr -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        BlockMarkdown.Blank -> Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun InlineMarkdownNodes(
    nodes: List<InlineMarkdown>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    linkColor: androidx.compose.ui.graphics.Color? = null,
    prefix: String? = null,
    onLinkClick: (String) -> Unit = {},
) {
    val baseFontSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 14.sp
    val codeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = baseFontSize * InlineCodeFontScale,
        background = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
    val annotated = remember(nodes, prefix, linkColor, codeStyle, onLinkClick) {
        buildAnnotatedString {
            if (prefix != null) append(prefix)
            appendInline(nodes, linkColor, codeStyle, onLinkClick)
        }
    }
    Text(
        annotated,
        style = style,
        modifier = modifier,
    )
}

private fun AnnotatedString.Builder.appendInline(
    nodes: List<InlineMarkdown>,
    linkColor: androidx.compose.ui.graphics.Color?,
    codeStyle: SpanStyle,
    onLinkClick: (String) -> Unit,
) {
    for (node in nodes) {
        when (node) {
            is InlineMarkdown.Text -> append(node.text)
            is InlineMarkdown.Code -> withStyle(codeStyle) { append(node.text) }
            is InlineMarkdown.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInline(node.children, linkColor, codeStyle, onLinkClick)
            }
            is InlineMarkdown.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInline(node.children, linkColor, codeStyle, onLinkClick)
            }
            is InlineMarkdown.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInline(node.children, linkColor, codeStyle, onLinkClick)
            }
            is InlineMarkdown.Link -> {
                val start = length
                appendInline(node.children, linkColor, codeStyle, onLinkClick)
                if (node.url.isNotEmpty()) {
                    val linkStyle = if (linkColor != null) SpanStyle(color = linkColor) else null
                    addLink(
                        LinkAnnotation.Url(
                            node.url,
                            TextLinkStyles(style = linkStyle),
                            linkInteractionListener = LinkInteractionListener { onLinkClick(node.url) },
                        ),
                        start,
                        length,
                    )
                }
            }
            is InlineMarkdown.Image -> append(node.alt)
        }
    }
}

@Composable
private fun CodeBlockRenderer(code: String, lang: String) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                RoundedCornerShape(8.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lang.isNotEmpty()) {
                Text(
                    lang,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            val label = if (copied) stringResource(R.string.copied) else stringResource(R.string.copy_message)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (copied) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                        RoundedCornerShape(4.dp),
                    )
                    .clickable {
                        clipboardManager.setText(AnnotatedString(code))
                        copied = true
                        scope.launch {
                            delay(1500)
                            copied = false
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                highlightCode(code, MaterialTheme.colorScheme),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun TableRenderer(table: BlockMarkdown.Table, onLinkClick: (String) -> Unit) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val colCount = (listOf(table.headers.size) + table.rows.map { it.size }).maxOrNull()?.coerceAtLeast(1) ?: 1
    val headerBg = MaterialTheme.colorScheme.surfaceVariant
    val cellBg = MaterialTheme.colorScheme.surface

    val colWidths = remember(table, colCount) {
        FloatArray(colCount) { c ->
            var maxLen = table.headers.getOrNull(c)?.sumOf { it.plainLength } ?: 0
            for (r in table.rows) maxLen = maxOf(maxLen, r.getOrNull(c)?.sumOf { it.plainLength } ?: 0)
            (maxLen + 4).coerceAtLeast(8) * 8f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(borderColor)
            .padding(1.dp),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(end = 8.dp),
        ) {
            Column {
                Row {
                    for ((i, header) in table.headers.withIndex()) {
                        Box(
                            modifier = Modifier
                                .width(colWidths[i].dp)
                                .background(headerBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            InlineMarkdownNodes(
                                nodes = header,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                linkColor = MaterialTheme.colorScheme.primary,
                                onLinkClick = onLinkClick,
                            )
                        }
                    }
                    repeat(colCount - table.headers.size) {
                        Box(
                            modifier = Modifier
                                .width(colWidths[(table.headers.size + it) % colCount].dp)
                                .background(headerBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                for (row in table.rows) {
                    Row {
                        for ((c, cell) in row.withIndex()) {
                            Box(
                                modifier = Modifier
                                    .width(colWidths[c].dp)
                                    .background(cellBg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                InlineMarkdownNodes(
                                    nodes = cell,
                                    style = MaterialTheme.typography.bodySmall,
                                    linkColor = MaterialTheme.colorScheme.primary,
                                    onLinkClick = onLinkClick,
                                )
                            }
                        }
                        repeat(colCount - row.size) {
                            Box(
                                modifier = Modifier
                                    .width(colWidths[(row.size + it) % colCount].dp)
                                    .background(cellBg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun highlightCode(
    code: String,
    colorScheme: androidx.compose.material3.ColorScheme,
): AnnotatedString {
    val keyword = setOf(
        "abstract", "as", "async", "await", "break", "by", "catch", "class", "companion",
        "const", "constructor", "continue", "data", "def", "do", "else", "enum", "extern",
        "false", "finally", "float", "for", "fn", "from", "fun", "if", "impl", "import",
        "in", "init", "include", "int", "interface", "internal", "is", "lambda", "lateinit",
        "let", "match", "namespace", "new", "null", "object", "open", "override", "package",
        "private", "protected", "public", "return", "sealed", "Self", "static", "string",
        "struct", "super", "suspend", "this", "throw", "trait", "true", "try", "typealias",
        "using", "val", "var", "void", "when", "while", "with", "yield",
    )
    val stringColor = colorScheme.tertiary
    val keywordColor = colorScheme.primary
    val commentColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val typeColor = colorScheme.secondary

    val builder = AnnotatedString.Builder()
    var i = 0
    val n = code.length
    while (i < n) {
        val ch = code[i]
        if (ch == '"' || ch == '\'') {
            val quote = ch
            val start = i
            i++
            while (i < n && code[i] != quote) {
                if (code[i] == '\\' && i + 1 < n) i++
                i++
            }
            i++
            builder.withStyle(SpanStyle(color = stringColor)) {
                append(code, start, i.coerceAtMost(n))
            }
        } else if (ch == '/' && i + 1 < n && (code[i + 1] == '/' || code[i + 1] == '*')) {
            val start = i
            val isBlock = code[i + 1] == '*'
            i += 2
            if (isBlock) {
                while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) i++
                i += 2
            } else {
                while (i < n && code[i] != '\n') i++
            }
            builder.withStyle(SpanStyle(color = commentColor)) {
                append(code, start, i.coerceAtMost(n))
            }
        } else if (ch == '#' || ch == '@') {
            val start = i
            i++
            while (i < n && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '-')) i++
            builder.withStyle(SpanStyle(color = typeColor)) {
                append(code, start, i.coerceAtMost(n))
            }
        } else if (ch.isLetter() || ch == '_') {
            val start = i
            i++
            while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
            val word = code.substring(start, i)
            if (keyword.contains(word)) {
                builder.withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Bold)) {
                    append(word)
                }
            } else if (word.firstOrNull()?.isUpperCase() == true) {
                builder.withStyle(SpanStyle(color = typeColor)) { append(word) }
            } else {
                builder.append(word)
            }
        } else if (ch.isDigit()) {
            val start = i
            i++
            while (i < n && (code[i].isDigit() || code[i] == '.')) i++
            builder.withStyle(SpanStyle(color = colorScheme.tertiary)) {
                append(code, start, i.coerceAtMost(n))
            }
        } else {
            builder.append(ch)
            i++
        }
    }
    return builder.toAnnotatedString()
}
