package com.imecatro.products.ui.importing.state

import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportResult
import com.imecatro.demosales.domain.products.model.ProductImportTable
import com.imecatro.demosales.ui.theme.architect.ErrorUiModel
import com.imecatro.demosales.ui.theme.architect.Idle
import com.imecatro.demosales.ui.theme.architect.UiState

data class ProductImportUiState(
    val table: ProductImportTable? = null,
    val mapping: Map<ProductImportField, Int> = emptyMap(),
    val isReadingFile: Boolean = false,
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val result: ProductImportResult? = null
) : UiState {
    override fun isFetchingOrProcessingData(): Boolean = isReadingFile || isImporting

    override fun getError(): ErrorUiModel? = errorMessage?.let { ErrorUiModel(message = it) }

    companion object : Idle<ProductImportUiState> {
        override val idle: ProductImportUiState
            get() = ProductImportUiState()
    }
}
