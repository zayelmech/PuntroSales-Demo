package com.imecatro.demosales.domain.products.repository

import com.imecatro.demosales.domain.products.model.ProductDomainModel
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportResult
import com.imecatro.demosales.domain.products.model.ProductImportTable

interface ProductImportRepository {
    suspend fun readTable(documentUri: String): ProductImportTable

    /**
     * Persist the entire batch atomically. Match by ID, then barcode, then normalized name.
     * Generate missing IDs and retain existing values for fields absent from [fields].
     * Imported stock is an absolute quantity, never an additional movement on every retry.
     */
    suspend fun importProducts(
        products: List<ProductDomainModel>,
        fields: Set<ProductImportField>
    ): ProductImportResult
}
