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
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TextIncrease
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.PathEffect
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
import androidx.compose.ui.text.PlatformTextStyle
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
import kotlin.math.abs
import kotlin.math.hypot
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
            val isLandscape = maxWidth > maxHeight
            val pad = if (isLandscape) 8.dp else 14.dp
            val maxPageWidth = if (isLandscape) 920.dp else 760.dp
            val baseWidth = (maxWidth - pad * 2).coerceAtLeast(240.dp).coerceAtMost(maxPageWidth)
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
                        .padding(pad),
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
                            onAdjustTextBlockStyle = { blockId, fontDelta, toggleBold ->
                                viewModel.updatePdfTextBlockStyle(idx, blockId, fontDelta, toggleBold)
                            },
                            onDeleteTextBlock = { blockId ->
                                activeTextBlockId = null
                                viewModel.deletePdfTextBlock(idx, blockId)
                            },
                            onTapPageInTextMode = { pt ->
                                if (activeTextBlockId != null) {
                                    // Tap outside active inline editor commits & closes it
                                    activeTextBlockId = null
                                } else {
                                    val hit = hitTestTextBlock(pageSpec.textBlocks, pt)
                                    if (hit != null) {
                                        activeTextBlockId = hit.id
                                    } else if (pageSpec.isEditableTextPage) {
                                        val newId = viewModel.addPdfInlineTextBlock(idx, pt.x, pt.y)
                                        activeTextBlockId = newId
                                    }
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

/**
 * Finds the closest PDF text line/span under a tap point with generous vertical touch slop
 * so small body text on dense PDF pages is effortless to tap and edit directly in place.
 */
private fun hitTestTextBlock(blocks: List<PdfTextBlock>, tap: NormalizedPoint): PdfTextBlock? {
    val padX = 0.014f
    val padY = 0.012f
    val candidates = blocks.filter { b ->
        tap.x >= (b.xRatio - padX) &&
            tap.x <= (b.xRatio + b.widthRatio + padX) &&
            tap.y >= (b.yRatio - padY) &&
            tap.y <= (b.yRatio + b.heightRatio + padY)
    }
    if (candidates.isEmpty()) return null
    return candidates.minByOrNull { b ->
        val cx = b.xRatio + b.widthRatio * 0.5f
        val cy = b.yRatio + b.heightRatio * 0.5f
        // Prioritize exact vertical match over horizontal distance
        hypot((tap.x - cx) * 0.35f, abs(tap.y - cy) * 2.2f)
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
    onAdjustTextBlockStyle: (String, Float, Boolean) -> Unit,
    onDeleteTextBlock: (String) -> Unit,
    onTapPageInTextMode: (NormalizedPoint) -> Unit,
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
    val latestOnTapTextMode by rememberUpdatedState(onTapPageInTextMode)
    val primaryColor = MaterialTheme.colorScheme.primary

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

            // 1. Base PDF Page Bitmap + Direct Tap Hit-Tester in Edit Text Mode
            val tapModifier = if (isInlineTextMode) {
                Modifier.pointerInput(pageSpec.id, pageSpec.textBlocks, activeTextBlockId) {
                    detectTapGestures { offset ->
                        latestOnTapTextMode(
                            NormalizedPoint(
                                (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.01f, 0.98f),
                                (offset.y / size.height.coerceAtLeast(1)).coerceIn(0.01f, 0.98f)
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
                    .then(tapModifier)
            )

            // 2. Subtle single-Canvas underline guide in Edit Text mode (zero cluttered blue boxes!)
            if (isInlineTextMode && pageSpec.textBlocks.isNotEmpty()) {
                val guideDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val guideColor = primaryColor.copy(alpha = 0.28f)
                    for (block in pageSpec.textBlocks) {
                        if (block.id == activeTextBlockId || block.isModified || block.isNewBlock) continue
                        val startX = block.xRatio * size.width
                        val endX = (block.xRatio + block.widthRatio) * size.width
                        val lineY = (block.yRatio + block.heightRatio) * size.height
                        drawLine(
                            color = guideColor,
                            start = Offset(startX, lineY),
                            end = Offset(endX, lineY),
                            strokeWidth = 1.4f,
                            pathEffect = guideDash
                        )
                    }
                }
            }

            // 3. Direct In-Page Editable & Modified Text Overlays (only composed for focused/edited blocks!)
            pageSpec.textBlocks.forEach { block ->
                val isFocused = isInlineTextMode && activeTextBlockId == block.id
                if (isFocused || block.isModified || block.isNewBlock) {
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
                        onAdjustStyle = { fontDelta, toggleBold ->
                            onAdjustTextBlockStyle(block.id, fontDelta, toggleBold)
                        },
                        onDone = { onSelectTextBlock(null) },
                        onDelete = { onDeleteTextBlock(block.id) }
                    )
                }
            }

            // 4. Vector Ink & Highlighter Overlay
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

            // 5. Text Notes Overlay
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
    onAdjustStyle: (Float, Boolean) -> Unit,
    onDone: () -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val leftPx = (block.xRatio * widthPx).roundToInt().coerceAtLeast(0)
    val topPx = (block.yRatio * heightPx).roundToInt().coerceAtLeast(0)
    val origWidthDp = with(density) { (block.widthRatio * widthPx).toDp() }.coerceAtLeast(24.dp)
    val origHeightDp = with(density) { (block.heightRatio * heightPx).toDp() }.coerceAtLeast(13.dp)
    val maxWidthDp = with(density) { ((1f - block.xRatio - 0.015f).coerceAtLeast(0.20f) * widthPx).toDp() }
    val fontSizeSp = with(density) { (block.fontSizeRatio * widthPx).coerceIn(8f, 68f).toSp() }
    val primaryColor = MaterialTheme.colorScheme.primary

    @Suppress("DEPRECATION")
    val tightTextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = fontSizeSp,
        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
        color = pagePatchInk,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )

    if (isFocused) {
        // Key ONLY on block.id so debounced commits NEVER reset selection or jump the cursor while typing!
        var fieldValue by remember(block.id) {
            mutableStateOf(TextFieldValue(block.text, TextRange(block.text.length)))
        }
        val latestOnCommit by rememberUpdatedState(onCommit)
        val latestBlockText by rememberUpdatedState(block.text)
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(block.id) {
            runCatching { focusRequester.requestFocus() }
        }

        // Smooth debounced commit for Undo/Redo/Save without resetting cursor position
        LaunchedEffect(fieldValue.text) {
            if (fieldValue.text != latestBlockText) {
                delay(480)
                latestOnCommit(fieldValue.text)
            }
        }

        DisposableEffect(block.id) {
            onDispose {
                if (fieldValue.text != latestBlockText) {
                    latestOnCommit(fieldValue.text)
                }
            }
        }

        val showToolbarAbove = block.yRatio > 0.80f
        val toolbarHeightPx = with(density) { 40.dp.roundToPx() }
        val offsetY = if (showToolbarAbove) {
            (topPx - toolbarHeightPx - 4).coerceAtLeast(2)
        } else {
            (topPx - 2).coerceAtLeast(0)
        }

        Column(
            modifier = Modifier
                .zIndex(10f)
                .offset { IntOffset((leftPx - 3).coerceAtLeast(0), offsetY) }
        ) {
            if (showToolbarAbove) {
                InlinePdfMicroToolbar(
                    isBold = block.isBold,
                    primaryColor = primaryColor,
                    onSmallerFont = { onAdjustStyle(-0.0025f, false) },
                    onLargerFont = { onAdjustStyle(+0.0025f, false) },
                    onToggleBold = { onAdjustStyle(0f, true) },
                    onDelete = onDelete,
                    onDone = {
                        if (fieldValue.text != latestBlockText) latestOnCommit(fieldValue.text)
                        onDone()
                    },
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .widthIn(min = origWidthDp.coerceAtLeast(56.dp), max = maxWidthDp)
                    .defaultMinSize(minHeight = origHeightDp)
                    .background(pagePatchBg, RoundedCornerShape(3.dp))
                    .border(1.5.dp, primaryColor, RoundedCornerShape(3.dp))
                    .padding(horizontal = 2.dp, vertical = 1.dp)
            ) {
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { fieldValue = it },
                    textStyle = tightTextStyle,
                    cursorBrush = SolidColor(primaryColor),
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .testTag("pdf_inline_text_field"),
                    decorationBox = { inner ->
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = "Type text…",
                                style = tightTextStyle.copy(color = pagePatchInk.copy(alpha = 0.38f))
                            )
                        }
                        inner()
                    }
                )
            }

            if (!showToolbarAbove) {
                InlinePdfMicroToolbar(
                    isBold = block.isBold,
                    primaryColor = primaryColor,
                    onSmallerFont = { onAdjustStyle(-0.0025f, false) },
                    onLargerFont = { onAdjustStyle(+0.0025f, false) },
                    onToggleBold = { onAdjustStyle(0f, true) },
                    onDelete = onDelete,
                    onDone = {
                        if (fieldValue.text != latestBlockText) latestOnCommit(fieldValue.text)
                        onDone()
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    } else if (block.isModified || block.isNewBlock) {
        // Modified or newly typed text blended seamlessly directly onto the PDF page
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
                            .border(0.75.dp, primaryColor.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
                            .clickable(onClick = onTapBlock)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 2.dp, vertical = 1.dp)
        ) {
            if (block.text.isNotEmpty()) {
                Text(
                    text = block.text,
                    style = tightTextStyle
                )
            }
        }
    }
}

@Composable
private fun InlinePdfMicroToolbar(
    isBold: Boolean,
    primaryColor: Color,
    onSmallerFont: () -> Unit,
    onLargerFont: () -> Unit,
    onToggleBold: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            IconButton(onClick = onSmallerFont, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.TextDecrease, contentDescription = "Smaller text", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onLargerFont, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.TextIncrease, contentDescription = "Larger text", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onToggleBold, modifier = Modifier.size(30.dp)) {
                Icon(
                    Icons.Filled.FormatBold,
                    contentDescription = "Toggle bold",
                    tint = if (isBold) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("pdf_inline_delete_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Erase text",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onDone,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("pdf_inline_done_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Finish editing text",
                    tint = primaryColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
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
                            hasDetectedBlocks -> "Tap any underlined line directly on the PDF to edit in place"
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
                label = { Text("Note text") },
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
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
