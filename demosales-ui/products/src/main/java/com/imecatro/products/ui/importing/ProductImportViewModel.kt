package com.imecatro.products.ui.importing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.usecases.ImportProductsUseCase
import com.imecatro.demosales.domain.products.usecases.ReadProductImportUseCase
import com.imecatro.demosales.domain.products.usecases.SuggestProductImportMappingUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProductImportUiState(
    val table: ProductImportTable? = null,
    val mapping: Map<ProductImportField, Int> = emptyMap(),
    val loading: Boolean = false,
    val importing: Boolean = false,
    val error: Throwable? = null,
    val result: ProductImportResult? = null
)

@HiltViewModel
class ProductImportViewModel @Inject constructor(
    private val readFile: ReadProductImportUseCase,
    private val suggestMapping: SuggestProductImportMappingUseCase,
    private val importProducts: ImportProductsUseCase,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(ProductImportUiState(result =
        savedStateHandle.get<Int>("import_inserted")?.let { ProductImportResult(it, savedStateHandle["import_updated"] ?: 0) }))
    val state = _state.asStateFlow()

    fun load(documentUri: String) {
        if (_state.value.let { it.loading || it.table != null || it.result != null }) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            readFile.execute(documentUri).onSuccess { table ->
                val restored = savedStateHandle.get<ArrayList<String>>("import_mapping")?.associate { entry ->
                    val (field, column) = entry.split(':')
                    ProductImportField.valueOf(field) to column.toInt()
                }
                _state.update { it.copy(table = table, mapping = restored ?: suggestMapping(table.headers), loading = false) }
            }.onFailure { error -> _state.update { it.copy(loading = false, error = error) } }
        }
    }

    fun match(field: ProductImportField, column: Int?) {
        if (_state.value.importing) return
        _state.update { state ->
            val mapping = state.mapping.toMutableMap().apply {
                remove(field)
                if (column != null) {
                    entries.removeAll { it.value == column }
                    put(field, column)
                }
            }
            savedStateHandle["import_mapping"] = ArrayList(mapping.map { "${it.key.name}:${it.value}" })
            state.copy(mapping = mapping, error = null)
        }
    }

    fun import(defaultCurrency: String) {
        val current = _state.value
        val table = current.table ?: return
        if (current.importing || current.result != null || ProductImportField.NAME !in current.mapping) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            importProducts.execute(ProductImportInput(table, current.mapping, defaultCurrency))
                .onSuccess { result ->
                    savedStateHandle["import_inserted"] = result.inserted
                    savedStateHandle["import_updated"] = result.updated
                    _state.update { it.copy(importing = false, result = result) }
                }.onFailure { error -> _state.update { it.copy(importing = false, error = error) } }
        }
    }
}
