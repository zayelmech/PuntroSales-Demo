package com.imecatro.products.ui.importing.state

import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportResult
import com.imecatro.demosales.domain.products.model.ProductImportTable

data class ProductImportUiState(
    val table: ProductImportTable? = null,
    val mapping: Map<ProductImportField, Int> = emptyMap(),
    val loading: Boolean = false,
    val importing: Boolean = false,
    val error: Throwable? = null,
    val result: ProductImportResult? = null
)
