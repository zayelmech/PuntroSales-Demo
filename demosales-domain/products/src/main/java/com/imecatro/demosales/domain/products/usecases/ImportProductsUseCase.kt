package com.imecatro.demosales.domain.products.usecases

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.core.model.ProductUnit
import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.core.onboarding.recordOnboardingProgress
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

class ImportProductsUseCase(
    private val productImportRepository: ProductImportRepository,
    private val productsRepository: ProductsRepository,
    private val onboardingProgress: OnboardingProgressRecorder,
    private val coroutineProvider: CoroutineProvider
) {
    suspend fun execute(input: ProductImportInput): Result<ProductImportResult> =
        withContext(coroutineProvider.io) {
            productImportResult {
                val mapping = input.mapping
                if (ProductImportField.NAME !in mapping || mapping.values.toSet().size != mapping.size ||
                    mapping.values.any { it !in input.table.headers.indices }) {
                    throw ProductImportException(ProductImportError.INVALID_MAPPING)
                }
                val products = input.table.rows.filter { row -> row.cells.any(String::isNotBlank) }.map { row ->
                    coroutineContext.ensureActive()
                    fun value(field: ProductImportField) = mapping[field]?.let { row.cells.getOrNull(it) }?.trim().orEmpty()
                    fun number(field: ProductImportField): Double {
                        val raw = value(field)
                        if (raw.isEmpty()) return 0.0
                        val compact = raw.replace(Regex("[\\s\\u00a0]"), "")
                        val normalized = when {
                            ',' in compact && '.' in compact -> if (compact.lastIndexOf(',') > compact.lastIndexOf('.'))
                                compact.replace(".", "").replace(',', '.') else compact.replace(",", "")
                            ',' in compact -> compact.replace(',', '.')
                            else -> compact
                        }
                        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() && (field != ProductImportField.PRICE || it >= 0) }
                            ?: throw ProductImportException(ProductImportError.INVALID_NUMBER, row.number, field)
                    }
                    val name = value(ProductImportField.NAME)
                    if (name.isBlank()) throw ProductImportException(ProductImportError.MISSING_NAME, row.number, ProductImportField.NAME)
                    ProductDomainModel(
                        id = value(ProductImportField.ID).toLongOrNull()?.takeIf { it > 0 },
                        name = name,
                        price = number(ProductImportField.PRICE),
                        currency = value(ProductImportField.CURRENCY).ifBlank { input.defaultCurrency },
                        unit = value(ProductImportField.UNIT).ifBlank { ProductUnit.Default.symbol },
                        stock = ProductStockDomainModel(number(ProductImportField.STOCK), 0.0, emptyList()),
                        details = value(ProductImportField.DETAILS),
                        imageUri = null,
                        category = value(ProductImportField.CATEGORY).takeIf(String::isNotBlank)?.let { ProductCategoryDomainModel(name = it) },
                        barcode = value(ProductImportField.BARCODE).takeIf(String::isNotBlank)
                    )
                }
                if (products.isEmpty()) throw ProductImportException(ProductImportError.EMPTY_FILE)
                val result = productImportRepository.importProducts(products, mapping.keys)
                recordOnboardingProgress {
                    onboardingProgress.recordProductCount(productsRepository.countProducts())
                }
                result
            }
        }
}
