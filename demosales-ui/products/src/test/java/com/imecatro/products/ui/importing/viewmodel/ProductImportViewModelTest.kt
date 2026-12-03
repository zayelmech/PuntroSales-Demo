package com.imecatro.products.ui.importing.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.demosales.domain.products.usecases.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProductImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val coroutines = object : CoroutineProvider { override val io = dispatcher; override val main = dispatcher }
    private val table = ProductImportTable("p.csv", listOf("Id", "Nombre", "Precio"),
        listOf(ProductImportRow(2, listOf("", "Coffee", "10"))))
    private var reads = 0
    private var writes = 0
    private var readFailure = false
    private var gate: CompletableDeferred<Unit>? = null
    private val repository = object : ProductImportRepository {
        override suspend fun readTable(documentUri: String): ProductImportTable {
            reads++
            if (readFailure) throw ProductImportException(ProductImportError.INVALID_FILE)
            return table
        }
        override suspend fun importProducts(products: List<ProductDomainModel>, fields: Set<ProductImportField>): ProductImportResult {
            writes++
            gate?.await()
            return ProductImportResult(1, 0)
        }
    }
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }
    private fun create(handle: SavedStateHandle = SavedStateHandle()) = ProductImportViewModel(
        ReadProductImportUseCase(repository, coroutines), SuggestProductImportMappingUseCase(),
        ImportProductsUseCase(repository, coroutines), handle)

    @Test fun `reading once and rematching never assigns a column to two fields`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = create(handle)
        vm.load("content://p"); vm.load("content://p")
        advanceUntilIdle()
        assertEquals(1, reads)
        vm.match(ProductImportField.NAME, 2)
        assertEquals(2, vm.state.value.mapping[ProductImportField.NAME])
        assertFalse(vm.state.value.mapping.containsKey(ProductImportField.PRICE))
        val restored = create(handle)
        restored.load("content://p")
        advanceUntilIdle()
        assertEquals(vm.state.value.mapping, restored.state.value.mapping)
    }

    @Test fun `repeated import clicks persist once and completion survives recreation`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = create(handle)
        vm.load("content://p"); advanceUntilIdle()
        gate = CompletableDeferred()
        vm.import("MXN"); vm.import("MXN"); runCurrent()
        assertTrue(vm.state.value.importing)
        assertEquals(1, writes)
        gate!!.complete(Unit); advanceUntilIdle()
        assertEquals(ProductImportResult(1, 0), vm.state.value.result)
        vm.import("MXN"); advanceUntilIdle()
        assertEquals(1, writes)
        val restored = create(handle)
        restored.load("content://p")
        assertEquals(vm.state.value.result, restored.state.value.result)
        assertEquals(1, reads)
    }

    @Test fun `read error leaves loading and retry can recover`() = runTest(dispatcher) {
        val vm = create()
        readFailure = true
        vm.load("content://p"); advanceUntilIdle()
        assertFalse(vm.state.value.loading)
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.table)
        readFailure = false
        vm.load("content://p"); advanceUntilIdle()
        assertEquals(table, vm.state.value.table)
        assertNull(vm.state.value.error)
    }
}
