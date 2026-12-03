package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PptxDocModel
import com.example.data.model.SlideItem
import com.example.ui.components.ColorSwatchRow
import com.example.ui.components.buildHighlightedText
import com.example.ui.components.parseHexColor
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ReaderSurfaceColors
import com.example.ui.theme.readerColorsFor
import com.example.viewmodel.DocumentEditorUiState
import com.example.viewmodel.DocumentEditorViewModel
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun PptxWorkspace(
    model: PptxDocModel,
    state: DocumentEditorUiState,
    viewModel: DocumentEditorViewModel,
    modifier: Modifier = Modifier
) {
    val readerColors = readerColorsFor(state.paperMode)
    val slideIndex = state.currentUnitIndex.coerceIn(0, (model.slides.size - 1).coerceAtLeast(0))
    val slide = model.slides.getOrNull(slideIndex) ?: return
    var showNotes by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(
        initialPage = slideIndex,
        pageCount = { model.slides.size.coerceAtLeast(1) }
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                if (settled != state.currentUnitIndex && settled in model.slides.indices) {
                    viewModel.setCurrentUnitIndex(settled)
                }
            }
    }

    LaunchedEffect(slideIndex, model.slides.size) {
        val target = slideIndex.coerceIn(0, (model.slides.size - 1).coerceAtLeast(0))
        if (pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(readerColors.canvas)
    ) {
        val isLandscapeStudio = maxWidth > maxHeight && maxWidth >= 540.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Edit Deck Action Strip
            if (state.isEditMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { viewModel.addSlide(slideIndex) },
                            label = { Text("Add Slide") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("pptx_add_slide")
                        )
                        IconButton(onClick = { viewModel.duplicateSlide(slideIndex) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate slide", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { viewModel.moveSlide(slideIndex, -1) },
                            enabled = slideIndex > 0,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move slide left")
                        }
                        IconButton(
                            onClick = { viewModel.moveSlide(slideIndex, +1) },
                            enabled = slideIndex < model.slides.lastIndex,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move slide right")
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { viewModel.deleteSlide(slideIndex) },
                            enabled = model.slides.size > 1,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Delete slide",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (isLandscapeStudio) {
                // Landscape Presentation Studio: Left Vertical Slide Rail + Right Fit-to-Viewport Stage
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .width(126.dp)
                            .fillMaxHeight()
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(model.slides, key = { _, s -> s.id }) { idx, item ->
                                SlideThumbnailCard(
                                    item = item,
                                    idx = idx,
                                    isSelected = idx == slideIndex,
                                    isSearchMatch = state.searchQuery.isNotBlank() &&
                                        state.searchMatches.any { it.unitIndex == idx },
                                    readerColors = readerColors,
                                    onClick = { viewModel.setCurrentUnitIndex(idx) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // Right Stage Area
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        if (state.isEditMode) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                SlideEditorForm(
                                    slide = slide,
                                    slideNumber = slideIndex + 1,
                                    totalSlides = model.slides.size,
                                    onUpdate = { updated -> viewModel.updateSlide(slideIndex) { updated } }
                                )
                            }
                        } else {
                            // Fit slide cleanly inside landscape height & width without vertical clipping!
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val aspect = 16f / 10.5f
                                val fitByHeightW = (maxHeight.value * aspect).dp
                                val baseStageW = minOf(maxWidth, fitByHeightW).coerceAtLeast(220.dp)
                                val zoomedStageW = baseStageW * state.zoomScale
                                val stageScale = (baseStageW.value / 560f).coerceIn(0.68f, 1.25f) *
                                    state.fontScale * state.zoomScale

                                HorizontalPager(
                                    state = pagerState,
                                    userScrollEnabled = state.zoomScale <= 1.05f,
                                    modifier = Modifier.fillMaxSize()
                                ) { idx ->
                                    val targetSlide = model.slides.getOrNull(idx) ?: return@HorizontalPager
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState(), enabled = state.zoomScale > 1.02f)
                                            .horizontalScroll(rememberScrollState(), enabled = state.zoomScale > 1.02f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SlideStageCard(
                                            slide = targetSlide,
                                            slideNumber = idx + 1,
                                            totalSlides = model.slides.size,
                                            fontScale = stageScale,
                                            readerColors = readerColors,
                                            searchQuery = state.searchQuery,
                                            modifier = Modifier.width(zoomedStageW)
                                        )
                                    }
                                }
                            }

                            if (showNotes) {
                                Surface(
                                    color = readerColors.pageSurface,
                                    border = BorderStroke(1.dp, readerColors.rule),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = slide.notes.ifBlank { "No speaker notes on this slide." },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (slide.notes.isBlank()) readerColors.secondaryInk else readerColors.ink,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            // Slim landscape slide controls footer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.setCurrentUnitIndex(slideIndex - 1) },
                                    enabled = slideIndex > 0,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("pptx_prev_slide")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous slide")
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Slide ${slideIndex + 1} / ${model.slides.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = readerColors.ink
                                    )
                                    FilterChip(
                                        selected = showNotes,
                                        onClick = { showNotes = !showNotes },
                                        label = { Text("Notes") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Notes, contentDescription = null, modifier = Modifier.size(15.dp))
                                        }
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.setCurrentUnitIndex(slideIndex + 1) },
                                    enabled = slideIndex < model.slides.lastIndex,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("pptx_next_slide")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next slide")
                                }
                            }
                        }
                    }
                }
            } else {
                // Portrait Layout: Swipeable Slide Stage + Speaker Notes + Bottom Slide Filmstrip
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.isEditMode) {
                        SlideEditorForm(
                            slide = slide,
                            slideNumber = slideIndex + 1,
                            totalSlides = model.slides.size,
                            onUpdate = { updated -> viewModel.updateSlide(slideIndex) { updated } }
                        )
                    } else {
                        val effectiveScale = state.fontScale * state.zoomScale
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            val baseWidth = maxWidth.coerceAtMost(720.dp)
                            val stageWidth = baseWidth * state.zoomScale
                            HorizontalPager(
                                state = pagerState,
                                userScrollEnabled = state.zoomScale <= 1.05f,
                                modifier = Modifier.fillMaxWidth()
                            ) { idx ->
                                val targetSlide = model.slides.getOrNull(idx) ?: return@HorizontalPager
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(
                                            rememberScrollState(),
                                            enabled = state.zoomScale > 1.02f
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SlideStageCard(
                                        slide = targetSlide,
                                        slideNumber = idx + 1,
                                        totalSlides = model.slides.size,
                                        fontScale = effectiveScale,
                                        readerColors = readerColors,
                                        searchQuery = state.searchQuery,
                                        modifier = Modifier.width(stageWidth)
                                    )
                                }
                            }
                        }

                        // Navigation Arrows under stage
                        Row(
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.setCurrentUnitIndex(slideIndex - 1) },
                                enabled = slideIndex > 0,
                                modifier = Modifier.testTag("pptx_prev_slide")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                                Text("Prev")
                            }
                            Text(
                                text = "Slide ${slideIndex + 1} of ${model.slides.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = readerColors.secondaryInk
                            )
                            OutlinedButton(
                                onClick = { viewModel.setCurrentUnitIndex(slideIndex + 1) },
                                enabled = slideIndex < model.slides.lastIndex,
                                modifier = Modifier.testTag("pptx_next_slide")
                            ) {
                                Text("Next")
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                            }
                        }

                        // Expandable Speaker Notes
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = readerColors.pageSurface,
                            border = BorderStroke(1.dp, readerColors.rule),
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showNotes = !showNotes },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "SPEAKER NOTES",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = readerColors.secondaryInk
                                    )
                                    Icon(
                                        imageVector = if (showNotes) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = "Toggle speaker notes",
                                        tint = readerColors.secondaryInk
                                    )
                                }
                                if (showNotes) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = slide.notes.ifBlank { "No speaker notes on this slide. Tap Edit to add talking points." },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (slide.notes.isBlank()) readerColors.secondaryInk else readerColors.ink
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Slide Filmstrip Navigator (Portrait only)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(model.slides, key = { _, s -> s.id }) { idx, item ->
                            SlideThumbnailCard(
                                item = item,
                                idx = idx,
                                isSelected = idx == slideIndex,
                                isSearchMatch = state.searchQuery.isNotBlank() &&
                                    state.searchMatches.any { it.unitIndex == idx },
                                readerColors = readerColors,
                                onClick = { viewModel.setCurrentUnitIndex(idx) },
                                modifier = Modifier.width(114.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideThumbnailCard(
    item: SlideItem,
    idx: Int,
    isSelected: Boolean,
    isSearchMatch: Boolean,
    readerColors: ReaderSurfaceColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = parseHexColor(item.accentHex)
    Surface(
        modifier = modifier
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("slide_thumb_$idx"),
        shape = RoundedCornerShape(8.dp),
        color = readerColors.pageSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                isSelected -> accent
                isSearchMatch -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = readerColors.ink,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${idx + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun SlideStageCard(
    slide: SlideItem,
    slideNumber: Int,
    totalSlides: Int,
    fontScale: Float,
    readerColors: ReaderSurfaceColors,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val accent = parseHexColor(slide.accentHex)
    val highlightBg = Color(0xFFF6D56A)
    val highlightFg = Color(0xFF1B1A17)

    Surface(
        modifier = modifier.aspectRatio(16f / 10.5f),
        shape = RoundedCornerShape(14.dp),
        color = readerColors.pageSurface,
        border = BorderStroke(1.dp, readerColors.rule),
        shadowElevation = 3.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = buildHighlightedText(slide.title, searchQuery, highlightBg, highlightFg),
                    style = TextStyle(
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (22f * fontScale).sp,
                        lineHeight = (28f * fontScale).sp,
                        color = readerColors.ink
                    )
                )
                if (slide.subtitle.isNotBlank()) {
                    Text(
                        text = buildHighlightedText(slide.subtitle, searchQuery, highlightBg, highlightFg),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = (13.5f * fontScale).sp,
                            color = accent
                        )
                    )
                }
                HorizontalDivider(color = readerColors.rule)
                slide.bullets.filter { it.isNotBlank() }.forEach { bullet ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            color = accent,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = buildHighlightedText(bullet, searchQuery, highlightBg, highlightFg),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (14f * fontScale).sp,
                                lineHeight = (21f * fontScale).sp,
                                color = readerColors.ink
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = String.format("%02d / %02d", slideNumber, totalSlides),
                    style = MaterialTheme.typography.labelSmall,
                    color = readerColors.secondaryInk
                )
            }
        }
    }
}

@Composable
private fun SlideEditorForm(
    slide: SlideItem,
    slideNumber: Int,
    totalSlides: Int,
    onUpdate: (SlideItem) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Editing Slide $slideNumber of $totalSlides",
                    style = MaterialTheme.typography.titleMedium
                )
                ColorSwatchRow(
                    selectedHex = slide.accentHex,
                    onSelect = { onUpdate(slide.copy(accentHex = it)) }
                )
            }

            OutlinedTextField(
                value = slide.title,
                onValueChange = { onUpdate(slide.copy(title = it)) },
                label = { Text("Slide Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pptx_title_input")
            )

            OutlinedTextField(
                value = slide.subtitle,
                onValueChange = { onUpdate(slide.copy(subtitle = it)) },
                label = { Text("Subtitle (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bullet Points", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(
                    onClick = { onUpdate(slide.copy(bullets = slide.bullets + "")) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Bullet")
                }
            }

            slide.bullets.forEachIndexed { bIdx, bullet ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = bullet,
                        onValueChange = { newVal ->
                            val updated = slide.bullets.toMutableList().apply { this[bIdx] = newVal }
                            onUpdate(slide.copy(bullets = updated))
                        },
                        placeholder = { Text("Bullet ${bIdx + 1}") },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val updated = slide.bullets.toMutableList().apply { removeAt(bIdx) }
                            onUpdate(slide.copy(bullets = updated))
                        }
                    ) {
                        Icon(
                            Icons.Filled.RemoveCircleOutline,
                            contentDescription = "Remove bullet",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            OutlinedTextField(
                value = slide.notes,
                onValueChange = { onUpdate(slide.copy(notes = it)) },
                label = { Text("Speaker Notes") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
