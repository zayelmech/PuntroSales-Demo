package com.imecatro.products.ui.importing.viewmodel

import androidx.annotation.MainThread
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportInput
import com.imecatro.demosales.domain.products.model.ProductImportResult
import com.imecatro.demosales.domain.products.usecases.ImportProductsUseCase
import com.imecatro.demosales.domain.products.usecases.ReadProductImportUseCase
import com.imecatro.demosales.domain.products.usecases.SuggestProductImportMappingUseCase
import com.imecatro.demosales.ui.theme.architect.isLoading
import com.imecatro.products.ui.R
import com.imecatro.products.ui.importing.mappers.ProductImportErrorMapper
import com.imecatro.products.ui.importing.state.ProductImportUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ProductImportViewModel @Inject constructor(
    private val readFile: ReadProductImportUseCase,
    private val suggestMapping: SuggestProductImportMappingUseCase,
    private val importProducts: ImportProductsUseCase,
    private val savedStateHandle: SavedStateHandle,
    private val coroutineProvider: CoroutineProvider,
    private val errorMapper: ProductImportErrorMapper
) : ViewModel() {
    private val _uiState: MutableStateFlow<ProductImportUiState> = MutableStateFlow(
        ProductImportUiState.idle.copy(
            result = savedStateHandle.get<Int>(KEY_INSERTED)?.let {
                ProductImportResult(it, savedStateHandle[KEY_UPDATED] ?: 0)
            }
        )
    )
    val uiState: StateFlow<ProductImportUiState> = _uiState.asStateFlow()

    @MainThread
    fun load(documentUri: String) {
        if (uiState.value.let { it.isLoading || it.table != null || it.result != null }) return
        // SavedStateHandle belongs to Main; decode and suggest matches in the worker coroutine.
        val savedMapping = savedStateHandle.get<ArrayList<String>>(KEY_MAPPING)?.toList()
        _uiState.update { it.copy(isReadingFile = true, errorMessage = null) }
        viewModelScope.launch(coroutineProvider.io) {
            readFile.execute(documentUri).onSuccess { table ->
                val mapping = restoreMapping(savedMapping, table.headers.indices) ?: suggestMapping(table.headers)
                _uiState.update { it.copy(table = table, mapping = mapping, isReadingFile = false) }
            }.onFailure { error ->
                val message = errorMapper.toErrorMessage(error, R.string.import_read_error)
                _uiState.update { it.copy(isReadingFile = false, errorMessage = message) }
            }
        }
    }

    @MainThread
    fun match(field: ProductImportField, column: Int?) {
        val current = uiState.value
        if (current.isLoading || current.result != null) return
        if (column != null && column !in current.table?.headers.orEmpty().indices) return
        val mapping = current.mapping.toMutableMap().apply {
            remove(field)
            if (column != null) {
                entries.removeAll { it.value == column }
                put(field, column)
            }
        }
        savedStateHandle[KEY_MAPPING] = ArrayList(mapping.map { "${it.key.name}$MAPPING_SEPARATOR${it.value}" })
        _uiState.update { it.copy(mapping = mapping, errorMessage = null) }
    }

    @MainThread
    fun import(defaultCurrency: String) {
        val current = uiState.value
        val table = current.table ?: return
        if (current.isLoading || current.result != null || ProductImportField.NAME !in current.mapping) return
        _uiState.update { it.copy(isImporting = true, errorMessage = null) }
        viewModelScope.launch(coroutineProvider.io) {
            importProducts.execute(ProductImportInput(table, current.mapping, defaultCurrency))
                .onSuccess { result ->
                    withContext(coroutineProvider.main) {
                        savedStateHandle[KEY_INSERTED] = result.inserted
                        savedStateHandle[KEY_UPDATED] = result.updated
                        _uiState.update { it.copy(isImporting = false, result = result) }
                    }
                }.onFailure { error ->
                    val message = errorMapper.toErrorMessage(error, R.string.import_save_error)
                    _uiState.update { it.copy(isImporting = false, errorMessage = message) }
                }
        }
    }

    private fun restoreMapping(entries: List<String>?, columns: IntRange): Map<ProductImportField, Int>? {
        if (entries == null) return null
        val mapping = mutableMapOf<ProductImportField, Int>()
        for (entry in entries) {
            val parts = entry.split(MAPPING_SEPARATOR, limit = 2)
            val field = ProductImportField.entries.firstOrNull { it.name == parts.firstOrNull() } ?: return null
            val column = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in columns } ?: return null
            if (field in mapping || column in mapping.values) return null
            mapping[field] = column
        }
        return mapping
    }

    private companion object {
        const val KEY_INSERTED = "import_inserted"
        const val KEY_UPDATED = "import_updated"
        const val KEY_MAPPING = "import_mapping"
        const val MAPPING_SEPARATOR = ':'
    }
}
