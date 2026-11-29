package com.example.ui.editor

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocBlock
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
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(10.dp),
                color = readerColors.pageSurface,
                border = BorderStroke(1.dp, readerColors.rule)
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val effectiveScale = state.fontScale * state.zoomScale
                    itemsIndexed(model.blocks, key = { _, b -> b.id }) { idx, block ->
                        if (state.isEditMode) {
                            EditableDocBlockCard(
                                block = block,
                                index = idx,
                                total = model.blocks.size,
                                fontScale = effectiveScale,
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
                        .padding(horizontal = 12.dp, vertical = 8.dp),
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

@Composable
private fun ReadOnlyDocBlockView(
    block: DocBlock,
    fontScale: Float,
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
            Column {
                Text(
                    text = buildHighlightedText(block.text, searchQuery, highlightBg, highlightFg),
                    style = TextStyle(
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (baseSize * fontScale).sp,
                        lineHeight = (baseSize * 1.28f * fontScale).sp,
                        color = readerColors.ink
                    )
                )
                if (block.level == 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = readerColors.rule)
                }
            }
        }
        is DocBlock.Paragraph -> {
            Text(
                text = buildHighlightedText(block.text, searchQuery, highlightBg, highlightFg),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = (15.5f * fontScale).sp,
                    lineHeight = (24f * fontScale).sp,
                    color = readerColors.ink,
                    fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (block.isUnderline) TextDecoration.Underline else TextDecoration.None
                )
            )
        }
        is DocBlock.BulletItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 1.dp)
                )
                Text(
                    text = buildHighlightedText(block.text, searchQuery, highlightBg, highlightFg),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = (15f * fontScale).sp,
                        lineHeight = (23f * fontScale).sp,
                        color = readerColors.ink,
                        fontWeight = if (block.isBold) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        is DocBlock.TableBlock -> {
            Surface(
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, readerColors.rule),
                color = readerColors.pageSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Column {
                    block.rows.forEachIndexed { rIdx, row ->
                        val isHeader = rIdx == 0
                        Row(
                            modifier = Modifier.background(
                                if (isHeader) readerColors.canvas else Color.Transparent
                            )
                        ) {
                            row.forEach { cell ->
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = (110f * fontScale.coerceIn(0.8f, 2.2f)).dp, max = (240f * fontScale.coerceIn(0.8f, 2.2f)).dp)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = buildHighlightedText(cell, searchQuery, highlightBg, highlightFg),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = (13.5f * fontScale).sp,
                                            fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                            color = readerColors.ink
                                        )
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

@Composable
private fun EditableDocBlockCard(
    block: DocBlock,
    index: Int,
    total: Int,
    fontScale: Float,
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
                                onClick = { onUpdate(block.copy(isBold = !block.isBold)) },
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
                                onClick = { onUpdate(block.copy(isItalic = !block.isItalic)) },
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
                                onClick = { onUpdate(block.copy(isUnderline = !block.isUnderline)) },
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
                                onClick = { onUpdate(block.copy(isBold = !block.isBold)) },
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
                    BasicTextField(
                        value = block.text,
                        onValueChange = { onUpdate(block.copy(text = it)) },
                        textStyle = TextStyle(
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = (sz * fontScale).sp,
                            color = readerColors.ink
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is DocBlock.Paragraph -> {
                    BasicTextField(
                        value = block.text,
                        onValueChange = { onUpdate(block.copy(text = it)) },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = (15f * fontScale).sp,
                            color = readerColors.ink,
                            fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = if (block.isUnderline) TextDecoration.Underline else TextDecoration.None
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is DocBlock.BulletItem -> {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        BasicTextField(
                            value = block.text,
                            onValueChange = { onUpdate(block.copy(text = it)) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = (15f * fontScale).sp,
                                color = readerColors.ink,
                                fontWeight = if (block.isBold) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is DocBlock.TableBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        block.rows.forEachIndexed { rIdx, row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEachIndexed { cIdx, cell ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = readerColors.pageSurface,
                                        border = BorderStroke(1.dp, readerColors.rule),
                                        modifier = Modifier.width(120.dp)
                                    ) {
                                        BasicTextField(
                                            value = cell,
                                            onValueChange = { newVal ->
                                                val updatedRows = block.rows.mapIndexed { ri, r ->
                                                    if (ri == rIdx) {
                                                        r.mapIndexed { ci, old -> if (ci == cIdx) newVal else old }
                                                    } else r
                                                }
                                                onUpdate(block.copy(rows = updatedRows))
                                            },
                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                color = readerColors.ink,
                                                fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier.padding(8.dp)
                                        )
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
