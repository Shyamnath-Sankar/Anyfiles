package com.example.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.DocumentWithMeta
import com.example.data.model.DocBlock
import com.example.data.model.DocxDocModel
import com.example.data.model.EditableDocument
import com.example.data.model.InkStroke
import com.example.data.model.PdfDocModel
import com.example.data.model.PdfPageSpec
import com.example.data.model.PdfTextBlock
import com.example.data.model.PdfTextNote
import com.example.data.model.PptxDocModel
import com.example.data.model.ReaderPaperMode
import com.example.data.model.SheetData
import com.example.data.model.SlideItem
import com.example.data.model.SortDirection
import com.example.data.model.SpreadsheetDocModel
import com.example.data.model.TextCodeDocModel
import com.example.data.repository.FolioRepository
import com.example.engine.FormulaEvaluator
import com.example.engine.SaveResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchMatch(
    val unitIndex: Int, // pageIndex, blockIndex, slideIndex, or sheetRow
    val secondaryIndex: Int = 0, // sheetCol or sheetIndex
    val sheetIndex: Int = 0,
    val snippet: String = ""
)

sealed interface DocumentLoadState {
    data object Loading : DocumentLoadState
    data class Ready(val model: EditableDocument) : DocumentLoadState
    data class Error(val message: String) : DocumentLoadState
}

data class DocumentEditorUiState(
    val meta: DocumentWithMeta? = null,
    val loadState: DocumentLoadState = DocumentLoadState.Loading,
    val isEditMode: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val currentUnitIndex: Int = 0,
    val paperMode: ReaderPaperMode = ReaderPaperMode.PAPER,
    val fontScale: Float = 1.0f,
    val zoomScale: Float = 1.0f,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchMatches: List<SearchMatch> = emptyList(),
    val activeMatchCursor: Int = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val snackbarMessage: String? = null,
    val pendingSaveAsPrompt: Boolean = false,
    val selectedCell: Pair<Int, Int>? = null
)

class DocumentEditorViewModel(
    private val documentId: Long,
    private val initialEditMode: Boolean,
    private val initialUnitOverride: Int?,
    private val repository: FolioRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DocumentEditorUiState(isEditMode = initialEditMode))
    val uiState: StateFlow<DocumentEditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<EditableDocument>()
    private val redoStack = ArrayDeque<EditableDocument>()
    private var progressSaveJob: Job? = null

    private val pdfBitmapCache = object : LruCache<String, Bitmap>(12) {}

    init {
        observePreferences()
        observeMetaAndLoad()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            repository.userPreferences.collect { prefs ->
                _uiState.update {
                    it.copy(paperMode = prefs.readerPaperMode, fontScale = prefs.fontScale)
                }
            }
        }
    }

    private fun observeMetaAndLoad() {
        var loadedOnce = false
        viewModelScope.launch {
            repository.observeDocument(documentId).collect { meta ->
                _uiState.update { it.copy(meta = meta) }
                if (meta != null && !loadedOnce) {
                    loadedOnce = true
                    loadDocumentFromDisk(meta)
                } else if (meta == null && !loadedOnce) {
                    _uiState.update {
                        it.copy(loadState = DocumentLoadState.Error("Document record not found."))
                    }
                }
            }
        }
    }

    private fun loadDocumentFromDisk(meta: DocumentWithMeta) {
        viewModelScope.launch {
            _uiState.update { it.copy(loadState = DocumentLoadState.Loading) }
            val result = repository.engine.loadDocument(
                uriString = meta.document.uriString,
                format = meta.document.format,
                displayName = meta.document.displayName
            )
            result.onSuccess { model ->
                val startUnit = (initialUnitOverride ?: meta.document.lastPositionIndex)
                    .coerceIn(0, (model.unitCount - 1).coerceAtLeast(0))
                val adjustedModel = if (model is SpreadsheetDocModel && !model.isCsv) {
                    model.copy(activeSheetIndex = startUnit.coerceIn(0, (model.sheets.size - 1).coerceAtLeast(0)))
                } else {
                    model
                }
                _uiState.update {
                    it.copy(
                        loadState = DocumentLoadState.Ready(adjustedModel),
                        currentUnitIndex = startUnit,
                        hasUnsavedChanges = false
                    )
                }
                repository.updateReadingProgress(documentId, startUnit, adjustedModel.unitCount)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        loadState = DocumentLoadState.Error(
                            err.message ?: "Unable to open this file. It may be corrupted or moved."
                        )
                    )
                }
            }
        }
    }

    fun retryLoad() {
        _uiState.value.meta?.let { loadDocumentFromDisk(it) }
    }

    fun toggleEditMode() {
        _uiState.update { it.copy(isEditMode = !it.isEditMode) }
    }

    fun setCurrentUnitIndex(index: Int) {
        val model = currentModel() ?: return
        val clamped = index.coerceIn(0, (model.unitCount - 1).coerceAtLeast(0))
        if (_uiState.value.currentUnitIndex == clamped) return
        _uiState.update { it.copy(currentUnitIndex = clamped) }
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(350)
            repository.updateReadingProgress(documentId, clamped, model.unitCount)
        }
    }

    fun cyclePaperMode() {
        viewModelScope.launch {
            val next = _uiState.value.paperMode.next()
            repository.setReaderPaperMode(next)
        }
    }

    fun adjustFontScale(delta: Float) {
        viewModelScope.launch {
            val next = (_uiState.value.fontScale + delta).coerceIn(0.8f, 1.55f)
            repository.setFontScale(next)
        }
    }

    fun adjustZoom(newZoom: Float) {
        _uiState.update { it.copy(zoomScale = newZoom.coerceIn(0.75f, 3.0f)) }
    }

    fun zoomIn() = adjustZoom(_uiState.value.zoomScale + 0.2f)

    fun zoomOut() = adjustZoom(_uiState.value.zoomScale - 0.2f)

    fun resetZoom() = adjustZoom(1.0f)

    fun toggleFavorite() {
        viewModelScope.launch { repository.toggleFavorite(documentId) }
    }

    fun toggleCurrentBookmark() {
        val meta = _uiState.value.meta ?: return
        val unit = _uiState.value.currentUnitIndex
        val existing = meta.bookmarks.any { it.unitIndex == unit }
        val unitLabel = when (val model = currentModel()) {
            is PdfDocModel -> "Page ${unit + 1}"
            is PptxDocModel -> "Slide ${unit + 1}: ${model.slides.getOrNull(unit)?.title?.take(28).orEmpty()}"
            is SpreadsheetDocModel -> if (model.isCsv) "Row ${unit + 1}" else "Sheet: ${model.activeSheet.name}"
            is DocxDocModel -> "Section ${unit + 1}"
            is TextCodeDocModel -> "Line ${unit + 1}"
            null -> "Position ${unit + 1}"
        }
        viewModelScope.launch {
            repository.toggleBookmark(documentId, unit, unitLabel, existing)
            _uiState.update {
                it.copy(snackbarMessage = if (existing) "Bookmark removed" else "Bookmarked $unitLabel")
            }
        }
    }

    // --- Search ---

    fun toggleSearch() {
        _uiState.update { state ->
            if (state.isSearchOpen) {
                state.copy(isSearchOpen = false, searchQuery = "", searchMatches = emptyList(), activeMatchCursor = 0)
            } else {
                state.copy(isSearchOpen = true)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        val model = currentModel()
        val matches = if (model == null || query.isBlank()) emptyList() else findMatches(model, query.trim())
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchMatches = matches,
                activeMatchCursor = 0
            )
        }
        matches.firstOrNull()?.let { jumpToMatch(it) }
    }

    fun nextSearchMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val nextCursor = (_uiState.value.activeMatchCursor + 1) % matches.size
        _uiState.update { it.copy(activeMatchCursor = nextCursor) }
        jumpToMatch(matches[nextCursor])
    }

    fun prevSearchMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val prevCursor = if (_uiState.value.activeMatchCursor - 1 < 0) matches.lastIndex else _uiState.value.activeMatchCursor - 1
        _uiState.update { it.copy(activeMatchCursor = prevCursor) }
        jumpToMatch(matches[prevCursor])
    }

    private fun jumpToMatch(match: SearchMatch) {
        val model = currentModel()
        if (model is SpreadsheetDocModel) {
            if (match.sheetIndex != model.activeSheetIndex) {
                val updated = model.copy(activeSheetIndex = match.sheetIndex)
                _uiState.update {
                    it.copy(
                        loadState = DocumentLoadState.Ready(updated),
                        selectedCell = match.unitIndex to match.secondaryIndex,
                        currentUnitIndex = if (model.isCsv) match.unitIndex else match.sheetIndex
                    )
                }
            } else {
                _uiState.update { it.copy(selectedCell = match.unitIndex to match.secondaryIndex) }
            }
        } else {
            setCurrentUnitIndex(match.unitIndex)
        }
    }

    private fun findMatches(model: EditableDocument, query: String): List<SearchMatch> {
        val q = query.lowercase()
        val results = mutableListOf<SearchMatch>()
        when (model) {
            is PdfDocModel -> {
                model.pages.forEachIndexed { pIdx, page ->
                    val inText = page.activeText.lowercase().contains(q)
                    val inNotes = page.notes.any { it.text.lowercase().contains(q) }
                    if (inText || inNotes) {
                        results.add(SearchMatch(unitIndex = pIdx, snippet = "Page ${pIdx + 1}"))
                    }
                }
            }
            is DocxDocModel -> {
                model.blocks.forEachIndexed { bIdx, block ->
                    val text = when (block) {
                        is DocBlock.Heading -> block.text
                        is DocBlock.Paragraph -> block.text
                        is DocBlock.BulletItem -> block.text
                        is DocBlock.TableBlock -> block.rows.flatten().joinToString(" ")
                    }
                    if (text.lowercase().contains(q)) {
                        results.add(SearchMatch(unitIndex = bIdx, snippet = text.take(40)))
                    }
                }
            }
            is PptxDocModel -> {
                model.slides.forEachIndexed { sIdx, slide ->
                    val combined = listOf(slide.title, slide.subtitle, slide.notes) + slide.bullets
                    if (combined.any { it.lowercase().contains(q) }) {
                        results.add(SearchMatch(unitIndex = sIdx, snippet = slide.title))
                    }
                }
            }
            is SpreadsheetDocModel -> {
                model.sheets.forEachIndexed { sIdx, sheet ->
                    sheet.rows.forEachIndexed { rIdx, row ->
                        row.forEachIndexed { cIdx, raw ->
                            val disp = FormulaEvaluator.evaluateDisplayValue(
                                rawValue = raw,
                                rows = sheet.rows,
                                rowIndex = rIdx,
                                colIndex = cIdx,
                                cachedValues = sheet.cachedFormulaValues
                            )
                            if (raw.lowercase().contains(q) || disp.lowercase().contains(q)) {
                                results.add(
                                    SearchMatch(
                                        unitIndex = rIdx,
                                        secondaryIndex = cIdx,
                                        sheetIndex = sIdx,
                                        snippet = disp
                                    )
                                )
                            }
                        }
                    }
                }
            }
            is TextCodeDocModel -> {
                model.content.lines().forEachIndexed { lineIdx, line ->
                    if (line.lowercase().contains(q)) {
                        results.add(SearchMatch(unitIndex = lineIdx, snippet = line.trim().take(48)))
                    }
                }
            }
        }
        return results
    }

    // --- Undo / Redo / Mutate Helper ---

    private fun currentModel(): EditableDocument? =
        (_uiState.value.loadState as? DocumentLoadState.Ready)?.model

    private fun applyMutation(newModel: EditableDocument, recordUndo: Boolean = true) {
        val old = currentModel()
        if (recordUndo && old != null) {
            if (undoStack.size >= 30) undoStack.removeFirst()
            undoStack.addLast(old)
            redoStack.clear()
        }
        val query = _uiState.value.searchQuery
        val matches = if (query.isBlank()) emptyList() else findMatches(newModel, query.trim())
        _uiState.update {
            it.copy(
                loadState = DocumentLoadState.Ready(newModel),
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                searchMatches = matches
            )
        }
    }

    fun undo() {
        val current = currentModel() ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current)
        if (prev is PdfDocModel) pdfBitmapCache.evictAll()
        _uiState.update {
            it.copy(
                loadState = DocumentLoadState.Ready(prev),
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    fun redo() {
        val current = currentModel() ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(current)
        if (next is PdfDocModel) pdfBitmapCache.evictAll()
        _uiState.update {
            it.copy(
                loadState = DocumentLoadState.Ready(next),
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    // --- PDF Rendering & Editing ---

    suspend fun renderPdfPage(spec: PdfPageSpec, targetWidthPx: Int): Bitmap? {
        val model = currentModel() as? PdfDocModel ?: return null
        val cacheKey = "${model.sourceUriString}_${spec.id}_${spec.originalPageIndex}_${spec.rotationDegrees}_$targetWidthPx"
        pdfBitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                repository.engine.pdfEngine.renderPageBitmap(model.sourceUriString, spec, targetWidthPx).also {
                    pdfBitmapCache.put(cacheKey, it)
                }
            }.getOrNull()
        }
    }

    fun updatePdfTextBlock(pageIndex: Int, blockId: String, newText: String) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val target = model.pages[pageIndex]
        val existing = target.textBlocks.firstOrNull { it.id == blockId } ?: return
        if (existing.text == newText && (existing.isModified || existing.isNewBlock)) return
        val updatedBlocks = target.textBlocks.map { block ->
            if (block.id == blockId) {
                block.copy(
                    text = newText,
                    isModified = block.isModified || newText != block.originalText
                )
            } else block
        }
        val updatedPages = model.pages.toMutableList()
        updatedPages[pageIndex] = target.copy(
            textBlocks = updatedBlocks,
            extractedText = updatedBlocks.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }.joinToString("\n")
        )
        applyMutation(model.copy(pages = updatedPages))
    }

    fun addPdfInlineTextBlock(pageIndex: Int, xRatio: Float, yRatio: Float): String? {
        val model = currentModel() as? PdfDocModel ?: return null
        if (pageIndex !in model.pages.indices) return null
        val target = model.pages[pageIndex]
        val newBlock = PdfTextBlock(
            originalText = "",
            text = "",
            xRatio = xRatio.coerceIn(0.03f, 0.78f),
            yRatio = yRatio.coerceIn(0.03f, 0.90f),
            widthRatio = 0.36f,
            heightRatio = 0.032f,
            fontSizeRatio = 0.023f,
            isBold = false,
            isModified = true,
            isNewBlock = true
        )
        val updatedPages = model.pages.toMutableList()
        updatedPages[pageIndex] = target.copy(textBlocks = target.textBlocks + newBlock)
        applyMutation(model.copy(pages = updatedPages))
        return newBlock.id
    }

    fun updatePdfTextBlockStyle(
        pageIndex: Int,
        blockId: String,
        fontSizeDeltaRatio: Float = 0f,
        toggleBold: Boolean = false
    ) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val target = model.pages[pageIndex]
        val updatedBlocks = target.textBlocks.map { block ->
            if (block.id == blockId) {
                block.copy(
                    fontSizeRatio = (block.fontSizeRatio + fontSizeDeltaRatio).coerceIn(0.012f, 0.095f),
                    isBold = if (toggleBold) !block.isBold else block.isBold,
                    isModified = true
                )
            } else block
        }
        val updatedPages = model.pages.toMutableList()
        updatedPages[pageIndex] = target.copy(textBlocks = updatedBlocks)
        applyMutation(model.copy(pages = updatedPages))
    }

    fun deletePdfTextBlock(pageIndex: Int, blockId: String) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val target = model.pages[pageIndex]
        val existing = target.textBlocks.firstOrNull { it.id == blockId } ?: return
        val updatedBlocks = if (existing.isNewBlock) {
            target.textBlocks.filterNot { it.id == blockId }
        } else {
            target.textBlocks.map { block ->
                if (block.id == blockId) block.copy(text = "", isModified = true) else block
            }
        }
        val updatedPages = model.pages.toMutableList()
        updatedPages[pageIndex] = target.copy(
            textBlocks = updatedBlocks,
            extractedText = updatedBlocks.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }.joinToString("\n")
        )
        applyMutation(model.copy(pages = updatedPages))
    }

    fun addPdfStroke(pageIndex: Int, stroke: InkStroke) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val updatedPages = model.pages.toMutableList()
        val target = updatedPages[pageIndex]
        updatedPages[pageIndex] = target.copy(strokes = target.strokes + stroke)
        applyMutation(model.copy(pages = updatedPages))
    }

    fun addPdfTextNote(pageIndex: Int, note: PdfTextNote) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val updatedPages = model.pages.toMutableList()
        val target = updatedPages[pageIndex]
        updatedPages[pageIndex] = target.copy(notes = target.notes + note)
        applyMutation(model.copy(pages = updatedPages))
    }

    fun deletePdfTextNote(pageIndex: Int, noteId: String) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val updatedPages = model.pages.toMutableList()
        val target = updatedPages[pageIndex]
        updatedPages[pageIndex] = target.copy(notes = target.notes.filterNot { it.id == noteId })
        applyMutation(model.copy(pages = updatedPages))
    }

    fun clearPdfPageAnnotations(pageIndex: Int) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val updatedPages = model.pages.toMutableList()
        val target = updatedPages[pageIndex]
        updatedPages[pageIndex] = target.copy(strokes = emptyList(), notes = emptyList())
        applyMutation(model.copy(pages = updatedPages))
    }

    fun rotatePdfPage(pageIndex: Int) {
        val model = currentModel() as? PdfDocModel ?: return
        if (pageIndex !in model.pages.indices) return
        val updatedPages = model.pages.toMutableList()
        val target = updatedPages[pageIndex]
        updatedPages[pageIndex] = target.copy(rotationDegrees = (target.rotationDegrees + 90) % 360)
        applyMutation(model.copy(pages = updatedPages))
    }

    fun appendBlankPdfPage() {
        val model = currentModel() as? PdfDocModel ?: return
        val newPages = model.pages + PdfPageSpec(originalPageIndex = null)
        applyMutation(model.copy(pages = newPages))
        setCurrentUnitIndex(newPages.lastIndex)
        _uiState.update { it.copy(snackbarMessage = "Added blank ruled page") }
    }

    fun deletePdfPage(pageIndex: Int) {
        val model = currentModel() as? PdfDocModel ?: return
        if (model.pages.size <= 1 || pageIndex !in model.pages.indices) {
            _uiState.update { it.copy(snackbarMessage = "A PDF must have at least one page.") }
            return
        }
        val newPages = model.pages.toMutableList().apply { removeAt(pageIndex) }
        applyMutation(model.copy(pages = newPages))
        setCurrentUnitIndex(pageIndex.coerceAtMost(newPages.lastIndex))
    }

    // --- DOCX Editing ---

    fun updateDocxBlock(blockId: String, updated: DocBlock) {
        val model = currentModel() as? DocxDocModel ?: return
        val newBlocks = model.blocks.map { if (it.id == blockId) updated else it }
        applyMutation(model.copy(blocks = newBlocks))
    }

    fun addDocxBlock(newBlock: DocBlock, afterBlockId: String? = null) {
        val model = currentModel() as? DocxDocModel ?: return
        val list = model.blocks.toMutableList()
        val idx = afterBlockId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
        if (idx >= 0) list.add(idx + 1, newBlock) else list.add(newBlock)
        applyMutation(model.copy(blocks = list))
    }

    fun deleteDocxBlock(blockId: String) {
        val model = currentModel() as? DocxDocModel ?: return
        if (model.blocks.size <= 1) return
        applyMutation(model.copy(blocks = model.blocks.filterNot { it.id == blockId }))
    }

    fun moveDocxBlock(blockId: String, delta: Int) {
        val model = currentModel() as? DocxDocModel ?: return
        val list = model.blocks.toMutableList()
        val idx = list.indexOfFirst { it.id == blockId }
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (idx < 0 || idx == target) return
        val item = list.removeAt(idx)
        list.add(target, item)
        applyMutation(model.copy(blocks = list))
    }

    fun addDocxTableRow(blockId: String) {
        val model = currentModel() as? DocxDocModel ?: return
        val updated = model.blocks.map { blk ->
            if (blk is DocBlock.TableBlock && blk.id == blockId) {
                val cols = blk.rows.firstOrNull()?.size?.coerceAtLeast(1) ?: 2
                blk.copy(rows = blk.rows + listOf(List(cols) { "" }))
            } else blk
        }
        applyMutation(model.copy(blocks = updated))
    }

    fun addDocxTableColumn(blockId: String) {
        val model = currentModel() as? DocxDocModel ?: return
        val updated = model.blocks.map { blk ->
            if (blk is DocBlock.TableBlock && blk.id == blockId) {
                blk.copy(rows = blk.rows.mapIndexed { rIdx, row ->
                    row + if (rIdx == 0) "Col ${row.size + 1}" else ""
                })
            } else blk
        }
        applyMutation(model.copy(blocks = updated))
    }

    // --- PPTX Editing ---

    fun updateSlide(index: Int, transform: (SlideItem) -> SlideItem) {
        val model = currentModel() as? PptxDocModel ?: return
        if (index !in model.slides.indices) return
        val list = model.slides.toMutableList()
        list[index] = transform(list[index])
        applyMutation(model.copy(slides = list))
    }

    fun addSlide(afterIndex: Int) {
        val model = currentModel() as? PptxDocModel ?: return
        val insertIdx = (afterIndex + 1).coerceIn(0, model.slides.size)
        val accents = listOf("#234B6E", "#C45E2A", "#2A7250", "#8B3A3A", "#2E6F73")
        val newSlide = SlideItem(
            title = "New Slide ${model.slides.size + 1}",
            subtitle = "",
            bullets = listOf("Key point 1", "Key point 2"),
            notes = "",
            accentHex = accents[model.slides.size % accents.size]
        )
        val list = model.slides.toMutableList().apply { add(insertIdx, newSlide) }
        applyMutation(model.copy(slides = list))
        setCurrentUnitIndex(insertIdx)
    }

    fun duplicateSlide(index: Int) {
        val model = currentModel() as? PptxDocModel ?: return
        if (index !in model.slides.indices) return
        val copy = model.slides[index].copy(id = java.util.UUID.randomUUID().toString())
        val list = model.slides.toMutableList().apply { add(index + 1, copy) }
        applyMutation(model.copy(slides = list))
        setCurrentUnitIndex(index + 1)
    }

    fun deleteSlide(index: Int) {
        val model = currentModel() as? PptxDocModel ?: return
        if (model.slides.size <= 1 || index !in model.slides.indices) {
            _uiState.update { it.copy(snackbarMessage = "A presentation must have at least one slide.") }
            return
        }
        val list = model.slides.toMutableList().apply { removeAt(index) }
        applyMutation(model.copy(slides = list))
        setCurrentUnitIndex(index.coerceAtMost(list.lastIndex))
    }

    fun moveSlide(index: Int, delta: Int) {
        val model = currentModel() as? PptxDocModel ?: return
        val target = (index + delta).coerceIn(0, model.slides.lastIndex)
        if (index !in model.slides.indices || index == target) return
        val list = model.slides.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        applyMutation(model.copy(slides = list))
        setCurrentUnitIndex(target)
    }

    // --- Spreadsheet (XLSX & CSV) Editing ---

    fun selectCell(row: Int, col: Int) {
        _uiState.update { it.copy(selectedCell = row to col) }
    }

    fun selectSheet(index: Int) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        if (index !in model.sheets.indices) return
        _uiState.update {
            it.copy(
                loadState = DocumentLoadState.Ready(model.copy(activeSheetIndex = index)),
                selectedCell = null
            )
        }
        if (!model.isCsv) setCurrentUnitIndex(index)
    }

    fun updateCell(row: Int, col: Int, value: String) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        val newRows = sheet.rows.toMutableList()
        while (newRows.size <= row) newRows.add(List(sheet.columnCount) { "" })
        val targetRow = newRows[row].toMutableList()
        while (targetRow.size <= col) targetRow.add("")
        targetRow[col] = value
        newRows[row] = targetRow
        val updatedCache = sheet.cachedFormulaValues - (row to col)
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(rows = newRows, cachedFormulaValues = updatedCache)
        }
        applyMutation(model.copy(sheets = updatedSheets))
    }

    fun addSpreadsheetRow() {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        val newRows = sheet.rows + listOf(List(sheet.columnCount) { "" })
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(rows = newRows)
        }
        applyMutation(model.copy(sheets = updatedSheets))
        _uiState.update { it.copy(selectedCell = newRows.lastIndex to 0) }
    }

    fun deleteSpreadsheetRow(rowIndex: Int) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        if (sheet.rows.size <= 1 || rowIndex !in sheet.rows.indices) return
        val newRows = sheet.rows.toMutableList().apply { removeAt(rowIndex) }
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(rows = newRows)
        }
        applyMutation(model.copy(sheets = updatedSheets))
        _uiState.update { it.copy(selectedCell = null) }
    }

    fun addSpreadsheetColumn() {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        val newColIdx = sheet.columnCount
        val newRows = sheet.rows.mapIndexed { rIdx, r ->
            r + if (rIdx == 0 && sheet.treatFirstRowAsHeader) "Col ${FormulaEvaluator.columnIndexToName(newColIdx)}" else ""
        }
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(rows = newRows)
        }
        applyMutation(model.copy(sheets = updatedSheets))
    }

    fun deleteSpreadsheetColumn(colIndex: Int) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        if (sheet.columnCount <= 1 || colIndex !in 0 until sheet.columnCount) return
        val newRows = sheet.rows.map { r ->
            r.filterIndexed { idx, _ -> idx != colIndex }
        }
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(rows = newRows, sortColumn = null, sortDirection = SortDirection.NONE)
        }
        applyMutation(model.copy(sheets = updatedSheets))
        _uiState.update { it.copy(selectedCell = null) }
    }

    fun toggleColumnSort(colIndex: Int) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        if (sheet.rows.size <= 1) return
        val nextDir = if (sheet.sortColumn == colIndex) {
            when (sheet.sortDirection) {
                SortDirection.NONE -> SortDirection.ASCENDING
                SortDirection.ASCENDING -> SortDirection.DESCENDING
                SortDirection.DESCENDING -> SortDirection.NONE
            }
        } else {
            SortDirection.ASCENDING
        }

        val headerCount = if (sheet.treatFirstRowAsHeader) 1 else 0
        val headerRows = sheet.rows.take(headerCount)
        val dataRows = sheet.rows.drop(headerCount)

        val sortedData = when (nextDir) {
            SortDirection.NONE -> dataRows
            SortDirection.ASCENDING -> dataRows.sortedWith(compareByCell(colIndex, sheet.rows, ascending = true))
            SortDirection.DESCENDING -> dataRows.sortedWith(compareByCell(colIndex, sheet.rows, ascending = false))
        }

        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(
                rows = headerRows + sortedData,
                sortColumn = if (nextDir == SortDirection.NONE) null else colIndex,
                sortDirection = nextDir
            )
        }
        applyMutation(model.copy(sheets = updatedSheets))
    }

    fun toggleHeaderRow() {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        val sheet = model.activeSheet
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = sheet.copy(treatFirstRowAsHeader = !sheet.treatFirstRowAsHeader)
        }
        _uiState.update { it.copy(loadState = DocumentLoadState.Ready(model.copy(sheets = updatedSheets))) }
    }

    fun addSheet(name: String) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        if (model.isCsv) return
        val clean = name.trim().ifBlank { "Sheet${model.sheets.size + 1}" }
        val newSheet = SheetData(
            name = clean,
            rows = listOf(listOf("Column A", "Column B", "Column C"), listOf("", "", ""))
        )
        val updated = model.copy(sheets = model.sheets + newSheet, activeSheetIndex = model.sheets.size)
        applyMutation(updated)
        setCurrentUnitIndex(updated.activeSheetIndex)
    }

    fun renameActiveSheet(newName: String) {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        if (model.isCsv || newName.isBlank()) return
        val updatedSheets = model.sheets.toMutableList().apply {
            this[model.activeSheetIndex] = this[model.activeSheetIndex].copy(name = newName.trim())
        }
        applyMutation(model.copy(sheets = updatedSheets))
    }

    fun deleteActiveSheet() {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        if (model.isCsv || model.sheets.size <= 1) return
        val updatedSheets = model.sheets.toMutableList().apply { removeAt(model.activeSheetIndex) }
        val nextIdx = model.activeSheetIndex.coerceAtMost(updatedSheets.lastIndex)
        applyMutation(model.copy(sheets = updatedSheets, activeSheetIndex = nextIdx))
        setCurrentUnitIndex(nextIdx)
    }

    fun duplicateActiveSheet() {
        val model = currentModel() as? SpreadsheetDocModel ?: return
        if (model.isCsv) return
        val current = model.activeSheet
        val copySheet = SheetData(
            name = "${current.name} Copy",
            rows = current.rows.map { it.toList() },
            treatFirstRowAsHeader = current.treatFirstRowAsHeader
        )
        val insertIdx = (model.activeSheetIndex + 1).coerceAtMost(model.sheets.size)
        val updatedSheets = model.sheets.toMutableList().apply { add(insertIdx, copySheet) }
        applyMutation(model.copy(sheets = updatedSheets, activeSheetIndex = insertIdx))
        setCurrentUnitIndex(insertIdx)
        _uiState.update { it.copy(snackbarMessage = "Duplicated sheet as ${copySheet.name}") }
    }

    private fun compareByCell(
        col: Int,
        allRows: List<List<String>>,
        ascending: Boolean
    ): Comparator<List<String>> = Comparator { a, b ->
        val rawA = FormulaEvaluator.evaluateDisplayValue(a.getOrElse(col) { "" }, allRows).trim()
        val rawB = FormulaEvaluator.evaluateDisplayValue(b.getOrElse(col) { "" }, allRows).trim()
        val numA = rawA.replace("$", "").replace(",", "").toDoubleOrNull()
        val numB = rawB.replace("$", "").replace(",", "").toDoubleOrNull()
        val cmp = if (numA != null && numB != null) {
            numA.compareTo(numB)
        } else {
            rawA.compareTo(rawB, ignoreCase = true)
        }
        if (ascending) cmp else -cmp
    }

    // --- HTML, Markdown & Text/Code Editing ---

    fun updateTextCodeContent(newContent: String) {
        val model = currentModel() as? TextCodeDocModel ?: return
        if (model.isBinaryPreview || model.content == newContent) return
        applyMutation(model.copy(content = newContent))
    }

    // --- Save & Export ---

    fun saveInPlace(onSavedSuccessfully: (() -> Unit)? = null) {
        val meta = _uiState.value.meta ?: return
        val model = currentModel() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            when (val res = repository.engine.saveDocumentInPlace(meta.document.uriString, meta.document.format, model)) {
                is SaveResult.Saved -> {
                    repository.updateAfterSave(documentId, res.sizeBytes, res.totalUnits)
                    if (model is PdfDocModel) {
                        pdfBitmapCache.evictAll()
                        // Reload flattened PDF so annotations are baked into fresh pages cleanly
                        val reloaded = repository.engine.loadDocument(
                            meta.document.uriString,
                            meta.document.format,
                            meta.document.displayName
                        ).getOrNull()
                        if (reloaded != null) {
                            _uiState.update { it.copy(loadState = DocumentLoadState.Ready(reloaded)) }
                        }
                    }
                    undoStack.clear()
                    redoStack.clear()
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            hasUnsavedChanges = false,
                            canUndo = false,
                            canRedo = false,
                            snackbarMessage = "Saved ${meta.document.displayName}"
                        )
                    }
                    onSavedSuccessfully?.invoke()
                }
                is SaveResult.RequiresSaveAs -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            pendingSaveAsPrompt = true,
                            snackbarMessage = res.reason
                        )
                    }
                }
                is SaveResult.Error -> {
                    _uiState.update {
                        it.copy(isSaving = false, snackbarMessage = res.message)
                    }
                }
            }
        }
    }

    fun exportToExternalUri(targetUri: Uri, onExported: (() -> Unit)? = null) {
        val meta = _uiState.value.meta ?: return
        val model = currentModel() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, pendingSaveAsPrompt = false) }
            val result = repository.engine.exportToUri(targetUri, meta.document.format, model)
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        hasUnsavedChanges = false,
                        snackbarMessage = "Exported copy successfully"
                    )
                }
                onExported?.invoke()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        snackbarMessage = err.message ?: "Export failed."
                    )
                }
            }
        }
    }

    fun consumePendingSaveAs() {
        _uiState.update { it.copy(pendingSaveAsPrompt = false) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        pdfBitmapCache.evictAll()
    }

    class Factory(
        private val documentId: Long,
        private val initialEditMode: Boolean,
        private val initialUnitOverride: Int?,
        private val repository: FolioRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DocumentEditorViewModel(documentId, initialEditMode, initialUnitOverride, repository) as T
        }
    }
}
