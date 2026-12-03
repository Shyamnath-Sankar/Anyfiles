package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocBlock
import com.example.data.model.DocTextAlign
import com.example.data.model.DocTextRun
import com.example.data.model.DocxDocModel
import com.example.ui.components.buildHighlightedText
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ReaderSurfaceColors
import com.example.ui.theme.readerColorsFor
import com.example.viewmodel.DocumentEditorUiState
import com.example.viewmodel.DocumentEditorViewModel

@Composable
fun DocxWorkspace(
    model: DocxDocModel,
    state: DocumentEditorUiState,
    viewModel: DocumentEditorViewModel,
    modifier: Modifier = Modifier
) {
    val readerColors = readerColorsFor(state.paperMode)
    val listState = rememberLazyListState()

    // Scroll to active search match when jumping
    val activeMatch = state.searchMatches.getOrNull(state.activeMatchCursor)
    LaunchedEffect(activeMatch) {
        if (activeMatch != null && activeMatch.unitIndex in model.blocks.indices) {
            listState.animateScrollToItem(activeMatch.unitIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(readerColors.canvas)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            val isLandscape = maxWidth > maxHeight
            val pageMaxWidth = if (isLandscape) 940.dp else 760.dp
            val outerPadH = if (isLandscape) 16.dp else 10.dp
            val outerPadV = if (isLandscape) 6.dp else 10.dp
            val innerPadH = if (isLandscape) 24.dp else 16.dp
            val effectivePageWidth = (maxWidth - outerPadH * 2).coerceAtMost(pageMaxWidth)
            val availableContentWidth = (effectivePageWidth - innerPadH * 2).coerceAtLeast(220.dp)
            val effectiveScale = state.fontScale * state.zoomScale

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = pageMaxWidth)
                    .padding(horizontal = outerPadH, vertical = outerPadV),
                shape = RoundedCornerShape(12.dp),
                color = readerColors.pageSurface,
                border = BorderStroke(1.dp, readerColors.rule),
                shadowElevation = 1.dp
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        horizontal = innerPadH,
                        vertical = if (isLandscape) 14.dp else 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(model.blocks, key = { _, b -> b.id }) { idx, block ->
                        if (state.isEditMode) {
                            EditableDocBlockCard(
                                block = block,
                                index = idx,
                                total = model.blocks.size,
                                fontScale = effectiveScale,
                                availableWidth = (availableContentWidth - 24.dp).coerceAtLeast(200.dp),
                                readerColors = readerColors,
                                onUpdate = { updated -> viewModel.updateDocxBlock(block.id, updated) },
                                onMoveUp = { viewModel.moveDocxBlock(block.id, -1) },
                                onMoveDown = { viewModel.moveDocxBlock(block.id, +1) },
                                onDelete = { viewModel.deleteDocxBlock(block.id) },
                                onAddTableRow = { viewModel.addDocxTableRow(block.id) },
                                onAddTableColumn = { viewModel.addDocxTableColumn(block.id) }
                            )
                        } else {
                            ReadOnlyDocBlockView(
                                block = block,
                                fontScale = effectiveScale,
                                availableWidth = availableContentWidth,
                                readerColors = readerColors,
                                searchQuery = state.searchQuery
                            )
                        }
                    }
                }
            }
        }

        if (state.isEditMode) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = { viewModel.addDocxBlock(DocBlock.Heading(level = 1, text = "New Heading")) },
                        label = { Text("+ H1") },
                        leadingIcon = { Icon(Icons.Filled.Title, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("docx_add_h1")
                    )
                    AssistChip(
                        onClick = { viewModel.addDocxBlock(DocBlock.Heading(level = 2, text = "Section Title")) },
                        label = { Text("+ H2") },
                        modifier = Modifier.testTag("docx_add_h2")
                    )
                    AssistChip(
                        onClick = { viewModel.addDocxBlock(DocBlock.Paragraph(text = "")) },
                        label = { Text("+ Paragraph") },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("docx_add_paragraph")
                    )
                    AssistChip(
                        onClick = { viewModel.addDocxBlock(DocBlock.BulletItem(text = "")) },
                        label = { Text("+ Bullet") },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("docx_add_bullet")
                    )
                    AssistChip(
                        onClick = { viewModel.addDocxBlock(DocBlock.TableBlock()) },
                        label = { Text("+ Table") },
                        leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("docx_add_table")
                    )
                }
            }
        }
    }
}

/**
 * Computes consistent per-column widths across ALL rows of a DOCX table so columns always align cleanly,
 * automatically stretching to fill available width in landscape and smoothly scrolling in portrait when wide.
 */
private fun computeAlignedTableColumnWidths(
    rows: List<List<String>>,
    availableWidth: Dp,
    scale: Float
): Pair<List<Dp>, Boolean> {
    val colCount = rows.maxOfOrNull { it.size } ?: 0
    if (colCount == 0) return emptyList<Dp>() to false

    val clampedScale = scale.coerceIn(0.8f, 2.2f)
    val minCol = 82.dp * clampedScale
    val maxCol = 230.dp * clampedScale

    val naturalWidths = List(colCount) { cIdx ->
        val maxChars = rows.maxOfOrNull { row ->
            row.getOrElse(cIdx) { "" }.trim().length
        } ?: 6
        val estDp = ((maxChars * 7.6f + 26f) * clampedScale).dp
        estDp.coerceIn(minCol, maxCol)
    }

    val totalNatural = naturalWidths.fold(0.dp) { acc, w -> acc + w }
    val innerAvailable = (availableWidth - 2.dp).coerceAtLeast(180.dp)

    return if (totalNatural <= innerAvailable && totalNatural > 0.dp) {
        // Fill full page width cleanly (especially nice in landscape or on 2-3 column tables)
        val ratio = innerAvailable.value / totalNatural.value
        naturalWidths.map { (it.value * ratio).dp } to false
    } else {
        naturalWidths to true
    }
}

@Composable
private fun ReadOnlyDocBlockView(
    block: DocBlock,
    fontScale: Float,
    availableWidth: Dp,
    readerColors: ReaderSurfaceColors,
    searchQuery: String
) {
    val highlightBg = Color(0xFFF6D56A)
    val highlightFg = Color(0xFF1B1A17)

    when (block) {
        is DocBlock.Heading -> {
            val baseSize = when (block.level) {
                1 -> 25f
                2 -> 20f
                else -> 17f
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = buildHighlightedText(block.text, searchQuery, highlightBg, highlightFg),
                    textAlign = block.alignment.toComposeAlign(),
                    style = TextStyle(
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (baseSize * fontScale).sp,
                        lineHeight = (baseSize * 1.28f * fontScale).sp,
                        color = readerColors.ink
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (block.level == 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = readerColors.rule)
                }
            }
        }
        is DocBlock.Paragraph -> {
            val styledText = remember(block.text, block.runs, block.isBold, block.isItalic, block.isUnderline, searchQuery) {
                buildRichDocText(
                    plainText = block.text,
                    runs = block.runs,
                    fallbackBold = block.isBold,
                    fallbackItalic = block.isItalic,
                    fallbackUnderline = block.isUnderline,
                    searchQuery = searchQuery,
                    highlightBg = highlightBg,
                    highlightFg = highlightFg
                )
            }
            Text(
                text = styledText,
                textAlign = block.alignment.toComposeAlign(),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = (15.5f * fontScale).sp,
                    lineHeight = (24f * fontScale).sp,
                    color = readerColors.ink
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        is DocBlock.BulletItem -> {
            val styledText = remember(block.text, block.runs, block.isBold, searchQuery) {
                buildRichDocText(
                    plainText = block.text,
                    runs = block.runs,
                    fallbackBold = block.isBold,
                    fallbackItalic = false,
                    fallbackUnderline = false,
                    searchQuery = searchQuery,
                    highlightBg = highlightBg,
                    highlightFg = highlightFg
                )
            }
            val startPad = (6 + block.indentLevel.coerceIn(0, 4) * 18).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = block.listMarker,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = styledText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = (15f * fontScale).sp,
                        lineHeight = (23f * fontScale).sp,
                        color = readerColors.ink
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        is DocBlock.TableBlock -> {
            val (colWidths, needsHorizontalScroll) = remember(block.rows, availableWidth, fontScale) {
                computeAlignedTableColumnWidths(block.rows, availableWidth, fontScale)
            }
            val colCount = colWidths.size
            if (colCount == 0) return

            val headerTint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
            val zebraTint = readerColors.canvas.copy(alpha = 0.45f)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (needsHorizontalScroll) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = null,
                            tint = readerColors.secondaryInk,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${block.rows.size}×$colCount table · Swipe horizontally",
                            style = MaterialTheme.typography.labelSmall,
                            color = readerColors.secondaryInk
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, readerColors.rule),
                    color = readerColors.pageSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (needsHorizontalScroll) {
                                Modifier.horizontalScroll(rememberScrollState())
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Column {
                        block.rows.forEachIndexed { rIdx, row ->
                            val isHeader = rIdx == 0 && block.hasHeaderRow
                            val rowBg = when {
                                isHeader -> headerTint
                                rIdx % 2 == 0 -> zebraTint
                                else -> Color.Transparent
                            }
                            Row(
                                modifier = Modifier
                                    .height(IntrinsicSize.Min)
                                    .background(rowBg)
                            ) {
                                for (cIdx in 0 until colCount) {
                                    val cell = row.getOrElse(cIdx) { "" }
                                    Box(
                                        modifier = Modifier
                                            .width(colWidths[cIdx])
                                            .fillMaxHeight()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = buildHighlightedText(cell, searchQuery, highlightBg, highlightFg),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = (13.5f * fontScale).sp,
                                                lineHeight = (19f * fontScale).sp,
                                                fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                                color = readerColors.ink
                                            )
                                        )
                                    }
                                    if (cIdx < colCount - 1) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .width(1.dp)
                                                .background(readerColors.rule)
                                        )
                                    }
                                }
                            }
                            if (rIdx < block.rows.lastIndex) {
                                HorizontalDivider(color = readerColors.rule)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditableDocBlockCard(
    block: DocBlock,
    index: Int,
    total: Int,
    fontScale: Float,
    availableWidth: Dp,
    readerColors: ReaderSurfaceColors,
    onUpdate: (DocBlock) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onAddTableRow: () -> Unit,
    onAddTableColumn: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = readerColors.canvas.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, readerColors.rule),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Block header controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val badge = when (block) {
                    is DocBlock.Heading -> "H${block.level}"
                    is DocBlock.Paragraph -> "PARAGRAPH"
                    is DocBlock.BulletItem -> "BULLET"
                    is DocBlock.TableBlock -> "TABLE"
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    when (block) {
                        is DocBlock.Heading -> {
                            TextButton(
                                onClick = {
                                    val nextLvl = if (block.level >= 3) 1 else block.level + 1
                                    onUpdate(block.copy(level = nextLvl))
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("Level H${block.level}", style = MaterialTheme.typography.labelSmall) }
                        }
                        is DocBlock.Paragraph -> {
                            IconButton(
                                onClick = { onUpdate(block.copy(isBold = !block.isBold, runs = emptyList())) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.FormatBold,
                                    contentDescription = "Bold",
                                    tint = if (block.isBold) MaterialTheme.colorScheme.primary else readerColors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onUpdate(block.copy(isItalic = !block.isItalic, runs = emptyList())) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.FormatItalic,
                                    contentDescription = "Italic",
                                    tint = if (block.isItalic) MaterialTheme.colorScheme.primary else readerColors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onUpdate(block.copy(isUnderline = !block.isUnderline, runs = emptyList())) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.FormatUnderlined,
                                    contentDescription = "Underline",
                                    tint = if (block.isUnderline) MaterialTheme.colorScheme.primary else readerColors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        is DocBlock.BulletItem -> {
                            IconButton(
                                onClick = { onUpdate(block.copy(isBold = !block.isBold, runs = emptyList())) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.FormatBold,
                                    contentDescription = "Bold",
                                    tint = if (block.isBold) MaterialTheme.colorScheme.primary else readerColors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        is DocBlock.TableBlock -> {
                            TextButton(onClick = onAddTableRow, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text("+ Row", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = onAddTableColumn, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text("+ Col", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMoveUp, enabled = index > 0, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onMoveDown, enabled = index < total - 1, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onDelete, enabled = total > 1, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete block",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Editable Body
            when (block) {
                is DocBlock.Heading -> {
                    val sz = when (block.level) {
                        1 -> 22f
                        2 -> 18f
                        else -> 16f
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = readerColors.pageSurface,
                        border = BorderStroke(1.dp, readerColors.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BasicTextField(
                            value = block.text,
                            onValueChange = { onUpdate(block.copy(text = it)) },
                            textStyle = TextStyle(
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = (sz * fontScale).sp,
                                color = readerColors.ink,
                                textAlign = block.alignment.toComposeAlign()
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            decorationBox = { inner ->
                                if (block.text.isEmpty()) {
                                    Text("Heading text…", color = readerColors.secondaryInk.copy(alpha = 0.5f))
                                }
                                inner()
                            }
                        )
                    }
                }
                is DocBlock.Paragraph -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = readerColors.pageSurface,
                        border = BorderStroke(1.dp, readerColors.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BasicTextField(
                            value = block.text,
                            onValueChange = { onUpdate(block.copy(text = it, runs = emptyList())) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = (15f * fontScale).sp,
                                color = readerColors.ink,
                                fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = if (block.isUnderline) TextDecoration.Underline else TextDecoration.None,
                                textAlign = block.alignment.toComposeAlign()
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            decorationBox = { inner ->
                                if (block.text.isEmpty()) {
                                    Text("Write paragraph…", color = readerColors.secondaryInk.copy(alpha = 0.5f))
                                }
                                inner()
                            }
                        )
                    }
                }
                is DocBlock.BulletItem -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = readerColors.pageSurface,
                        border = BorderStroke(1.dp, readerColors.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(block.listMarker, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            BasicTextField(
                                value = block.text,
                                onValueChange = { onUpdate(block.copy(text = it, runs = emptyList())) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = (15f * fontScale).sp,
                                    color = readerColors.ink,
                                    fontWeight = if (block.isBold) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (block.text.isEmpty()) {
                                        Text("List item…", color = readerColors.secondaryInk.copy(alpha = 0.5f))
                                    }
                                    inner()
                                }
                            )
                        }
                    }
                }
                is DocBlock.TableBlock -> {
                    val (colWidths, needsScroll) = remember(block.rows, availableWidth, fontScale) {
                        computeAlignedTableColumnWidths(block.rows, availableWidth, fontScale)
                    }
                    val colCount = colWidths.size
                    if (colCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = readerColors.pageSurface,
                            border = BorderStroke(1.dp, readerColors.rule),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (needsScroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                        ) {
                            Column {
                                block.rows.forEachIndexed { rIdx, row ->
                                    val isHeader = rIdx == 0
                                    Row(
                                        modifier = Modifier
                                            .height(IntrinsicSize.Min)
                                            .background(
                                                if (isHeader) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                                else Color.Transparent
                                            )
                                    ) {
                                        for (cIdx in 0 until colCount) {
                                            val cell = row.getOrElse(cIdx) { "" }
                                            Box(
                                                modifier = Modifier
                                                    .width(colWidths[cIdx])
                                                    .fillMaxHeight()
                                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                BasicTextField(
                                                    value = cell,
                                                    onValueChange = { newVal ->
                                                        val updatedRows = block.rows.mapIndexed { ri, r ->
                                                            if (ri == rIdx) {
                                                                List(colCount) { ci ->
                                                                    if (ci == cIdx) newVal else r.getOrElse(ci) { "" }
                                                                }
                                                            } else r
                                                        }
                                                        onUpdate(block.copy(rows = updatedRows))
                                                    },
                                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = (13f * fontScale).sp,
                                                        color = readerColors.ink,
                                                        fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal
                                                    ),
                                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                            if (cIdx < colCount - 1) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .width(1.dp)
                                                        .background(readerColors.rule)
                                                )
                                            }
                                        }
                                    }
                                    if (rIdx < block.rows.lastIndex) {
                                        HorizontalDivider(color = readerColors.rule)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DocTextAlign.toComposeAlign(): TextAlign = when (this) {
    DocTextAlign.START -> TextAlign.Start
    DocTextAlign.CENTER -> TextAlign.Center
    DocTextAlign.END -> TextAlign.End
    DocTextAlign.JUSTIFY -> TextAlign.Justify
}

private fun buildRichDocText(
    plainText: String,
    runs: List<DocTextRun>,
    fallbackBold: Boolean,
    fallbackItalic: Boolean,
    fallbackUnderline: Boolean,
    searchQuery: String,
    highlightBg: Color,
    highlightFg: Color
): AnnotatedString {
    val effectiveRuns = if (runs.isNotEmpty()) {
        runs
    } else {
        listOf(
            DocTextRun(
                text = plainText,
                isBold = fallbackBold,
                isItalic = fallbackItalic,
                isUnderline = fallbackUnderline
            )
        )
    }

    val fullText = effectiveRuns.joinToString("") { it.text }
    return buildAnnotatedString {
        append(fullText)
        var offset = 0
        for (run in effectiveRuns) {
            val len = run.text.length
            if (len > 0 && (run.isBold || run.isItalic || run.isUnderline || run.colorHex != null)) {
                val parsedColor = run.colorHex?.let { hex ->
                    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
                }
                // Avoid unreadable pure-black or pure-white overrides on paper modes
                val safeColor = parsedColor?.takeIf { c ->
                    val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
                    lum in 0.08f..0.82f
                } ?: Color.Unspecified
                addStyle(
                    SpanStyle(
                        fontWeight = if (run.isBold) FontWeight.Bold else null,
                        fontStyle = if (run.isItalic) FontStyle.Italic else null,
                        textDecoration = if (run.isUnderline) TextDecoration.Underline else null,
                        color = safeColor
                    ),
                    start = offset,
                    end = offset + len
                )
            }
            offset += len
        }
        val query = searchQuery.trim()
        if (query.isNotEmpty()) {
            val lowerText = fullText.lowercase()
            val lowerQuery = query.lowercase()
            var startIdx = 0
            while (startIdx < lowerText.length) {
                val found = lowerText.indexOf(lowerQuery, startIdx)
                if (found < 0) break
                addStyle(
                    SpanStyle(background = highlightBg, color = highlightFg, fontWeight = FontWeight.Bold),
                    start = found,
                    end = found + lowerQuery.length
                )
                startIdx = found + lowerQuery.length
            }
        }
    }
}
