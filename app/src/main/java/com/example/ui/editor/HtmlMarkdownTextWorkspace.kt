package com.example.ui.editor

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.DocumentFormat
import com.example.data.model.ReaderPaperMode
import com.example.data.model.TextCodeDocModel
import com.example.ui.components.buildHighlightedText
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ReaderSurfaceColors
import com.example.ui.theme.readerColorsFor
import com.example.viewmodel.DocumentEditorUiState
import com.example.viewmodel.DocumentEditorViewModel
import kotlin.math.roundToInt

@Composable
fun HtmlMarkdownTextWorkspace(
    model: TextCodeDocModel,
    state: DocumentEditorUiState,
    viewModel: DocumentEditorViewModel,
    modifier: Modifier = Modifier
) {
    val readerColors = readerColorsFor(state.paperMode)
    val effectiveScale = state.fontScale * state.zoomScale
    val supportsPreview = !model.isBinaryPreview &&
        (model.format == DocumentFormat.HTML || model.format == DocumentFormat.MARKDOWN)

    var showSourceInReadMode by remember(model.format) { mutableStateOf(false) }
    val showingEditor = state.isEditMode && !model.isBinaryPreview
    val showingPreview = supportsPreview && !showingEditor && !showSourceInReadMode

    val lines = remember(model.content) { model.content.split("\n") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(readerColors.canvas)
    ) {
        // Binary info banner if file is non-text
        if (model.isBinaryPreview) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Binary file inspector (read-only hex preview)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Preview / Source toggle bar for HTML & Markdown when reading
        if (supportsPreview && !showingEditor) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showSourceInReadMode,
                        onClick = { showSourceInReadMode = false },
                        label = { Text(if (model.format == DocumentFormat.HTML) "Rendered HTML" else "Preview") },
                        leadingIcon = {
                            Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("text_mode_preview")
                    )
                    FilterChip(
                        selected = showSourceInReadMode,
                        onClick = { showSourceInReadMode = true },
                        label = { Text("Source") },
                        leadingIcon = {
                            Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("text_mode_source")
                    )
                }
            }
        }

        // Main content body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                showingEditor -> {
                    SourceCodeEditorPane(
                        content = model.content,
                        effectiveScale = effectiveScale,
                        readerColors = readerColors,
                        onContentChange = viewModel::updateTextCodeContent
                    )
                }
                showingPreview && model.format == DocumentFormat.HTML -> {
                    HtmlSafePreviewPane(
                        htmlContent = model.content,
                        paperMode = state.paperMode,
                        effectiveScale = effectiveScale
                    )
                }
                showingPreview && model.format == DocumentFormat.MARKDOWN -> {
                    MarkdownNativePreviewPane(
                        markdown = model.content,
                        effectiveScale = effectiveScale,
                        readerColors = readerColors,
                        searchQuery = state.searchQuery
                    )
                }
                else -> {
                    ReadOnlyLineNumberedPane(
                        lines = lines,
                        effectiveScale = effectiveScale,
                        readerColors = readerColors,
                        searchQuery = state.searchQuery,
                        activeMatchLine = state.searchMatches.getOrNull(state.activeMatchCursor)?.unitIndex
                    )
                }
            }
        }

        // Quick snippet bar while editing HTML or Markdown, or compact status bar otherwise
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            if (showingEditor && (model.format == DocumentFormat.HTML || model.format == DocumentFormat.MARKDOWN)) {
                val snippets = remember(model.format) {
                    if (model.format == DocumentFormat.HTML) {
                        listOf(
                            "<h1>" to "\n<h1>Heading</h1>",
                            "<p>" to "\n<p>Paragraph text</p>",
                            "<a>" to "<a href=\"https://\">Link</a>",
                            "<div>" to "\n<div>\n  \n</div>",
                            "<ul>" to "\n<ul>\n  <li>Item</li>\n</ul>",
                            "<b>" to "<strong>bold</strong>"
                        )
                    } else {
                        listOf(
                            "# H1" to "\n# Heading\n",
                            "## H2" to "\n## Section\n",
                            "Bold" to "**bold**",
                            "Italic" to "*italic*",
                            "Code" to "`code`",
                            "List" to "\n- Item",
                            "Quote" to "\n> Quote",
                            "Link" to "[title](https://)"
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    snippets.forEach { (label, snippet) ->
                        AssistChip(
                            onClick = { viewModel.updateTextCodeContent(model.content + snippet) },
                            label = { Text(label) }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${lines.size} ${if (lines.size == 1) "line" else "lines"} · ${model.content.length} chars",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = model.format.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceCodeEditorPane(
    content: String,
    effectiveScale: Float,
    readerColors: ReaderSurfaceColors,
    onContentChange: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 820.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(10.dp),
        color = readerColors.pageSurface,
        border = BorderStroke(1.dp, readerColors.rule)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BasicTextField(
                value = content,
                onValueChange = onContentChange,
                textStyle = TextStyle(
                    fontFamily = MonoFontFamily,
                    fontSize = (13.5f * effectiveScale).sp,
                    lineHeight = (20.5f * effectiveScale).sp,
                    color = readerColors.ink
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_code_editor_field"),
                decorationBox = { inner ->
                    if (content.isEmpty()) {
                        Text(
                            text = "Start typing…",
                            style = TextStyle(
                                fontFamily = MonoFontFamily,
                                fontSize = (13.5f * effectiveScale).sp,
                                color = readerColors.secondaryInk
                            )
                        )
                    }
                    inner()
                }
            )
        }
    }
}

@Composable
private fun ReadOnlyLineNumberedPane(
    lines: List<String>,
    effectiveScale: Float,
    readerColors: ReaderSurfaceColors,
    searchQuery: String,
    activeMatchLine: Int?
) {
    val listState = rememberLazyListState()
    val highlightBg = Color(0xFFF6D56A)
    val highlightFg = Color(0xFF1B1A17)

    LaunchedEffect(activeMatchLine) {
        if (activeMatchLine != null && activeMatchLine in lines.indices) {
            listState.animateScrollToItem(activeMatchLine)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 820.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(10.dp),
        color = readerColors.pageSurface,
        border = BorderStroke(1.dp, readerColors.rule)
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(lines) { idx, line ->
                val isMatchRow = activeMatchLine == idx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isMatchRow) Color(0x33F6D56A) else Color.Transparent,
                            RoundedCornerShape(4.dp)
                        )
                        .padding(vertical = 1.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = TextStyle(
                            fontFamily = MonoFontFamily,
                            fontSize = (11.5f * effectiveScale).sp,
                            color = readerColors.secondaryInk.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier.width((36 * effectiveScale.coerceAtMost(1.6f)).dp)
                    )
                    Text(
                        text = buildHighlightedText(line, searchQuery, highlightBg, highlightFg),
                        style = TextStyle(
                            fontFamily = MonoFontFamily,
                            fontSize = (13f * effectiveScale).sp,
                            lineHeight = (19.5f * effectiveScale).sp,
                            color = readerColors.ink
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlSafePreviewPane(
    htmlContent: String,
    paperMode: ReaderPaperMode,
    effectiveScale: Float
) {
    val bgHex = when (paperMode) {
        ReaderPaperMode.PAPER -> "#FFFFFF"
        ReaderPaperMode.SEPIA -> "#F6EFE0"
        ReaderPaperMode.NIGHT -> "#141820"
    }
    val fgHex = when (paperMode) {
        ReaderPaperMode.PAPER -> "#0F172A"
        ReaderPaperMode.SEPIA -> "#2D2318"
        ReaderPaperMode.NIGHT -> "#E2E8F0"
    }
    val wrappedHtml = remember(htmlContent, bgHex, fgHex) {
        val baseStyle = "<style>body{background:$bgHex;color:$fgHex;font-family:sans-serif;line-height:1.6;padding:16px;margin:0;word-wrap:break-word;}img,table{max-width:100%;height:auto;}pre,code{background:rgba(127,127,127,0.14);padding:2px 5px;border-radius:4px;}</style>"
        val headMatch = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(htmlContent)
        if (headMatch != null) {
            val insertAt = headMatch.range.last + 1
            htmlContent.substring(0, insertAt) + baseStyle + htmlContent.substring(insertAt)
        } else {
            "<!DOCTYPE html><html><head><meta charset=\"UTF-8\">$baseStyle</head><body>$htmlContent</body></html>"
        }
    }
    val textZoomPct = (100f * effectiveScale).roundToInt().coerceIn(70, 320)

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 820.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("html_webview_preview"),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    settings.textZoom = textZoomPct
                    loadDataWithBaseURL(null, wrappedHtml, "text/html", "UTF-8", null)
                }
            },
            update = { webView ->
                webView.settings.textZoom = textZoomPct
                if (webView.tag != wrappedHtml) {
                    webView.tag = wrappedHtml
                    webView.loadDataWithBaseURL(null, wrappedHtml, "text/html", "UTF-8", null)
                }
            }
        )
    }
}

@Composable
private fun MarkdownNativePreviewPane(
    markdown: String,
    effectiveScale: Float,
    readerColors: ReaderSurfaceColors,
    searchQuery: String
) {
    val lines = remember(markdown) { markdown.split("\n") }
    val highlightBg = Color(0xFFF6D56A)
    val highlightFg = Color(0xFF1B1A17)
    val codeBg = readerColors.canvas

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 780.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(10.dp),
        color = readerColors.pageSurface,
        border = BorderStroke(1.dp, readerColors.rule)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .testTag("markdown_preview_pane"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            var inCodeFence = false
            val codeBuffer = StringBuilder()

            for (rawLine in lines) {
                val trimmed = rawLine.trim()
                if (trimmed.startsWith("```")) {
                    if (inCodeFence) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = codeBg,
                            border = BorderStroke(1.dp, readerColors.rule),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = codeBuffer.toString().trimEnd(),
                                style = TextStyle(
                                    fontFamily = MonoFontFamily,
                                    fontSize = (12.5f * effectiveScale).sp,
                                    lineHeight = (18.5f * effectiveScale).sp,
                                    color = readerColors.ink
                                ),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        codeBuffer.clear()
                        inCodeFence = false
                    } else {
                        inCodeFence = true
                    }
                    continue
                }

                if (inCodeFence) {
                    codeBuffer.append(rawLine).append('\n')
                    continue
                }

                when {
                    trimmed.isEmpty() -> Spacer(modifier = Modifier.height(4.dp))
                    trimmed == "---" || trimmed == "***" -> {
                        HorizontalDivider(color = readerColors.rule, modifier = Modifier.padding(vertical = 4.dp))
                    }
                    trimmed.startsWith("### ") -> {
                        Text(
                            text = formatMarkdownInline(trimmed.removePrefix("### "), searchQuery, highlightBg, highlightFg, codeBg),
                            style = TextStyle(
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = (17.5f * effectiveScale).sp,
                                color = readerColors.ink
                            )
                        )
                    }
                    trimmed.startsWith("## ") -> {
                        Text(
                            text = formatMarkdownInline(trimmed.removePrefix("## "), searchQuery, highlightBg, highlightFg, codeBg),
                            style = TextStyle(
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = (20.5f * effectiveScale).sp,
                                color = readerColors.ink
                            )
                        )
                    }
                    trimmed.startsWith("# ") -> {
                        Column {
                            Text(
                                text = formatMarkdownInline(trimmed.removePrefix("# "), searchQuery, highlightBg, highlightFg, codeBg),
                                style = TextStyle(
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (25f * effectiveScale).sp,
                                    color = readerColors.ink
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = readerColors.rule)
                        }
                    }
                    trimmed.startsWith("> ") -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(codeBg.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = formatMarkdownInline(trimmed.removePrefix("> "), searchQuery, highlightBg, highlightFg, codeBg),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = (14.5f * effectiveScale).sp,
                                    fontStyle = FontStyle.Italic,
                                    color = readerColors.secondaryInk
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") || trimmed.startsWith("- [ ] ") -> {
                        val checked = trimmed.startsWith("- [x] ", ignoreCase = true)
                        val body = trimmed.substring(6)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(start = 6.dp)
                        ) {
                            Text(
                                text = if (checked) "☑" else "☐",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = (15f * effectiveScale).sp
                            )
                            Text(
                                text = formatMarkdownInline(body, searchQuery, highlightBg, highlightFg, codeBg),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = (15f * effectiveScale).sp,
                                    lineHeight = (22.5f * effectiveScale).sp,
                                    color = readerColors.ink
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(start = 6.dp)
                        ) {
                            Text(
                                text = "•",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = (16f * effectiveScale).sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = formatMarkdownInline(trimmed.drop(2), searchQuery, highlightBg, highlightFg, codeBg),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = (15f * effectiveScale).sp,
                                    lineHeight = (22.5f * effectiveScale).sp,
                                    color = readerColors.ink
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = formatMarkdownInline(rawLine, searchQuery, highlightBg, highlightFg, codeBg),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = (15f * effectiveScale).sp,
                                lineHeight = (23f * effectiveScale).sp,
                                color = readerColors.ink
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun formatMarkdownInline(
    raw: String,
    searchQuery: String,
    highlightBg: Color,
    highlightFg: Color,
    codeBg: Color
): AnnotatedString {
    if (searchQuery.isNotBlank()) {
        return buildHighlightedText(raw, searchQuery, highlightBg, highlightFg)
    }
    return buildAnnotatedString {
        var i = 0
        while (i < raw.length) {
            when {
                raw.startsWith("**", i) -> {
                    val end = raw.indexOf("**", i + 2)
                    if (end > i + 2) {
                        val startOut = length
                        append(raw.substring(i + 2, end))
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), startOut, length)
                        i = end + 2
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                raw[i] == '`' -> {
                    val end = raw.indexOf('`', i + 1)
                    if (end > i + 1) {
                        val startOut = length
                        append(raw.substring(i + 1, end))
                        addStyle(
                            SpanStyle(fontFamily = MonoFontFamily, background = codeBg),
                            startOut,
                            length
                        )
                        i = end + 1
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                raw[i] == '*' -> {
                    val end = raw.indexOf('*', i + 1)
                    if (end > i + 1) {
                        val startOut = length
                        append(raw.substring(i + 1, end))
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), startOut, length)
                        i = end + 1
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                else -> {
                    append(raw[i])
                    i++
                }
            }
        }
    }
}
