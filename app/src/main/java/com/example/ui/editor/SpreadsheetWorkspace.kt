package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CellTextAlign
import com.example.data.model.SheetData
import com.example.data.model.SortDirection
import com.example.data.model.SpreadsheetDocModel
import com.example.engine.ExcelNumberFormatter
import com.example.engine.FormulaEvaluator
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.UiFontFamily
import com.example.ui.theme.readerColorsFor
import com.example.viewmodel.DocumentEditorUiState
import com.example.viewmodel.DocumentEditorViewModel

@Composable
fun SpreadsheetWorkspace(
    model: SpreadsheetDocModel,
    state: DocumentEditorUiState,
    viewModel: DocumentEditorViewModel,
    modifier: Modifier = Modifier
) {
    val readerColors = readerColorsFor(state.paperMode)
    val sheet = model.activeSheet
    val horizontalScroll = rememberScrollState()
    val selectedCell = state.selectedCell

    var formulaBarText by remember { mutableStateOf("") }
    var showAddSheetDialog by remember { mutableStateOf(false) }
    var showRenameSheetDialog by remember { mutableStateOf(false) }

    LaunchedEffect(selectedCell, model.activeSheetIndex, sheet.rows) {
        formulaBarText = if (selectedCell != null) {
            sheet.rows.getOrNull(selectedCell.first)?.getOrNull(selectedCell.second).orEmpty()
        } else {
            ""
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(readerColors.canvas)
    ) {
        val isCompactHeight = maxHeight < 460.dp
        val rowNumWidth = (44.dp * state.zoomScale).coerceIn(36.dp, 76.dp)
        val baseCellHeight = ((if (isCompactHeight) 34.dp else 38.dp) * state.zoomScale).coerceIn(28.dp, 86.dp)
        val headerHeight = ((if (isCompactHeight) 28.dp else 32.dp) * state.zoomScale).coerceIn(26.dp, 60.dp)
        val effectiveTextScale = state.fontScale * state.zoomScale

        // Smart auto-fitted column widths that honor XLSX width hints and measure proportional text cleanly
        val columnWidths: List<Dp> = remember(sheet.rows, sheet.columnCount, sheet.columnWidthHints, sheet.cachedFormulaValues, state.zoomScale, maxWidth) {
            computeSmartSheetColumnWidths(
                sheet = sheet,
                zoomScale = state.zoomScale,
                availableGridWidth = (maxWidth - rowNumWidth).coerceAtLeast(200.dp)
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Formula & Cell Editor Bar (compact single-tier layout in landscape so maximum rows stay visible!)
            if (state.isEditMode || selectedCell != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = if (isCompactHeight) 4.dp else 7.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = selectedCell?.let { FormulaEvaluator.cellAddress(it.first, it.second) } ?: "—",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Functions,
                                contentDescription = "Formula",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = if (isCompactHeight) 6.dp else 8.dp)
                            ) {
                                BasicTextField(
                                    value = formulaBarText,
                                    onValueChange = { formulaBarText = it },
                                    enabled = selectedCell != null,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = MonoFontFamily,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("spreadsheet_formula_input"),
                                    decorationBox = { inner ->
                                        if (formulaBarText.isEmpty() && selectedCell == null) {
                                            Text(
                                                text = "Tap any cell to inspect or edit (=SUM, =AVG…)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        inner()
                                    }
                                )
                            }
                            if (selectedCell != null) {
                                IconButton(
                                    onClick = {
                                        viewModel.updateCell(selectedCell.first, selectedCell.second, formulaBarText)
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("spreadsheet_apply_cell")
                                ) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = "Apply cell edit",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Structural Edit Row/Column & Quick Formula Controls
                        if (state.isEditMode) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(
                                        horizontal = 10.dp,
                                        vertical = if (isCompactHeight) 3.dp else 5.dp
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = viewModel::addSpreadsheetRow,
                                    label = { Text("+ Row") },
                                    leadingIcon = { Icon(Icons.Filled.TableRows, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("sheet_add_row")
                                )
                                AssistChip(
                                    onClick = viewModel::addSpreadsheetColumn,
                                    label = { Text("+ Col") },
                                    leadingIcon = { Icon(Icons.Filled.ViewColumn, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    modifier = Modifier.testTag("sheet_add_col")
                                )
                                if (selectedCell != null) {
                                    AssistChip(
                                        onClick = {
                                            val colName = FormulaEvaluator.columnIndexToName(selectedCell.second)
                                            val endRow = (selectedCell.first).coerceAtLeast(1)
                                            val startRow = if (sheet.treatFirstRowAsHeader) 2 else 1
                                            formulaBarText = "=SUM(${colName}${startRow}:${colName}${endRow})"
                                        },
                                        label = { Text("=SUM") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            val colName = FormulaEvaluator.columnIndexToName(selectedCell.second)
                                            val endRow = (selectedCell.first).coerceAtLeast(1)
                                            val startRow = if (sheet.treatFirstRowAsHeader) 2 else 1
                                            formulaBarText = "=AVG(${colName}${startRow}:${colName}${endRow})"
                                        },
                                        label = { Text("=AVG") }
                                    )
                                }
                                if (selectedCell != null && sheet.rowCount > 1) {
                                    AssistChip(
                                        onClick = { viewModel.deleteSpreadsheetRow(selectedCell.first) },
                                        label = { Text("Del Row ${selectedCell.first + 1}") },
                                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    )
                                }
                                if (selectedCell != null && sheet.columnCount > 1) {
                                    AssistChip(
                                        onClick = { viewModel.deleteSpreadsheetColumn(selectedCell.second) },
                                        label = { Text("Del Col ${FormulaEvaluator.columnIndexToName(selectedCell.second)}") },
                                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                    )
                                }
                                FilterChip(
                                    selected = sheet.treatFirstRowAsHeader,
                                    onClick = viewModel::toggleHeaderRow,
                                    label = { Text("Row 1 Header") }
                                )
                            }
                        }
                    }
                }
            }

            // Sticky Column Header Strip (A, B, C...) with tap-to-sort and active column highlight
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(0.5.dp, readerColors.rule)
            ) {
                Box(
                    modifier = Modifier
                        .width(rowNumWidth)
                        .height(headerHeight)
                        .border(0.5.dp, readerColors.rule),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#",
                        style = MaterialTheme.typography.labelSmall,
                        color = readerColors.secondaryInk
                    )
                }
                Row(modifier = Modifier.horizontalScroll(horizontalScroll)) {
                    for (cIdx in 0 until sheet.columnCount) {
                        val isSortedCol = sheet.sortColumn == cIdx && sheet.sortDirection != SortDirection.NONE
                        val isActiveCol = selectedCell?.second == cIdx
                        val colBg = if (isActiveCol) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            Color.Transparent
                        }
                        Row(
                            modifier = Modifier
                                .width(columnWidths[cIdx])
                                .height(headerHeight)
                                .background(colBg)
                                .border(0.5.dp, readerColors.rule)
                                .clickable { viewModel.toggleColumnSort(cIdx) }
                                .padding(horizontal = 6.dp)
                                .testTag("sheet_col_header_$cIdx"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = FormulaEvaluator.columnIndexToName(cIdx),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSortedCol || isActiveCol) MaterialTheme.colorScheme.primary else readerColors.secondaryInk
                            )
                            if (isSortedCol) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Icon(
                                    imageVector = if (sheet.sortDirection == SortDirection.ASCENDING) {
                                        Icons.Filled.ArrowUpward
                                    } else {
                                        Icons.Filled.ArrowDownward
                                    },
                                    contentDescription = "Sorted",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Scrollable 2D Cell Grid
            val matchSet = remember(state.searchMatches, model.activeSheetIndex) {
                state.searchMatches
                    .filter { it.sheetIndex == model.activeSheetIndex }
                    .map { it.unitIndex to it.secondaryIndex }
                    .toSet()
            }
            val headerRowBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            val zebraRowBg = readerColors.canvas.copy(alpha = 0.35f)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                itemsIndexed(sheet.rows) { rIdx, row ->
                    val isHeaderRow = rIdx == 0 && sheet.treatFirstRowAsHeader
                    val isActiveRow = selectedCell?.first == rIdx
                    val rowBg = when {
                        isHeaderRow -> headerRowBg
                        rIdx % 2 == 0 -> zebraRowBg
                        else -> readerColors.pageSurface
                    }

                    // Dynamically size row height when cells contain multi-line breaks or long wrapped text
                    // so the row-number gutter and every cell in the row stay pixel-aligned
                    val maxLinesInRow = remember(row, columnWidths, effectiveTextScale) {
                        var lines = 1
                        for (cIdx in 0 until sheet.columnCount) {
                            val rawCell = row.getOrElse(cIdx) { "" }
                            if (rawCell.isEmpty()) continue
                            val explicitLines = rawCell.count { it == '\n' } + 1
                            if (explicitLines > lines) lines = explicitLines
                            val approxCharsPerLine = ((columnWidths[cIdx].value - 16f) / (7.2f * effectiveTextScale)).toInt().coerceAtLeast(6)
                            if (rawCell.length > approxCharsPerLine * 1.15f) {
                                val wrapped = ((rawCell.length + approxCharsPerLine - 1) / approxCharsPerLine).coerceAtMost(3)
                                if (wrapped > lines) lines = wrapped
                            }
                        }
                        lines.coerceIn(1, 3)
                    }
                    val rowHeight = if (maxLinesInRow == 1) {
                        baseCellHeight
                    } else {
                        (baseCellHeight + ((maxLinesInRow - 1) * 18f * effectiveTextScale).dp).coerceAtMost(132.dp)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                    ) {
                        // Row number gutter with active row highlight
                        Box(
                            modifier = Modifier
                                .width(rowNumWidth)
                                .height(rowHeight)
                                .background(
                                    if (isActiveRow) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
                                )
                                .border(0.5.dp, readerColors.rule),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${rIdx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isActiveRow) FontWeight.Bold else FontWeight.Normal,
                                color = if (isActiveRow) MaterialTheme.colorScheme.primary else readerColors.secondaryInk
                            )
                        }

                        // Row cells synchronized to horizontal scroll
                        Row(modifier = Modifier.horizontalScroll(horizontalScroll)) {
                            for (cIdx in 0 until sheet.columnCount) {
                                val raw = row.getOrElse(cIdx) { "" }
                                val displayValue = remember(raw, sheet.rows, rIdx, cIdx, sheet.cachedFormulaValues) {
                                    FormulaEvaluator.evaluateDisplayValue(
                                        rawValue = raw,
                                        rows = sheet.rows,
                                        rowIndex = rIdx,
                                        colIndex = cIdx,
                                        cachedValues = sheet.cachedFormulaValues
                                    )
                                }
                                val isSelected = selectedCell == (rIdx to cIdx)
                                val isMatch = (rIdx to cIdx) in matchSet
                                val isFormula = raw.trim().startsWith("=")
                                val isStyledBold = (rIdx to cIdx) in sheet.boldCells

                                // Honor explicit XLSX horizontal alignment first; otherwise match Google Sheets:
                                // Numbers, currencies, percentages, dates, and times -> Right; Booleans -> Center; Text -> Left.
                                val explicitAlign = sheet.cellAlignments[rIdx to cIdx] ?: CellTextAlign.AUTO
                                val resolvedAlign = when (explicitAlign) {
                                    CellTextAlign.START -> CellTextAlign.START
                                    CellTextAlign.CENTER -> CellTextAlign.CENTER
                                    CellTextAlign.END -> CellTextAlign.END
                                    CellTextAlign.AUTO -> when {
                                        isHeaderRow -> CellTextAlign.START
                                        ExcelNumberFormatter.looksBoolean(displayValue) -> CellTextAlign.CENTER
                                        ExcelNumberFormatter.shouldRightAlignByContent(displayValue) -> CellTextAlign.END
                                        else -> CellTextAlign.START
                                    }
                                }
                                val boxAlign = when (resolvedAlign) {
                                    CellTextAlign.END -> Alignment.CenterEnd
                                    CellTextAlign.CENTER -> Alignment.Center
                                    else -> Alignment.CenterStart
                                }
                                val textAlign = when (resolvedAlign) {
                                    CellTextAlign.END -> TextAlign.End
                                    CellTextAlign.CENTER -> TextAlign.Center
                                    else -> TextAlign.Start
                                }

                                val cellBg = when {
                                    isMatch -> Color(0x66F6D56A)
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else -> Color.Transparent
                                }
                                val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else readerColors.rule
                                val borderWidth = if (isSelected) 1.5.dp else 0.5.dp

                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[cIdx])
                                        .height(rowHeight)
                                        .background(cellBg)
                                        .border(borderWidth, borderColor)
                                        .clickable { viewModel.selectCell(rIdx, cIdx) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .testTag("cell_${rIdx}_${cIdx}"),
                                    contentAlignment = boxAlign
                                ) {
                                    Text(
                                        text = displayValue,
                                        textAlign = textAlign,
                                        style = TextStyle(
                                            fontFamily = UiFontFamily,
                                            fontFeatureSettings = "tnum",
                                            fontSize = (13f * effectiveTextScale).sp,
                                            lineHeight = (17.5f * effectiveTextScale).sp,
                                            fontWeight = if (isHeaderRow || isFormula || isStyledBold) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isFormula) MaterialTheme.colorScheme.primary else readerColors.ink
                                        ),
                                        maxLines = maxLinesInRow,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Sheet Switcher & Sheet Management Bar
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
                        .padding(
                            horizontal = 12.dp,
                            vertical = if (isCompactHeight) 3.dp else 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (model.isCsv) {
                        Text(
                            text = "${sheet.rowCount} rows · ${sheet.columnCount} columns · tap column letters to sort",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        model.sheets.forEachIndexed { idx, s ->
                            val active = idx == model.activeSheetIndex
                            FilterChip(
                                selected = active,
                                onClick = { viewModel.selectSheet(idx) },
                                label = { Text(s.name) },
                                modifier = Modifier.testTag("sheet_tab_$idx")
                            )
                        }
                        if (state.isEditMode) {
                            AssistChip(
                                onClick = { showAddSheetDialog = true },
                                label = { Text("Sheet") },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("sheet_add_tab")
                            )
                            IconButton(
                                onClick = viewModel::duplicateActiveSheet,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("sheet_duplicate_tab")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate sheet", modifier = Modifier.size(17.dp))
                            }
                            IconButton(
                                onClick = { showRenameSheetDialog = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Rename sheet", modifier = Modifier.size(17.dp))
                            }
                            if (model.sheets.size > 1) {
                                IconButton(
                                    onClick = viewModel::deleteActiveSheet,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete sheet",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheetDialog) {
        SheetNameDialog(
            title = "Add Sheet",
            initialName = "Sheet${model.sheets.size + 1}",
            onDismiss = { showAddSheetDialog = false },
            onConfirm = { name ->
                viewModel.addSheet(name)
                showAddSheetDialog = false
            }
        )
    }

    if (showRenameSheetDialog) {
        SheetNameDialog(
            title = "Rename Sheet",
            initialName = sheet.name,
            onDismiss = { showRenameSheetDialog = false },
            onConfirm = { name ->
                viewModel.renameActiveSheet(name)
                showRenameSheetDialog = false
            }
        )
    }
}

private fun computeSmartSheetColumnWidths(
    sheet: SheetData,
    zoomScale: Float,
    availableGridWidth: Dp
): List<Dp> {
    val colCount = sheet.columnCount
    if (colCount == 0) return emptyList()

    val minW = 74.dp * zoomScale
    val maxW = 260.dp * zoomScale
    val sampleRows = sheet.rows.take(150)

    val natural = List(colCount) { cIdx ->
        var maxLineLen = 4
        sampleRows.forEachIndexed { rIdx, row ->
            val raw = row.getOrElse(cIdx) { "" }
            if (raw.isNotEmpty()) {
                val text = if (raw.startsWith("=")) {
                    FormulaEvaluator.evaluateDisplayValue(
                        rawValue = raw,
                        rows = sheet.rows,
                        rowIndex = rIdx,
                        colIndex = cIdx,
                        cachedValues = sheet.cachedFormulaValues
                    )
                } else {
                    raw
                }
                val longestLine = text.lineSequence().maxOfOrNull { it.trim().length } ?: 0
                if (longestLine > maxLineLen) maxLineLen = longestLine
            }
        }
        val measuredDp = (maxLineLen * 7.4f + 26f) * zoomScale
        val xlsxHintDp = sheet.columnWidthHints[cIdx]?.let { hintChars ->
            (hintChars * 7.6f + 18f) * zoomScale
        }
        val combined = if (xlsxHintDp != null) {
            maxOf(measuredDp, xlsxHintDp.coerceAtMost(maxW.value))
        } else {
            measuredDp
        }
        combined.dp.coerceIn(minW, maxW)
    }

    // If all columns fit comfortably inside viewport at default zoom, gently expand to eliminate dead gap
    val total = natural.fold(0.dp) { acc, w -> acc + w }
    return if (zoomScale <= 1.05f && total > 0.dp && total < availableGridWidth && colCount <= 8) {
        val ratio = (availableGridWidth.value / total.value).coerceAtMost(1.38f)
        natural.map { (it.value * ratio).dp }
    } else {
        natural
    }
}

@Composable
private fun SheetNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Sheet name") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
