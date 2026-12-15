package com.imecatro.products.ui.importing.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import com.imecatro.demosales.domain.products.usecases.*
import com.imecatro.demosales.ui.theme.architect.error
import com.imecatro.demosales.ui.theme.architect.isLoading
import com.imecatro.products.ui.R
import com.imecatro.products.ui.importing.mappers.ProductImportErrorMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import kotlin.coroutines.ContinuationInterceptor

@OptIn(ExperimentalCoroutinesApi::class)
class ProductImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ioDispatcher = StandardTestDispatcher(dispatcher.scheduler, name = "import-io")
    private val coroutines = object : CoroutineProvider {
        override val io = ioDispatcher + CoroutineName("import-io")
        override val main = dispatcher + CoroutineName("import-main")
    }
    private val errors = ProductImportErrorMapper { resource, _ ->
        when (resource) {
            R.string.import_read_error -> "Could not read the products file."
            R.string.import_save_error -> "Could not save the products."
            else -> "Import failed."
        }
    }
    private val table = ProductImportTable("p.csv", listOf("Id", "Nombre", "Precio"),
        listOf(ProductImportRow(2, listOf("", "Coffee", "10"))))
    private var reads = 0
    private var writes = 0
    private var readFailure = false
    private var writeFailure: Exception? = null
    private var readDispatcher: ContinuationInterceptor? = null
    private var writeDispatcher: ContinuationInterceptor? = null
    private var gate: CompletableDeferred<Unit>? = null
    private val repository = object : ProductImportRepository {
        override suspend fun readTable(documentUri: String): ProductImportTable {
            reads++
            readDispatcher = currentCoroutineContext()[ContinuationInterceptor]
            if (readFailure) throw ProductImportException(ProductImportError.INVALID_FILE)
            return table
        }
        override suspend fun importProducts(products: List<ProductDomainModel>, fields: Set<ProductImportField>): ProductImportResult {
            writes++
            writeDispatcher = currentCoroutineContext()[ContinuationInterceptor]
            writeFailure?.let { throw it }
            gate?.await()
            return ProductImportResult(1, 0)
        }
    }
    private val productsRepository = Proxy.newProxyInstance(
        ProductsRepository::class.java.classLoader,
        arrayOf(ProductsRepository::class.java)
    ) { _, method, _ ->
        check(method.name == "countProducts")
        writes
    } as ProductsRepository
    private val onboarding = object : OnboardingProgressRecorder {
        override suspend fun recordProductCount(count: Int) = Unit
        override suspend fun recordSavedOrder() = error("Unexpected order")
        override suspend fun recordPublishedCatalog() = error("Unexpected catalog")
    }

    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }
    private fun create(handle: SavedStateHandle = SavedStateHandle()) = ProductImportViewModel(
        ReadProductImportUseCase(repository, coroutines), SuggestProductImportMappingUseCase(),
        ImportProductsUseCase(repository, productsRepository, onboarding, coroutines), handle, coroutines, errors)

    @Test fun `reading once and rematching never assigns a column to two fields`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = create(handle)
        assertFalse(vm.uiState.value.isLoading)
        vm.load("content://p"); vm.load("content://p")
        assertTrue(vm.uiState.value.isLoading)
        advanceUntilIdle()
        assertEquals(1, reads)
        vm.match(ProductImportField.NAME, 2)
        assertEquals(2, vm.uiState.value.mapping[ProductImportField.NAME])
        assertFalse(vm.uiState.value.mapping.containsKey(ProductImportField.PRICE))
        val restored = create(handle)
        restored.load("content://p")
        advanceUntilIdle()
        assertEquals(vm.uiState.value.mapping, restored.uiState.value.mapping)
    }

    @Test fun `repeated import clicks persist once and completion survives recreation`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = create(handle)
        vm.load("content://p"); advanceUntilIdle()
        gate = CompletableDeferred()
        vm.import("MXN"); vm.import("MXN"); runCurrent()
        assertTrue(vm.uiState.value.isImporting)
        assertTrue(vm.uiState.value.isLoading)
        assertEquals(1, writes)
        gate!!.complete(Unit); advanceUntilIdle()
        assertEquals(ProductImportResult(1, 0), vm.uiState.value.result)
        assertFalse(vm.uiState.value.isLoading)
        assertSame(ioDispatcher, readDispatcher)
        assertSame(ioDispatcher, writeDispatcher)
        vm.import("MXN"); advanceUntilIdle()
        assertEquals(1, writes)
        val restored = create(handle)
        restored.load("content://p")
        assertEquals(vm.uiState.value.result, restored.uiState.value.result)
        assertEquals(1, reads)
    }

    @Test fun `read error leaves loading and retry can recover`() = runTest(dispatcher) {
        val vm = create()
        readFailure = true
        vm.load("content://p"); advanceUntilIdle()
        assertFalse(vm.uiState.value.isReadingFile)
        assertEquals("Could not read the products file.", vm.uiState.value.error?.message)
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.table)
        readFailure = false
        vm.load("content://p"); advanceUntilIdle()
        assertEquals(table, vm.uiState.value.table)
        assertNull(vm.uiState.value.error)
    }

    @Test fun `failed persistence becomes a UI message and can retry without reading again`() = runTest(dispatcher) {
        val vm = create()
        vm.load("content://p"); advanceUntilIdle()
        writeFailure = IllegalStateException("SQL failed at private database path")
        vm.import("MXN"); advanceUntilIdle()
        assertEquals("Could not save the products.", vm.uiState.value.error?.message)
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isImporting)
        assertNull(vm.uiState.value.result)
        assertEquals(1, reads)
        writeFailure = null
        vm.import("MXN"); advanceUntilIdle()
        assertEquals(ProductImportResult(1, 0), vm.uiState.value.result)
        assertNull(vm.uiState.value.error)
        assertEquals(1, reads)
        assertEquals(2, writes)
    }

    @Test fun `invalid saved matches fall back to suggestions instead of leaving loading stuck`() = runTest(dispatcher) {
        val invalidMappings = listOf(
            arrayListOf("UNKNOWN:0"), arrayListOf("NAME:not-a-number"), arrayListOf("NAME:99"),
            arrayListOf("NAME:1", "PRICE:1"), arrayListOf("NAME:1", "NAME:2")
        )
        for (mapping in invalidMappings) {
            val vm = create(SavedStateHandle(mapOf("import_mapping" to mapping)))
            vm.load("content://p"); advanceUntilIdle()
            assertFalse(vm.uiState.value.isLoading)
            assertNull(vm.uiState.value.error)
            assertEquals(SuggestProductImportMappingUseCase()(table.headers), vm.uiState.value.mapping)
        }
    }

    @Test fun `explicitly unmapped fields remain unmapped after recreation`() = runTest(dispatcher) {
        val vm = create(SavedStateHandle(mapOf("import_mapping" to arrayListOf<String>())))
        vm.load("content://p"); advanceUntilIdle()
        assertTrue(vm.uiState.value.mapping.isEmpty())
        vm.import("MXN"); advanceUntilIdle()
        assertEquals(0, writes)
    }
}
