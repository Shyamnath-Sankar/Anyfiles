package com.example.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DocumentFormat
import com.example.ui.components.formatIcon
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.FreshTeal
import com.example.ui.theme.HighlightYellow
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.VividViolet
import com.example.ui.theme.formatAccentColor
import com.example.ui.theme.formatContainerColor
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.sin

private data class OnboardingPageSpec(
    val titleRes: Int,
    val bodyRes: Int,
    val accent: Color,
    val badgeLabel: String
)

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    onOpenFileImmediately: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pages = listOf(
        OnboardingPageSpec(
            titleRes = R.string.onboarding_title_1,
            bodyRes = R.string.onboarding_body_1,
            accent = ElectricCobalt,
            badgeLabel = "ALL 5 CORE FORMATS"
        ),
        OnboardingPageSpec(
            titleRes = R.string.onboarding_title_2,
            bodyRes = R.string.onboarding_body_2,
            accent = VividViolet,
            badgeLabel = "VIEWER + FULL EDITOR"
        ),
        OnboardingPageSpec(
            titleRes = R.string.onboarding_title_3,
            bodyRes = R.string.onboarding_body_3,
            accent = FreshTeal,
            badgeLabel = "OFFLINE BY DESIGN"
        )
    )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage
    val currentAccent by animateColorAsState(
        targetValue = pages[currentPage].accent,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "onboarding_accent"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "onboarding_ambient")
    val ambientDrift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_drift"
    )

    val bgColor = MaterialTheme.colorScheme.background
    val isLastPage = currentPage == pages.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                val cx = size.width * (0.5f + 0.12f * cos(ambientDrift))
                val cy = size.height * (0.28f + 0.04f * sin(ambientDrift))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            currentAccent.copy(alpha = 0.22f),
                            currentAccent.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = size.maxDimension * 0.62f
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(cx, cy)
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar: Brand pill + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(currentAccent, currentAccent.copy(alpha = 0.72f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                AnimatedVisibility(
                    visible = !isLastPage,
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(180))
                ) {
                    TextButton(
                        onClick = onFinished,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_skip),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Interactive Horizontal Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { pageIndex ->
                val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                    .absoluteValue
                    .coerceIn(0f, 1f)
                val spec = pages[pageIndex]

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val scale = 1f - (pageOffset * 0.08f)
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - (pageOffset * 0.45f)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Animated Hero Stage
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (pageIndex) {
                            0 -> FormatsConstellationHero(phase = ambientDrift)
                            1 -> LiveEditorCanvasHero(phase = ambientDrift)
                            else -> PrivateOfflineFortressHero(phase = ambientDrift)
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Accent Category Pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = spec.accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, spec.accent.copy(alpha = 0.28f))
                    ) {
                        Text(
                            text = spec.badgeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = spec.accent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(spec.titleRes),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(spec.bodyRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // Morphing Pill Page Indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(vertical = 16.dp)
                    .testTag("onboarding_indicators")
            ) {
                pages.forEachIndexed { idx, page ->
                    val selected = idx == currentPage
                    val pillWidth: Dp by animateDpAsState(
                        targetValue = if (selected) 28.dp else 8.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "indicator_width_$idx"
                    )
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) page.accent else MaterialTheme.colorScheme.outlineVariant,
                        animationSpec = tween(260),
                        label = "indicator_color_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(pillWidth)
                            .clip(CircleShape)
                            .background(pillColor)
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            }
                    )
                }
            }

            // Bottom Morphing CTA Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!isLastPage) {
                            scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                        } else {
                            onFinished()
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = currentAccent,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(vertical = 15.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag(if (isLastPage) "onboarding_get_started_button" else "onboarding_next_button")
                ) {
                    AnimatedContent(
                        targetState = isLastPage,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically { it / 3 })
                                .togetherWith(fadeOut(tween(160)))
                        },
                        label = "cta_content"
                    ) { last ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (last) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = stringResource(R.string.onboarding_get_started),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.onboarding_continue),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isLastPage,
                    enter = fadeIn(tween(260)) + slideInVertically { it / 2 },
                    exit = fadeOut(tween(150))
                ) {
                    FilledTonalButton(
                        onClick = onOpenFileImmediately,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("onboarding_open_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.onboarding_open_file_now),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

/**
 * Page 1 Hero: Central studio sheet surrounded by 5 floating, gently levitating format cards.
 */
@Composable
private fun FormatsConstellationHero(phase: Float) {
    val surface = MaterialTheme.colorScheme.surface
    val border = MaterialTheme.colorScheme.outlineVariant
    val primary = MaterialTheme.colorScheme.primary

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Subtle orbit ring
        Canvas(modifier = Modifier.size(230.dp)) {
            drawCircle(
                color = primary.copy(alpha = 0.14f),
                radius = size.minDimension * 0.48f,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = primary.copy(alpha = 0.08f),
                radius = size.minDimension * 0.34f,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        // Central frosted studio preview card
        Surface(
            modifier = Modifier
                .size(width = 148.dp, height = 176.dp)
                .offset(y = (sin(phase) * 4f).dp),
            shape = RoundedCornerShape(22.dp),
            color = surface,
            border = BorderStroke(1.2.dp, primary.copy(alpha = 0.25f)),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(formatAccentColor(DocumentFormat.PDF))
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(formatAccentColor(DocumentFormat.PPTX))
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(formatAccentColor(DocumentFormat.XLSX))
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(primary.copy(alpha = 0.25f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(border)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(border)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(border.copy(alpha = 0.8f))
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(primary.copy(alpha = 0.12f))
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(FreshTeal.copy(alpha = 0.14f))
                    )
                }
            }
        }

        // 5 Orbiting Format Chips with phase-shifted levitation
        FloatingFormatChip(
            format = DocumentFormat.PDF,
            offsetX = (-104).dp,
            offsetY = (-68).dp + (sin(phase + 0.4f) * 7f).dp,
            rotation = -6f
        )
        FloatingFormatChip(
            format = DocumentFormat.DOCX,
            offsetX = 104.dp,
            offsetY = (-56).dp + (sin(phase + 1.6f) * 7f).dp,
            rotation = 6f
        )
        FloatingFormatChip(
            format = DocumentFormat.PPTX,
            offsetX = (-110).dp,
            offsetY = 48.dp + (sin(phase + 2.8f) * 6f).dp,
            rotation = 5f
        )
        FloatingFormatChip(
            format = DocumentFormat.XLSX,
            offsetX = 106.dp,
            offsetY = 56.dp + (sin(phase + 4.0f) * 7f).dp,
            rotation = -5f
        )
        FloatingFormatChip(
            format = DocumentFormat.CSV,
            offsetX = 0.dp,
            offsetY = 108.dp + (sin(phase + 5.1f) * 5f).dp,
            rotation = 0f
        )
    }
}

@Composable
private fun FloatingFormatChip(
    format: DocumentFormat,
    offsetX: Dp,
    offsetY: Dp,
    rotation: Float
) {
    val accent = formatAccentColor(format)
    val container = formatContainerColor(format)
    Surface(
        modifier = Modifier
            .offset(x = offsetX, y = offsetY)
            .graphicsLayer { rotationZ = rotation },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = formatIcon(format),
                    contentDescription = format.label,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = format.label,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Page 2 Hero: Live animated editing card with sweeping highlighter, animated ink stroke,
 * and floating live formula pill.
 */
@Composable
private fun LiveEditorCanvasHero(phase: Float) {
    val infinite = rememberInfiniteTransition(label = "editor_hero")
    val highlightSweep by infinite.animateFloat(
        initialValue = 0.08f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "highlight_sweep"
    )
    val strokeProgress by infinite.animateFloat(
        initialValue = 0.1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "stroke_progress"
    )

    val surface = MaterialTheme.colorScheme.surface
    val border = MaterialTheme.colorScheme.outlineVariant
    val pdfAccent = formatAccentColor(DocumentFormat.PDF)
    val sheetAccent = formatAccentColor(DocumentFormat.XLSX)
    val sheetContainer = formatContainerColor(DocumentFormat.XLSX)

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Main Editor Card
        Surface(
            modifier = Modifier
                .width(262.dp)
                .height(198.dp)
                .offset(y = (-12).dp),
            shape = RoundedCornerShape(22.dp),
            color = surface,
            border = BorderStroke(1.2.dp, VividViolet.copy(alpha = 0.28f)),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Mini Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VividViolet
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Draw,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Edit Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("B", "I", "U").forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Animated Highlight Line
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(highlightSweep)
                            .height(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(HighlightYellow)
                    )
                    Text(
                        text = "Q4 Revenue Summary",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = 8.dp)
                    )
                }

                // Animated Freehand PDF Ink Signature Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        .padding(10.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pts = listOf(
                            Offset(size.width * 0.06f, size.height * 0.68f),
                            Offset(size.width * 0.22f, size.height * 0.24f),
                            Offset(size.width * 0.38f, size.height * 0.72f),
                            Offset(size.width * 0.56f, size.height * 0.30f),
                            Offset(size.width * 0.74f, size.height * 0.64f),
                            Offset(size.width * 0.94f, size.height * 0.36f)
                        )
                        val totalSegments = pts.size - 1
                        val exactPos = strokeProgress * totalSegments
                        val fullSegments = exactPos.toInt().coerceIn(0, totalSegments)
                        val partial = (exactPos - fullSegments).coerceIn(0f, 1f)

                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 1..fullSegments) {
                                lineTo(pts[i].x, pts[i].y)
                            }
                            if (fullSegments < totalSegments) {
                                val a = pts[fullSegments]
                                val b = pts[fullSegments + 1]
                                lineTo(
                                    a.x + (b.x - a.x) * partial,
                                    a.y + (b.y - a.y) * partial
                                )
                            }
                        }
                        drawPath(
                            path = path,
                            color = pdfAccent,
                            style = Stroke(
                                width = 3.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                    Text(
                        text = "PDF INK",
                        style = MaterialTheme.typography.labelSmall,
                        color = border,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
        }

        // Floating Live Formula Result Card
        Surface(
            modifier = Modifier
                .offset(x = 24.dp, y = 94.dp + (sin(phase + 1.2f) * 5f).dp),
            shape = RoundedCornerShape(16.dp),
            color = surface,
            border = BorderStroke(1.2.dp, sheetAccent.copy(alpha = 0.4f)),
            shadowElevation = 7.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(sheetContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Functions,
                        contentDescription = null,
                        tint = sheetAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = "=SUM(B2:B5)",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "14,450.00",
                        fontFamily = MonoFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = sheetAccent
                    )
                }
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = sheetAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Page 3 Hero: Expanding concentric ripple rings around a private offline emblem
 * with floating feature pills.
 */
@Composable
private fun PrivateOfflineFortressHero(phase: Float) {
    val infinite = rememberInfiniteTransition(label = "offline_hero")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple_pulse"
    )
    val shieldBreath by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_breath"
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Concentric expanding translucent rings
        Canvas(modifier = Modifier.size(240.dp)) {
            val maxR = size.minDimension * 0.48f
            val r1 = maxR * (0.36f + 0.64f * pulse)
            val a1 = (1f - pulse) * 0.34f
            drawCircle(
                color = FreshTeal.copy(alpha = a1),
                radius = r1,
                style = Stroke(width = 2.dp.toPx())
            )

            val p2 = (pulse + 0.5f) % 1f
            val r2 = maxR * (0.36f + 0.64f * p2)
            val a2 = (1f - p2) * 0.34f
            drawCircle(
                color = ElectricCobalt.copy(alpha = a2),
                radius = r2,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Central Luminous Shield Tile
        Surface(
            modifier = Modifier
                .size(102.dp)
                .graphicsLayer {
                    scaleX = shieldBreath
                    scaleY = shieldBreath
                },
            shape = RoundedCornerShape(30.dp),
            color = FreshTeal,
            shadowElevation = 10.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(FreshTeal, ElectricCobalt)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = "Private and offline",
                    tint = Color.White,
                    modifier = Modifier.size(50.dp)
                )
            }
        }

        // 3 Floating Feature Pills
        FloatingFeaturePill(
            icon = Icons.Filled.Lock,
            label = "On-Device Only",
            tint = FreshTeal,
            offsetX = (-76).dp,
            offsetY = (-84).dp + (sin(phase + 0.5f) * 6f).dp
        )
        FloatingFeaturePill(
            icon = Icons.Filled.OfflinePin,
            label = "Zero Sign-In",
            tint = ElectricCobalt,
            offsetX = 82.dp,
            offsetY = (-68).dp + (sin(phase + 2.2f) * 6f).dp
        )
        FloatingFeaturePill(
            icon = Icons.Filled.DarkMode,
            label = "Night & Sepia",
            tint = VividViolet,
            offsetX = 0.dp,
            offsetY = 96.dp + (sin(phase + 4.1f) * 5f).dp
        )
    }
}

@Composable
private fun FloatingFeaturePill(
    icon: ImageVector,
    label: String,
    tint: Color,
    offsetX: Dp,
    offsetY: Dp
) {
    Surface(
        modifier = Modifier.offset(x = offsetX, y = offsetY),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.30f)),
        shadowElevation = 5.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
