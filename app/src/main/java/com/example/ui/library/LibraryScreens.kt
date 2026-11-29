package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.data.local.DocumentWithMeta
import com.example.data.model.AppThemeMode
import com.example.data.model.DocumentFormat
import androidx.compose.foundation.verticalScroll
import com.example.ui.components.DocumentCard
import com.example.ui.components.ModernEmptyState
import com.example.ui.components.QuickContinueCard
import com.example.ui.components.formatIcon
import com.example.ui.components.parseHexColor
import com.example.ui.theme.formatAccentColor
import com.example.ui.theme.formatContainerColor
import com.example.viewmodel.LibraryUiState
import com.example.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryShellScreen(
    viewModel: LibraryViewModel,
    onOpenDevicePicker: () -> Unit,
    onOpenDocument: (documentId: Long, startInEditMode: Boolean, initialPosition: Int?) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    var showNewDocSheet by remember { mutableStateOf(false) }
    var showCreateCollectionDialog by remember { mutableStateOf(false) }
    var actionTargetDoc by remember { mutableStateOf<DocumentWithMeta?>(null) }
    var renameTargetDoc by remember { mutableStateOf<DocumentWithMeta?>(null) }
    var collectionTargetDoc by remember { mutableStateOf<DocumentWithMeta?>(null) }
    var tagTargetDocId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(state.openEvent) {
        state.openEvent?.let { ev ->
            viewModel.consumeOpenEvent()
            onOpenDocument(ev.documentId, ev.startInEditMode, ev.initialPosition)
        }
    }

    val navItems = listOf(
        Triple(stringResource(R.string.nav_library), Icons.Filled.LibraryBooks, Icons.Outlined.LibraryBooks),
        Triple(stringResource(R.string.nav_collections), Icons.Filled.Folder, Icons.Outlined.Folder),
        Triple(stringResource(R.string.nav_favorites), Icons.Filled.Star, Icons.Outlined.StarBorder)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp
                    ) {
                        navItems.forEachIndexed { idx, (label, filled, outlined) ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == idx) filled else outlined,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_tab_${label.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showNewDocSheet = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Open / New") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("fab_add_document")
                )
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        navItems.forEachIndexed { idx, (label, filled, outlined) ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == idx) filled else outlined,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    ModernHeader(
                        themeMode = state.preferences.themeMode,
                        docCount = state.allDocuments.size,
                        onCycleTheme = viewModel::cycleThemeMode,
                        onOpenDevicePicker = onOpenDevicePicker
                    )

                    when (selectedTab) {
                        0 -> LibraryDeskContent(
                            state = state,
                            isWideScreen = isWideScreen,
                            onSearchChange = viewModel::updateSearchQuery,
                            onSelectFormat = viewModel::selectFormat,
                            onClearFilters = viewModel::clearFilters,
                            onOpenDocument = { docId, startEdit -> onOpenDocument(docId, startEdit, null) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoreClick = { actionTargetDoc = it },
                            onOpenDevicePicker = onOpenDevicePicker,
                            onCreateNew = { showNewDocSheet = true },
                            onQuickCreateFormat = { fmt ->
                                viewModel.createNewDocument("Untitled ${fmt.label}", fmt, null)
                            }
                        )
                        1 -> CollectionsAndTagsContent(
                            state = state,
                            onSelectCollection = { colId ->
                                viewModel.clearFilters()
                                viewModel.selectCollectionFilter(colId)
                                selectedTab = 0
                            },
                            onDeleteCollection = viewModel::deleteCollection,
                            onCreateCollectionClick = { showCreateCollectionDialog = true },
                            onSelectTag = { tagId ->
                                viewModel.clearFilters()
                                viewModel.selectTagFilter(tagId)
                                selectedTab = 0
                            },
                            onDeleteTag = viewModel::deleteTag,
                            onCreateTag = { name, hex -> viewModel.createTag(name, hex) }
                        )
                        2 -> FavoritesAndBookmarksContent(
                            state = state,
                            onOpenDocument = { docId, pos -> onOpenDocument(docId, false, pos) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoreClick = { actionTargetDoc = it },
                            onDeleteBookmark = viewModel::deleteBookmark
                        )
                    }
                }
            }
        }
    }

    if (showNewDocSheet) {
        NewDocumentSheet(
            collections = state.collections,
            onDismiss = { showNewDocSheet = false },
            onOpenDevicePicker = onOpenDevicePicker,
            onCreateBlank = { title, format, colId ->
                viewModel.createNewDocument(title, format, colId)
            }
        )
    }

    actionTargetDoc?.let { target ->
        DocumentActionsSheet(
            item = target,
            onDismiss = { actionTargetDoc = null },
            onOpenRead = { onOpenDocument(target.document.id, false, null) },
            onOpenEdit = { onOpenDocument(target.document.id, true, null) },
            onToggleFavorite = { viewModel.toggleFavorite(target.document.id) },
            onRename = { renameTargetDoc = target },
            onAssignCollection = { collectionTargetDoc = target },
            onManageTags = { tagTargetDocId = target.document.id },
            onDelete = { viewModel.deleteDocument(target.document) }
        )
    }

    renameTargetDoc?.let { target ->
        RenameDocumentDialog(
            currentName = target.document.displayName,
            onDismiss = { renameTargetDoc = null },
            onConfirm = { newName ->
                viewModel.renameDocument(target.document.id, newName)
                renameTargetDoc = null
            }
        )
    }

    collectionTargetDoc?.let { target ->
        AssignCollectionDialog(
            collections = state.collections,
            currentCollectionId = target.document.collectionId,
            onDismiss = { collectionTargetDoc = null },
            onSelect = { colId ->
                viewModel.assignCollection(target.document.id, colId)
                collectionTargetDoc = null
            }
        )
    }

    tagTargetDocId?.let { docId ->
        val latestDoc = state.allDocuments.firstOrNull { it.document.id == docId }
        val attachedIds = latestDoc?.tags?.map { it.id }?.toSet().orEmpty()
        ManageTagsDialog(
            allTags = state.tags,
            attachedTagIds = attachedIds,
            onToggleTag = { tag, attached -> viewModel.toggleTagForDocument(docId, tag.id, attached) },
            onCreateTag = { name, hex -> viewModel.createTag(name, hex, attachToDocumentId = docId) },
            onDismiss = { tagTargetDocId = null }
        )
    }

    if (showCreateCollectionDialog) {
        CreateCollectionDialog(
            onDismiss = { showCreateCollectionDialog = false },
            onCreate = { name, hex -> viewModel.createCollection(name, hex) }
        )
    }
}

@Composable
private fun ModernHeader(
    themeMode: AppThemeMode,
    docCount: Int,
    onCycleTheme: () -> Unit,
    onOpenDevicePicker: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (docCount == 0) {
                    "PDF · DOCX · PPTX · XLSX · CSV"
                } else {
                    "$docCount ${if (docCount == 1) "file" else "files"} · Local workspace"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = onOpenDevicePicker,
                modifier = Modifier.testTag("header_open_file_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = stringResource(R.string.action_open_file),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            FilledTonalIconButton(
                onClick = onCycleTheme,
                modifier = Modifier.testTag("header_theme_toggle")
            ) {
                val icon = when (themeMode) {
                    AppThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                    AppThemeMode.LIGHT -> Icons.Filled.LightMode
                    AppThemeMode.DARK -> Icons.Filled.DarkMode
                }
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.cd_toggle_theme),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun LibraryDeskContent(
    state: LibraryUiState,
    isWideScreen: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectFormat: (DocumentFormat?) -> Unit,
    onClearFilters: () -> Unit,
    onOpenDocument: (Long, Boolean) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onMoreClick: (DocumentWithMeta) -> Unit,
    onOpenDevicePicker: () -> Unit,
    onCreateNew: () -> Unit,
    onQuickCreateFormat: (DocumentFormat) -> Unit
) {
    val isUnfiltered = state.filter.searchQuery.isBlank() &&
        state.filter.selectedFormat == null &&
        state.filter.selectedCollectionId == null &&
        state.filter.selectedTagId == null

    val continueItem = if (isUnfiltered) state.filteredDocuments.firstOrNull() else null
    val listItems = if (continueItem != null) {
        state.filteredDocuments.drop(1)
    } else {
        state.filteredDocuments
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sleek Pill Search Field
        OutlinedTextField(
            value = state.filter.searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.action_search_hint),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.cd_search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (state.filter.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("library_search_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Vibrant Format Filter Chips with Icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = state.filter.selectedFormat == null,
                onClick = { onSelectFormat(null) },
                label = { Text(stringResource(R.string.filter_all)) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("filter_chip_all")
            )
            val visibleFormats = remember(state.allDocuments, state.filter.selectedFormat) {
                val presentSecondary = DocumentFormat.secondaryFormats.filter { fmt ->
                    state.filter.selectedFormat == fmt ||
                        state.allDocuments.any { it.document.format == fmt }
                }
                DocumentFormat.primaryFormats + presentSecondary
            }
            visibleFormats.forEach { fmt ->
                val selected = state.filter.selectedFormat == fmt
                val accent = formatAccentColor(fmt)
                val container = formatContainerColor(fmt)
                FilterChip(
                    selected = selected,
                    onClick = { onSelectFormat(fmt) },
                    label = { Text(fmt.label) },
                    leadingIcon = {
                        Icon(
                            imageVector = formatIcon(fmt),
                            contentDescription = null,
                            tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = container,
                        selectedLabelColor = accent,
                        selectedLeadingIconColor = accent
                    ),
                    modifier = Modifier.testTag("filter_chip_${fmt.label.lowercase()}")
                )
            }
        }

        // Active collection/tag filter chips
        val activeCollection = state.collections.firstOrNull { it.id == state.filter.selectedCollectionId }
        val activeTag = state.tags.firstOrNull { it.id == state.filter.selectedTagId }
        if (activeCollection != null || activeTag != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeCollection?.let { col ->
                    InputChip(
                        selected = true,
                        onClick = onClearFilters,
                        label = { Text("Collection: ${col.name}") },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp)) }
                    )
                }
                activeTag?.let { tag ->
                    InputChip(
                        selected = true,
                        onClick = onClearFilters,
                        label = { Text("#${tag.name}") },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (state.filteredDocuments.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 88.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                if (state.allDocuments.isEmpty()) {
                    ModernEmptyState(
                        title = stringResource(R.string.empty_library_title),
                        subtitle = stringResource(R.string.empty_library_subtitle),
                        primaryActionLabel = stringResource(R.string.action_open_file),
                        onPrimaryAction = onOpenDevicePicker,
                        secondaryActionLabel = stringResource(R.string.action_new_document),
                        onSecondaryAction = onCreateNew,
                        onQuickCreateFormat = onQuickCreateFormat
                    )
                } else {
                    ModernEmptyState(
                        title = "No matching documents",
                        subtitle = "Try clearing your search or format filter to see all ${state.allDocuments.size} files.",
                        primaryActionLabel = "Clear Filters",
                        onPrimaryAction = onClearFilters,
                        showIllustration = false
                    )
                }
            }
        } else if (isWideScreen) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 320.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (continueItem != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        QuickContinueCard(
                            item = continueItem,
                            onOpenRead = { onOpenDocument(continueItem.document.id, false) },
                            onOpenEdit = { onOpenDocument(continueItem.document.id, true) }
                        )
                    }
                    if (listItems.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = "All Documents",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
                items(listItems, key = { it.document.id }) { item ->
                    DocumentCard(
                        item = item,
                        onClick = { onOpenDocument(item.document.id, false) },
                        onToggleFavorite = { onToggleFavorite(item.document.id) },
                        onMoreClick = { onMoreClick(item) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (continueItem != null) {
                    item(key = "quick_continue") {
                        QuickContinueCard(
                            item = continueItem,
                            onOpenRead = { onOpenDocument(continueItem.document.id, false) },
                            onOpenEdit = { onOpenDocument(continueItem.document.id, true) }
                        )
                    }
                    if (listItems.isNotEmpty()) {
                        item(key = "all_docs_header") {
                            Text(
                                text = "All Documents",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                            )
                        }
                    }
                }
                items(listItems, key = { it.document.id }) { item ->
                    DocumentCard(
                        item = item,
                        onClick = { onOpenDocument(item.document.id, false) },
                        onToggleFavorite = { onToggleFavorite(item.document.id) },
                        onMoreClick = { onMoreClick(item) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionsAndTagsContent(
    state: LibraryUiState,
    onSelectCollection: (Long) -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onCreateCollectionClick: () -> Unit,
    onSelectTag: (Long) -> Unit,
    onDeleteTag: (Long) -> Unit,
    onCreateTag: (String, String) -> Unit
) {
    var quickTagDraft by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Folder Collections", style = MaterialTheme.typography.headlineSmall)
                TextButton(
                    onClick = onCreateCollectionClick,
                    modifier = Modifier.testTag("create_collection_button")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Folder")
                }
            }
        }

        if (state.collections.isEmpty()) {
            item {
                ModernEmptyState(
                    title = stringResource(R.string.empty_collections_title),
                    subtitle = stringResource(R.string.empty_collections_subtitle),
                    primaryActionLabel = "New Collection",
                    onPrimaryAction = onCreateCollectionClick,
                    showIllustration = false
                )
            }
        } else {
            items(state.collections, key = { it.id }) { col ->
                val count = state.allDocuments.count { it.document.collectionId == col.id }
                val colColor = parseHexColor(col.colorHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onSelectCollection(col.id) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = colColor)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(col.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "$count ${if (count == 1) "document" else "documents"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteCollection(col.id) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Delete collection",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Text("Custom Tags", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = quickTagDraft,
                    onValueChange = { quickTagDraft = it },
                    placeholder = { Text("New tag name…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        if (quickTagDraft.isNotBlank()) {
                            onCreateTag(quickTagDraft.trim(), "#2563EB")
                            quickTagDraft = ""
                        }
                    },
                    enabled = quickTagDraft.isNotBlank(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Add")
                }
            }
        }

        item {
            if (state.tags.isEmpty()) {
                Text(
                    text = "No tags yet. Add one above or from any document's menu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.tags.forEach { tag ->
                        val count = state.allDocuments.count { doc -> doc.tags.any { it.id == tag.id } }
                        val tagColor = parseHexColor(tag.colorHex)
                        AssistChip(
                            onClick = { onSelectTag(tag.id) },
                            shape = RoundedCornerShape(12.dp),
                            label = { Text("#${tag.name} ($count)") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.LocalOffer,
                                    contentDescription = null,
                                    tint = tagColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Delete tag",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteTag(tag.id) }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesAndBookmarksContent(
    state: LibraryUiState,
    onOpenDocument: (Long, Int?) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onMoreClick: (DocumentWithMeta) -> Unit,
    onDeleteBookmark: (Long) -> Unit
) {
    val docById = remember(state.allDocuments) { state.allDocuments.associateBy { it.document.id } }

    if (state.favoriteDocuments.isEmpty() && state.allBookmarks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            ModernEmptyState(
                title = stringResource(R.string.empty_favorites_title),
                subtitle = stringResource(R.string.empty_favorites_subtitle),
                showIllustration = true
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (state.favoriteDocuments.isNotEmpty()) {
            item {
                Text("Starred Documents", style = MaterialTheme.typography.headlineSmall)
            }
            items(state.favoriteDocuments, key = { "fav_${it.document.id}" }) { item ->
                DocumentCard(
                    item = item,
                    onClick = { onOpenDocument(item.document.id, null) },
                    onToggleFavorite = { onToggleFavorite(item.document.id) },
                    onMoreClick = { onMoreClick(item) }
                )
            }
        }

        if (state.allBookmarks.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Saved Bookmarks", style = MaterialTheme.typography.headlineSmall)
            }
            items(state.allBookmarks, key = { "bm_${it.id}" }) { bm ->
                val parent = docById[bm.documentId]
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onOpenDocument(bm.documentId, bm.unitIndex) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = parent?.document?.displayName ?: "Document",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Remove bookmark",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
