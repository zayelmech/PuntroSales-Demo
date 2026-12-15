package com.imecatro.demosales.domain.products.products.usecases

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import com.imecatro.demosales.domain.products.usecases.ImportProductsUseCase
import com.imecatro.demosales.domain.products.usecases.SuggestProductImportMappingUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ImportProductsUseCaseTest {
    @Test fun `suggests Spanish and English headers independent of their order`() {
        val mapping = SuggestProductImportMappingUseCase()(listOf("Código de barras", "Stock", "Precio de venta", "Nombre", "ID", "Unidad", "Categoría"))
        assertEquals(3, mapping[ProductImportField.NAME])
        assertEquals(0, mapping[ProductImportField.BARCODE])
        assertEquals(6, mapping[ProductImportField.CATEGORY])
        assertEquals(mapping.size, mapping.values.toSet().size)
        assertEquals(1, SuggestProductImportMappingUseCase()(List(5) { "Columna $it" })[ProductImportField.NAME])
    }

    @Test fun `invalid or absent Long IDs are generated and valid Long IDs are retained`() = runTest {
        val repository = ImportRepositoryFake()
        val useCase = importUseCase(repository)
        val rows = listOf("", "not a number", "9223372036854775808", "0", "-3", "9223372036854775806")
            .mapIndexed { index, id -> ProductImportRow(index + 2, listOf(id, "Item $index", "12,50", "pz", "3.25")) }
        val table = ProductImportTable("products.csv", listOf("Id", "Product", "Price", "Unit", "Stock"), rows)
        assertTrue(useCase.execute(ProductImportInput(table, SuggestProductImportMappingUseCase()(table.headers), "MXN")).isSuccess)
        assertEquals(listOf(null, null, null, null, null, 9223372036854775806L), repository.products.map { it.id })
        assertEquals(12.5, repository.products.first().price)
        assertEquals(3.25, repository.products.first().stock.quantity)
    }

    @Test fun `invalid data rejects entire file before any database call`() = runTest {
        val repository = ImportRepositoryFake()
        val useCase = importUseCase(repository)
        for (badPrice in listOf("NaN", "Infinity", "oops", "-1")) {
            val table = ProductImportTable("p.csv", listOf("Nombre", "Precio"), listOf(
                ProductImportRow(2, listOf("Valid", "10")), ProductImportRow(7, listOf("Invalid", badPrice))))
            val result = useCase.execute(ProductImportInput(table, mapOf(ProductImportField.NAME to 0, ProductImportField.PRICE to 1), "MXN"))
            val error = result.exceptionOrNull() as ProductImportException
            assertEquals(ProductImportError.INVALID_NUMBER, error.reason)
            assertEquals(7, error.row)
        }
        assertEquals(0, repository.writes)
    }

    @Test fun `unmapped columns are excluded from persistence fields and blank rows are ignored`() = runTest {
        val repository = ImportRepositoryFake()
        val onboarding = TestOnboardingProgressRecorder()
        val useCase = importUseCase(repository, onboarding, existingCount = 4)
        val table = ProductImportTable("p.csv", listOf("Nombre", "Extra"), listOf(
            ProductImportRow(2, listOf("", "")), ProductImportRow(3, listOf(" Coffee ", "ignored"))))
        val result = useCase.execute(ProductImportInput(table, mapOf(ProductImportField.NAME to 0), "USD"))
        assertEquals(ProductImportResult(1, 0), result.getOrThrow())
        assertEquals(setOf(ProductImportField.NAME), repository.fields)
        assertEquals("Coffee", repository.products.single().name)
        assertEquals("USD", repository.products.single().currency)
        assertEquals(listOf(5), onboarding.productCounts)
    }

    @Test fun `duplicate columns missing names and empty files cannot be imported`() = runTest {
        val repository = ImportRepositoryFake()
        val useCase = importUseCase(repository)
        val table = ProductImportTable("p.csv", listOf("Name", "Price"), listOf(ProductImportRow(2, listOf("", "1"))))
        val invalidMappings = listOf(emptyMap(), mapOf(ProductImportField.NAME to 9),
            mapOf(ProductImportField.NAME to 0, ProductImportField.PRICE to 0))
        for (mapping in invalidMappings) {
            assertEquals(ProductImportError.INVALID_MAPPING,
                (useCase.execute(ProductImportInput(table, mapping, "MXN")).exceptionOrNull() as ProductImportException).reason)
        }
        assertEquals(ProductImportError.MISSING_NAME,
            (useCase.execute(ProductImportInput(table, mapOf(ProductImportField.NAME to 0), "MXN")).exceptionOrNull() as ProductImportException).reason)
        assertEquals(ProductImportError.EMPTY_FILE,
            (useCase.execute(ProductImportInput(table.copy(rows = emptyList()), mapOf(ProductImportField.NAME to 0), "MXN")).exceptionOrNull() as ProductImportException).reason)
        assertEquals(0, repository.writes)
    }

    @Test fun `cancellation propagates to the caller`() = runTest {
        val repository = ImportRepositoryFake().apply { cancel = true }
        val useCase = importUseCase(repository)
        val table = ProductImportTable("p.csv", listOf("Name"), listOf(ProductImportRow(2, listOf("Coffee"))))
        try {
            useCase.execute(ProductImportInput(table, mapOf(ProductImportField.NAME to 0), "MXN"))
            fail<Unit>("Expected cancellation")
        } catch (_: CancellationException) { }
    }
    private fun TestScope.importUseCase(
        repository: ImportRepositoryFake,
        onboarding: TestOnboardingProgressRecorder = TestOnboardingProgressRecorder(),
        existingCount: Int = 0
    ): ImportProductsUseCase {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val productsRepository = object : ProductsRepository by TestProductsRepository() {
            override suspend fun countProducts() = existingCount + repository.products.size
        }
        return ImportProductsUseCase(repository, productsRepository, onboarding, object : CoroutineProvider {
            override val io = dispatcher
            override val main = dispatcher
        })
    }

}

private class ImportRepositoryFake : ProductImportRepository {
    var products = emptyList<ProductDomainModel>()
    var fields = emptySet<ProductImportField>()
    var writes = 0
    var cancel = false
    override suspend fun readTable(documentUri: String): ProductImportTable = error("Not used")
    override suspend fun importProducts(products: List<ProductDomainModel>, fields: Set<ProductImportField>): ProductImportResult {
        if (cancel) throw CancellationException()
        writes++
        this.products = products
        this.fields = fields
        return ProductImportResult(products.size, 0)
    }
}
