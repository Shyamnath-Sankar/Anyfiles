package com.example.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.model.InkStroke
import com.example.data.model.NormalizedPoint
import com.example.data.model.PdfDocModel
import com.example.data.model.PdfPageSpec
import com.example.data.model.PdfTextBlock
import com.example.data.model.PdfTextNote
import com.example.data.model.ReaderPaperMode
import com.example.ui.theme.HighlightBlue
import com.example.ui.theme.HighlightGreen
import com.example.ui.theme.HighlightPink
import com.example.ui.theme.HighlightYellow
import com.example.ui.theme.PenInkBlack
import com.example.ui.theme.PenInkBlue
import com.example.ui.theme.PenInkCrimson
import com.example.ui.theme.PenInkEmerald
import com.example.ui.theme.readerColorsFor
import com.example.viewmodel.DocumentEditorUiState
import com.example.viewmodel.DocumentEditorViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

private enum class PdfTool { EDIT_TEXT, PAN, PEN, HIGHLIGHTER, NOTE }

@Composable
fun PdfWorkspace(
    model: PdfDocModel,
    state: DocumentEditorUiState,
    viewModel: DocumentEditorViewModel,
    modifier: Modifier = Modifier
) {
    val readerColors = readerColorsFor(state.paperMode)
    val pageIndex = state.currentUnitIndex.coerceIn(0, (model.pages.size - 1).coerceAtLeast(0))
    val currentPage = model.pages.getOrNull(pageIndex) ?: return

    var activeTool by remember(state.isEditMode) {
        mutableStateOf(
            if (state.isEditMode) {
                if (currentPage.isEditableTextPage) PdfTool.EDIT_TEXT else PdfTool.PEN
            } else {
                PdfTool.PAN
            }
        )
    }
    var activeTextBlockId by remember(state.isEditMode, pageIndex) { mutableStateOf<String?>(null) }
    var penColor by remember { mutableStateOf(PenInkCrimson) }
    var highlightColor by remember { mutableStateOf(HighlightYellow) }
    var strokeThick by remember { mutableStateOf(false) }

    var pendingNotePosition by remember { mutableStateOf<NormalizedPoint?>(null) }

    val pagerState = rememberPagerState(
        initialPage = pageIndex,
        pageCount = { model.pages.size.coerceAtLeast(1) }
    )

    // Sync pager swipes -> ViewModel currentUnitIndex
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                if (settled != state.currentUnitIndex && settled in model.pages.indices) {
                    activeTextBlockId = null
                    viewModel.setCurrentUnitIndex(settled)
                }
            }
    }

    // Sync ViewModel jumps (slider, prev/next buttons, search, bookmarks) -> HorizontalPager
    LaunchedEffect(pageIndex, model.pages.size) {
        val target = pageIndex.coerceIn(0, (model.pages.size - 1).coerceAtLeast(0))
        if (pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    val pdfColorFilter = remember(state.paperMode) {
        when (state.paperMode) {
            ReaderPaperMode.PAPER -> null
            ReaderPaperMode.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0f, 0f, 0f, 4f,
                        0f, 0.91f, 0f, 0f, 0f,
                        0f, 0f, 0.80f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            ReaderPaperMode.NIGHT -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.86f, 0f, 0f, 0f, 232f,
                        0f, -0.86f, 0f, 0f, 228f,
                        0f, 0f, -0.84f, 0f, 218f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    // Matching background/ink colors so inline PDF text edits blend invisibly into Paper, Sepia, and Night modes
    val pagePatchBg = when (state.paperMode) {
        ReaderPaperMode.PAPER -> Color.White
        ReaderPaperMode.SEPIA -> Color(0xFFF9E8CC)
        ReaderPaperMode.NIGHT -> Color(0xFF0D0904)
    }
    val pagePatchInk = when (state.paperMode) {
        ReaderPaperMode.PAPER -> Color(0xFF0F172A)
        ReaderPaperMode.SEPIA -> Color(0xFF2B2116)
        ReaderPaperMode.NIGHT -> Color(0xFFE2E8F0)
    }

    val canSwipePages = state.zoomScale <= 1.05f &&
        activeTextBlockId == null &&
        (!state.isEditMode || activeTool == PdfTool.PAN || activeTool == PdfTool.EDIT_TEXT)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(readerColors.canvas)
    ) {
        // Edit / Inline Text & Annotation Toolbar
        if (state.isEditMode) {
            PdfAnnotationToolbar(
                activeTool = activeTool,
                isEditableTextPage = currentPage.isEditableTextPage,
                hasDetectedBlocks = currentPage.textBlocks.isNotEmpty(),
                onSelectTool = { tool ->
                    if (tool != PdfTool.EDIT_TEXT) activeTextBlockId = null
                    activeTool = tool
                },
                penColor = penColor,
                onSelectPenColor = { penColor = it },
                highlightColor = highlightColor,
                onSelectHighlightColor = { highlightColor = it },
                strokeThick = strokeThick,
                onToggleStrokeWidth = { strokeThick = !strokeThick },
                onRotatePage = {
                    activeTextBlockId = null
                    viewModel.rotatePdfPage(pageIndex)
                },
                onAppendBlankPage = {
                    activeTextBlockId = null
                    viewModel.appendBlankPdfPage()
                },
                onClearAnnotations = { viewModel.clearPdfPageAnnotations(pageIndex) },
                onDeletePage = {
                    activeTextBlockId = null
                    viewModel.deletePdfPage(pageIndex)
                },
                canDeletePage = model.pages.size > 1
            )
        }

        // Horizontal-Swipeable Page Viewport with Direct In-Page Text Editing
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val baseWidth = (maxWidth - 28.dp).coerceAtLeast(240.dp).coerceAtMost(760.dp)
            val zoomedWidth = baseWidth * state.zoomScale

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = canSwipePages,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pdf_horizontal_pager")
            ) { idx ->
                val pageSpec = model.pages.getOrNull(idx) ?: return@HorizontalPager
                var renderedBitmap by remember(
                    pageSpec.id,
                    pageSpec.rotationDegrees,
                    model.sourceUriString
                ) {
                    mutableStateOf<Bitmap?>(null)
                }

                LaunchedEffect(
                    pageSpec.id,
                    pageSpec.rotationDegrees,
                    model.sourceUriString
                ) {
                    renderedBitmap = viewModel.renderPdfPage(pageSpec, targetWidthPx = 1180)
                }

                val pageHasSearchMatch = state.searchQuery.isNotBlank() &&
                    state.searchMatches.any { it.unitIndex == idx }

                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                val allowPanScroll = !state.isEditMode ||
                    activeTool == PdfTool.PAN ||
                    activeTool == PdfTool.EDIT_TEXT

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(vScroll, enabled = allowPanScroll)
                        .horizontalScroll(hScroll, enabled = state.zoomScale > 1.02f && allowPanScroll)
                        .padding(14.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val bmp = renderedBitmap
                    if (bmp == null) {
                        Surface(
                            modifier = Modifier
                                .width(baseWidth)
                                .aspectRatio(0.71f),
                            shape = RoundedCornerShape(8.dp),
                            color = readerColors.pageSurface,
                            border = BorderStroke(1.dp, readerColors.rule)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(strokeWidth = 2.5.dp)
                            }
                        }
                    } else {
                        val aspectRatio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.45f, 2.2f)
                        PdfInteractivePageSurface(
                            bitmap = bmp,
                            aspectRatio = aspectRatio,
                            pageSpec = pageSpec,
                            colorFilter = pdfColorFilter,
                            pagePatchBg = pagePatchBg,
                            pagePatchInk = pagePatchInk,
                            isEditMode = state.isEditMode,
                            activeTool = activeTool,
                            activeTextBlockId = if (idx == pageIndex) activeTextBlockId else null,
                            penColor = penColor,
                            highlightColor = highlightColor,
                            strokeThick = strokeThick,
                            hasSearchMatch = pageHasSearchMatch,
                            onSelectTextBlock = { blockId -> activeTextBlockId = blockId },
                            onCommitTextBlock = { blockId, updated ->
                                viewModel.updatePdfTextBlock(idx, blockId, updated)
                            },
                            onDeleteTextBlock = { blockId ->
                                activeTextBlockId = null
                                viewModel.deletePdfTextBlock(idx, blockId)
                            },
                            onTapEmptyPageInTextMode = { pt ->
                                if (activeTextBlockId != null) {
                                    // Tap outside active inline text field finishes editing it
                                    activeTextBlockId = null
                                } else if (pageSpec.isEditableTextPage) {
                                    // Drop cursor directly on the page to type new inline text
                                    val newId = viewModel.addPdfInlineTextBlock(idx, pt.x, pt.y)
                                    activeTextBlockId = newId
                                }
                            },
                            onCommitStroke = { stroke -> viewModel.addPdfStroke(idx, stroke) },
                            onTapAddNote = { pt -> pendingNotePosition = pt },
                            onRemoveNote = { noteId -> viewModel.deletePdfTextNote(idx, noteId) },
                            modifier = Modifier.width(zoomedWidth)
                        )
                    }
                }
            }
        }

        // Bottom Page Scrubber Bar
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
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { viewModel.setCurrentUnitIndex(pageIndex - 1) },
                    enabled = pageIndex > 0,
                    modifier = Modifier.testTag("pdf_prev_page")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                }

                if (model.pages.size > 1) {
                    Slider(
                        value = pageIndex.toFloat(),
                        onValueChange = { viewModel.setCurrentUnitIndex(it.roundToInt()) },
                        valueRange = 0f..(model.pages.lastIndex.toFloat()),
                        steps = (model.pages.size - 2).coerceAtLeast(0),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = if (currentPage.hasInlineTextEdits) "Edited directly on page" else "Single page",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "${pageIndex + 1} / ${model.pages.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                IconButton(
                    onClick = { viewModel.setCurrentUnitIndex(pageIndex + 1) },
                    enabled = pageIndex < model.pages.lastIndex,
                    modifier = Modifier.testTag("pdf_next_page")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                }
            }
        }
    }

    pendingNotePosition?.let { pos ->
        AddPdfNoteDialog(
            onDismiss = { pendingNotePosition = null },
            onConfirm = { text ->
                viewModel.addPdfTextNote(
                    pageIndex,
                    PdfTextNote(text = text, xRatio = pos.x, yRatio = pos.y)
                )
                pendingNotePosition = null
            }
        )
    }
}

@Composable
private fun PdfInteractivePageSurface(
    bitmap: Bitmap,
    aspectRatio: Float,
    pageSpec: PdfPageSpec,
    colorFilter: ColorFilter?,
    pagePatchBg: Color,
    pagePatchInk: Color,
    isEditMode: Boolean,
    activeTool: PdfTool,
    activeTextBlockId: String?,
    penColor: Color,
    highlightColor: Color,
    strokeThick: Boolean,
    hasSearchMatch: Boolean,
    onSelectTextBlock: (String?) -> Unit,
    onCommitTextBlock: (String, String) -> Unit,
    onDeleteTextBlock: (String) -> Unit,
    onTapEmptyPageInTextMode: (NormalizedPoint) -> Unit,
    onCommitStroke: (InkStroke) -> Unit,
    onTapAddNote: (NormalizedPoint) -> Unit,
    onRemoveNote: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDraftPoints = remember { mutableStateListOf<NormalizedPoint>() }
    val activeColor = if (activeTool == PdfTool.HIGHLIGHTER) highlightColor else penColor
    val widthRatio = when {
        activeTool == PdfTool.HIGHLIGHTER -> if (strokeThick) 0.042f else 0.026f
        else -> if (strokeThick) 0.011f else 0.0055f
    }

    val isInlineTextMode = isEditMode && activeTool == PdfTool.EDIT_TEXT

    Surface(
        modifier = modifier.aspectRatio(aspectRatio),
        shape = RoundedCornerShape(6.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(
            width = if (hasSearchMatch) 2.dp else 1.dp,
            color = if (hasSearchMatch) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val heightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            // 1. Base PDF Page Bitmap
            val emptyTapModifier = if (isInlineTextMode) {
                Modifier.pointerInput(pageSpec.id, activeTextBlockId, pageSpec.isEditableTextPage) {
                    detectTapGestures { offset ->
                        onTapEmptyPageInTextMode(
                            NormalizedPoint(
                                (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.03f, 0.85f),
                                (offset.y / size.height.coerceAtLeast(1)).coerceIn(0.03f, 0.90f)
                            )
                        )
                    }
                }
            } else {
                Modifier
            }

            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "PDF Page",
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .then(emptyTapModifier)
            )

            // 2. Direct In-Page Editable Text Layer (edits happen right ON the PDF page, zero popup dialog!)
            pageSpec.textBlocks.forEach { block ->
                val isFocused = isInlineTextMode && activeTextBlockId == block.id
                val shouldRenderOverlay = isFocused || block.isModified || block.isNewBlock || isInlineTextMode
                if (shouldRenderOverlay) {
                    InlinePdfTextBlockOverlay(
                        block = block,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        pagePatchBg = pagePatchBg,
                        pagePatchInk = pagePatchInk,
                        isInlineTextMode = isInlineTextMode,
                        isFocused = isFocused,
                        onTapBlock = { onSelectTextBlock(block.id) },
                        onCommit = { updated -> onCommitTextBlock(block.id, updated) },
                        onDone = { onSelectTextBlock(null) },
                        onDelete = { onDeleteTextBlock(block.id) }
                    )
                }
            }

            // 3. Vector Ink & Highlighter Overlay (on top of text layer so highlights mark edited text cleanly)
            val gestureModifier = when {
                isEditMode && (activeTool == PdfTool.PEN || activeTool == PdfTool.HIGHLIGHTER) -> {
                    Modifier.pointerInput(pageSpec.id, activeTool, activeColor, widthRatio) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                activeDraftPoints.clear()
                                activeDraftPoints.add(
                                    NormalizedPoint(
                                        (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                )
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pos = change.position
                                activeDraftPoints.add(
                                    NormalizedPoint(
                                        (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                )
                            },
                            onDragEnd = {
                                if (activeDraftPoints.isNotEmpty()) {
                                    onCommitStroke(
                                        InkStroke(
                                            points = activeDraftPoints.toList(),
                                            colorArgb = activeColor.toArgb().toLong() and 0xFFFFFFFFL,
                                            widthRatio = widthRatio,
                                            isHighlighter = activeTool == PdfTool.HIGHLIGHTER
                                        )
                                    )
                                    activeDraftPoints.clear()
                                }
                            },
                            onDragCancel = { activeDraftPoints.clear() }
                        )
                    }
                }
                isEditMode && activeTool == PdfTool.NOTE -> {
                    Modifier.pointerInput(pageSpec.id, activeTool) {
                        detectTapGestures { offset ->
                            onTapAddNote(
                                NormalizedPoint(
                                    (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.82f),
                                    (offset.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 0.85f)
                                )
                            )
                        }
                    }
                }
                else -> Modifier
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(gestureModifier)
            ) {
                val w = size.width
                val h = size.height
                for (stroke in pageSpec.strokes) {
                    drawNormalizedStroke(stroke, w, h)
                }
                if (activeDraftPoints.isNotEmpty()) {
                    drawNormalizedStroke(
                        InkStroke(
                            points = activeDraftPoints.toList(),
                            colorArgb = activeColor.toArgb().toLong() and 0xFFFFFFFFL,
                            widthRatio = widthRatio,
                            isHighlighter = activeTool == PdfTool.HIGHLIGHTER
                        ),
                        w,
                        h
                    )
                }
            }

            // 4. Text Notes Overlay
            pageSpec.notes.forEach { note ->
                val offsetX = (note.xRatio * widthPx).roundToInt()
                val offsetY = (note.yRatio * heightPx).roundToInt()
                Surface(
                    modifier = Modifier
                        .offset { IntOffset(offsetX, offsetY) }
                        .widthIn(max = 190.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFBF3D5),
                    border = BorderStroke(1.dp, Color(0xFFC7A758)),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = note.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF2C2217),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isEditMode) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove note",
                                tint = Color(0xFF7A5A16),
                                modifier = Modifier
                                    .size(15.dp)
                                    .clickable { onRemoveNote(note.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlinePdfTextBlockOverlay(
    block: PdfTextBlock,
    widthPx: Float,
    heightPx: Float,
    pagePatchBg: Color,
    pagePatchInk: Color,
    isInlineTextMode: Boolean,
    isFocused: Boolean,
    onTapBlock: () -> Unit,
    onCommit: (String) -> Unit,
    onDone: () -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val leftPx = (block.xRatio * widthPx).roundToInt().coerceAtLeast(0)
    val topPx = (block.yRatio * heightPx).roundToInt().coerceAtLeast(0)
    val origWidthDp = with(density) { (block.widthRatio * widthPx).toDp() }.coerceAtLeast(28.dp)
    val origHeightDp = with(density) { (block.heightRatio * heightPx).toDp() }.coerceAtLeast(14.dp)
    val maxWidthDp = with(density) { ((1f - block.xRatio - 0.02f).coerceAtLeast(0.18f) * widthPx).toDp() }
    val fontSizeSp = with(density) { (block.fontSizeRatio * widthPx).coerceIn(9f, 72f).toSp() }
    val primaryColor = MaterialTheme.colorScheme.primary

    if (isFocused) {
        var fieldValue by remember(block.id, block.text) {
            mutableStateOf(TextFieldValue(block.text, TextRange(block.text.length)))
        }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(block.id) {
            runCatching { focusRequester.requestFocus() }
        }

        // Smooth debounced commit so Undo/Redo/Save capture edits without cursor lag
        LaunchedEffect(fieldValue.text) {
            if (fieldValue.text != block.text) {
                delay(420)
                onCommit(fieldValue.text)
            }
        }

        DisposableEffect(block.id) {
            onDispose {
                if (fieldValue.text != block.text) {
                    onCommit(fieldValue.text)
                }
            }
        }

        Column(
            modifier = Modifier
                .zIndex(10f)
                .offset { IntOffset((leftPx - 3).coerceAtLeast(0), (topPx - 3).coerceAtLeast(0)) }
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = origWidthDp.coerceAtLeast(72.dp), max = maxWidthDp)
                    .defaultMinSize(minHeight = origHeightDp)
                    .background(pagePatchBg, RoundedCornerShape(4.dp))
                    .border(1.5.dp, primaryColor, RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { fieldValue = it },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.SansSerif,
                        fontSize = fontSizeSp,
                        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                        color = pagePatchInk
                    ),
                    cursorBrush = SolidColor(primaryColor),
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .testTag("pdf_inline_text_field"),
                    decorationBox = { inner ->
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = "Type text…",
                                style = TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = fontSizeSp,
                                    color = pagePatchInk.copy(alpha = 0.4f)
                                )
                            )
                        }
                        inner()
                    }
                )
            }

            // Compact inline micro-pill directly under the active text field (no modal dialog!)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 3.dp,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (fieldValue.text != block.text) onCommit(fieldValue.text)
                            onDone()
                        },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("pdf_inline_done_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Finish editing text",
                            tint = primaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("pdf_inline_delete_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Erase text",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    } else if (block.isModified || block.isNewBlock) {
        // Modified or added text rendered seamlessly right ON the PDF page
        Box(
            modifier = Modifier
                .zIndex(2f)
                .offset { IntOffset((leftPx - 2).coerceAtLeast(0), (topPx - 1).coerceAtLeast(0)) }
                .widthIn(min = origWidthDp + 4.dp, max = maxWidthDp)
                .defaultMinSize(minHeight = origHeightDp + 2.dp)
                .background(pagePatchBg, RoundedCornerShape(2.dp))
                .then(
                    if (isInlineTextMode) {
                        Modifier
                            .border(0.8.dp, primaryColor.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                            .clickable(onClick = onTapBlock)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 2.dp)
        ) {
            if (block.text.isNotEmpty()) {
                Text(
                    text = block.text,
                    style = TextStyle(
                        fontFamily = FontFamily.SansSerif,
                        fontSize = fontSizeSp,
                        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                        color = pagePatchInk
                    )
                )
            }
        }
    } else if (isInlineTextMode) {
        // Unmodified original PDF text: subtle translucent tap target right over the native PDF text
        Box(
            modifier = Modifier
                .zIndex(1f)
                .offset { IntOffset((leftPx - 2).coerceAtLeast(0), (topPx - 1).coerceAtLeast(0)) }
                .width(origWidthDp + 4.dp)
                .defaultMinSize(minHeight = origHeightDp + 2.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(primaryColor.copy(alpha = 0.08f))
                .border(0.75.dp, primaryColor.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
                .clickable(onClick = onTapBlock)
                .testTag("pdf_text_block_${block.id}")
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNormalizedStroke(
    stroke: InkStroke,
    width: Float,
    height: Float
) {
    if (stroke.points.isEmpty()) return
    val color = Color(stroke.colorArgb.toInt()).let {
        if (stroke.isHighlighter) it.copy(alpha = 0.42f) else it
    }
    val strokePx = (stroke.widthRatio * width).coerceAtLeast(3f)
    if (stroke.points.size == 1) {
        val p = stroke.points.first()
        drawCircle(color = color, radius = strokePx / 2f, center = Offset(p.x * width, p.y * height))
        return
    }
    val path = Path().apply {
        val first = stroke.points.first()
        moveTo(first.x * width, first.y * height)
        for (i in 1 until stroke.points.size) {
            val pt = stroke.points[i]
            lineTo(pt.x * width, pt.y * height)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

@Composable
private fun PdfAnnotationToolbar(
    activeTool: PdfTool,
    isEditableTextPage: Boolean,
    hasDetectedBlocks: Boolean,
    onSelectTool: (PdfTool) -> Unit,
    penColor: Color,
    onSelectPenColor: (Color) -> Unit,
    highlightColor: Color,
    onSelectHighlightColor: (Color) -> Unit,
    strokeThick: Boolean,
    onToggleStrokeWidth: () -> Unit,
    onRotatePage: () -> Unit,
    onAppendBlankPage: () -> Unit,
    onClearAnnotations: () -> Unit,
    onDeletePage: () -> Unit,
    canDeletePage: Boolean
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeTool == PdfTool.EDIT_TEXT,
                    onClick = { onSelectTool(PdfTool.EDIT_TEXT) },
                    label = { Text(if (isEditableTextPage) "Edit Text" else "Scanned Page") },
                    leadingIcon = { Icon(Icons.Filled.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pdf_tool_edit_text")
                )
                FilterChip(
                    selected = activeTool == PdfTool.PEN,
                    onClick = { onSelectTool(PdfTool.PEN) },
                    label = { Text("Pen") },
                    leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pdf_tool_pen")
                )
                FilterChip(
                    selected = activeTool == PdfTool.HIGHLIGHTER,
                    onClick = { onSelectTool(PdfTool.HIGHLIGHTER) },
                    label = { Text("Highlight") },
                    leadingIcon = { Icon(Icons.Filled.BorderColor, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pdf_tool_highlighter")
                )
                FilterChip(
                    selected = activeTool == PdfTool.NOTE,
                    onClick = { onSelectTool(PdfTool.NOTE) },
                    label = { Text("Note") },
                    leadingIcon = { Icon(Icons.Filled.StickyNote2, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pdf_tool_note")
                )
                FilterChip(
                    selected = activeTool == PdfTool.PAN,
                    onClick = { onSelectTool(PdfTool.PAN) },
                    label = { Text("Swipe / Pan") },
                    leadingIcon = { Icon(Icons.Filled.PanTool, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeTool == PdfTool.PEN || activeTool == PdfTool.HIGHLIGHTER) {
                    val swatches = if (activeTool == PdfTool.PEN) {
                        listOf(PenInkBlack, PenInkCrimson, PenInkBlue, PenInkEmerald)
                    } else {
                        listOf(HighlightYellow, HighlightGreen, HighlightPink, HighlightBlue)
                    }
                    val selected = if (activeTool == PdfTool.PEN) penColor else highlightColor
                    swatches.forEach { swatch ->
                        val isSelected = swatch == selected
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(swatch.copy(alpha = 1f))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    if (activeTool == PdfTool.PEN) onSelectPenColor(swatch)
                                    else onSelectHighlightColor(swatch)
                                }
                        )
                    }
                    TextButton(onClick = onToggleStrokeWidth) {
                        Text(if (strokeThick) "Bold" else "Fine")
                    }
                } else if (activeTool == PdfTool.NOTE) {
                    Text(
                        text = "Tap anywhere on the page to place a text note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (activeTool == PdfTool.EDIT_TEXT) {
                    Text(
                        text = when {
                            !isEditableTextPage -> "Scanned / image-only page — use Pen, Highlight, or Note"
                            hasDetectedBlocks -> "Tap highlighted text directly on the PDF to edit in place"
                            else -> "Tap anywhere on the page to type text directly"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isEditableTextPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Swipe left or right to turn pages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(onClick = onRotatePage, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.RotateRight, contentDescription = "Rotate page", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onAppendBlankPage, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Add blank note page", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onClearAnnotations, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear annotations", modifier = Modifier.size(20.dp))
                }
                if (canDeletePage) {
                    IconButton(onClick = onDeletePage, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete page",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddPdfNoteDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Page Note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Type annotation note…") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text("Place Note") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
