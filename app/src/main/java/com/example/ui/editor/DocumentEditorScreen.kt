package com.example.ui.editor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.DocumentFormat
import com.example.data.model.DocxDocModel
import com.example.data.model.PdfDocModel
import com.example.data.model.PptxDocModel
import com.example.data.model.SpreadsheetDocModel
import com.example.data.model.TextCodeDocModel
import com.example.ui.components.ZoomControlPill
import com.example.ui.theme.formatAccentColor
import com.example.viewmodel.DocumentEditorViewModel
import com.example.viewmodel.DocumentLoadState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditorScreen(
    viewModel: DocumentEditorViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var exitAfterSaveAs by remember { mutableStateOf(false) }

    val docMeta = state.meta
    val format = docMeta?.document?.format ?: DocumentFormat.PDF
    val isCurrentBookmarked = docMeta?.bookmarks?.any { it.unitIndex == state.currentUnitIndex } == true

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(format.primaryMimeType)
    ) { uri: Uri? ->
        if (uri != null) {
            val shouldExit = exitAfterSaveAs
            exitAfterSaveAs = false
            viewModel.exportToExternalUri(uri) {
                if (shouldExit) onNavigateBack()
            }
        } else {
            exitAfterSaveAs = false
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(state.pendingSaveAsPrompt) {
        if (state.pendingSaveAsPrompt) {
            viewModel.consumePendingSaveAs()
            val suggested = docMeta?.document?.displayName ?: "document.${format.extension}"
            saveAsLauncher.launch(suggested)
        }
    }

    val attemptBack = {
        if (state.hasUnsavedChanges) {
            showUnsavedDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler(enabled = true) {
        attemptBack()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
            ) {
                TopAppBar(
                    windowInsets = WindowInsets(0.dp),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = attemptBack,
                            modifier = Modifier.testTag("editor_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    },
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = docMeta?.document?.displayName ?: "Document",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (state.hasUnsavedChanges) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = format.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = formatAccentColor(format),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "· ${state.paperMode.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        // Save button when edits exist
                        if (state.hasUnsavedChanges) {
                            IconButton(
                                onClick = { viewModel.saveInPlace() },
                                enabled = !state.isSaving,
                                modifier = Modifier.testTag("editor_save_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = stringResource(R.string.action_save),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Read / Edit Mode Toggle Pill (hidden for read-only binary previews)
                        val isBinaryPreview = (state.loadState as? DocumentLoadState.Ready)?.model
                            ?.let { it is TextCodeDocModel && it.isBinaryPreview } == true
                        if (!isBinaryPreview) {
                            Surface(
                                onClick = viewModel::toggleEditMode,
                                shape = RoundedCornerShape(20.dp),
                                color = if (state.isEditMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                },
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .testTag("editor_mode_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.isEditMode) Icons.Filled.Visibility else Icons.Filled.Edit,
                                        contentDescription = null,
                                        tint = if (state.isEditMode) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (state.isEditMode) "Done" else "Edit",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (state.isEditMode) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = viewModel::toggleSearch,
                            modifier = Modifier.testTag("editor_search_toggle")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cd_search))
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("editor_overflow_menu")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_options))
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                if (state.isEditMode || state.canUndo || state.canRedo) {
                                    DropdownMenuItem(
                                        text = { Text("Undo") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                                        enabled = state.canUndo,
                                        onClick = { showOverflowMenu = false; viewModel.undo() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Redo") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                                        enabled = state.canRedo,
                                        onClick = { showOverflowMenu = false; viewModel.redo() }
                                    )
                                    HorizontalDivider()
                                }

                                DropdownMenuItem(
                                    text = { Text("Reading Mode: ${state.paperMode.label}") },
                                    leadingIcon = { Icon(Icons.Filled.Contrast, contentDescription = null) },
                                    onClick = { viewModel.cyclePaperMode() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Larger Text (${(state.fontScale * 100).toInt()}%)") },
                                    leadingIcon = { Icon(Icons.Filled.TextIncrease, contentDescription = null) },
                                    onClick = { viewModel.adjustFontScale(+0.1f) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Smaller Text") },
                                    leadingIcon = { Icon(Icons.Filled.TextDecrease, contentDescription = null) },
                                    onClick = { viewModel.adjustFontScale(-0.1f) }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (isCurrentBookmarked) "Remove Bookmark" else "Bookmark Here") },
                                    leadingIcon = {
                                        Icon(
                                            if (isCurrentBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = { showOverflowMenu = false; viewModel.toggleCurrentBookmark() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (docMeta?.document?.isFavorite == true) "Unstar Document" else "Star Document") },
                                    leadingIcon = {
                                        Icon(
                                            if (docMeta?.document?.isFavorite == true) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = { showOverflowMenu = false; viewModel.toggleFavorite() }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Save Changes") },
                                    leadingIcon = { Icon(Icons.Filled.Save, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; viewModel.saveInPlace() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save As / Export Copy") },
                                    leadingIcon = { Icon(Icons.Filled.SaveAs, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val suggested = docMeta?.document?.displayName ?: "export.${format.extension}"
                                        saveAsLauncher.launch(suggested)
                                    }
                                )
                            }
                        }
                    }
                )

                if (state.isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // Persistent Quick Utility Strip: Visible Undo / Redo + Universal Zoom Controls across ALL formats
                if (state.loadState is DocumentLoadState.Ready) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = viewModel::undo,
                                    enabled = state.canUndo,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("editor_undo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = "Undo",
                                        tint = if (state.canUndo) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = viewModel::redo,
                                    enabled = state.canRedo,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("editor_redo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = "Redo",
                                        tint = if (state.canRedo) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            ZoomControlPill(
                                zoomScale = state.zoomScale,
                                onZoomOut = viewModel::zoomOut,
                                onResetZoom = viewModel::resetZoom,
                                onZoomIn = viewModel::zoomIn
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }

                // Expandable In-Document Search Bar
                AnimatedVisibility(visible = state.isSearchOpen) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                placeholder = { Text(stringResource(R.string.action_search_in_doc)) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_search_input")
                            )
                            if (state.searchQuery.isNotBlank()) {
                                val countLabel = if (state.searchMatches.isEmpty()) {
                                    "0/0"
                                } else {
                                    "${state.activeMatchCursor + 1}/${state.searchMatches.size}"
                                }
                                Text(
                                    text = countLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = viewModel::prevSearchMatch,
                                    enabled = state.searchMatches.isNotEmpty(),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(
                                    onClick = viewModel::nextSearchMatch,
                                    enabled = state.searchMatches.isNotEmpty(),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                                }
                            }
                            IconButton(
                                onClick = viewModel::toggleSearch,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close search")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val load = state.loadState) {
                is DocumentLoadState.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Opening ${format.label} document…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is DocumentLoadState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Unable to Open Document",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = load.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = viewModel::retryLoad) { Text("Retry") }
                            OutlinedButton(onClick = onNavigateBack) { Text("Back to Library") }
                        }
                    }
                }
                is DocumentLoadState.Ready -> {
                    when (val model = load.model) {
                        is PdfDocModel -> PdfWorkspace(model = model, state = state, viewModel = viewModel)
                        is DocxDocModel -> DocxWorkspace(model = model, state = state, viewModel = viewModel)
                        is PptxDocModel -> PptxWorkspace(model = model, state = state, viewModel = viewModel)
                        is SpreadsheetDocModel -> SpreadsheetWorkspace(model = model, state = state, viewModel = viewModel)
                        is TextCodeDocModel -> HtmlMarkdownTextWorkspace(model = model, state = state, viewModel = viewModel)
                    }
                }
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes_title)) },
            text = { Text(stringResource(R.string.unsaved_changes_message)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = {
                            showUnsavedDialog = false
                            exitAfterSaveAs = true
                            val suggested = docMeta?.document?.displayName ?: "copy.${format.extension}"
                            saveAsLauncher.launch(suggested)
                        }
                    ) { Text(stringResource(R.string.action_save_as)) }
                    Button(
                        onClick = {
                            showUnsavedDialog = false
                            viewModel.saveInPlace(onSavedSuccessfully = onNavigateBack)
                        }
                    ) { Text(stringResource(R.string.action_save)) }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnsavedDialog = false
                        onNavigateBack()
                    }
                ) { Text(stringResource(R.string.action_discard)) }
            }
        )
    }
}
