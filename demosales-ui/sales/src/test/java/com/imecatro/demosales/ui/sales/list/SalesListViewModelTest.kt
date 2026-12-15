package com.imecatro.demosales.ui.sales.list

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.core.files.FileInteractor
import com.imecatro.demosales.domain.products.model.ProductsQuery
import com.imecatro.demosales.domain.products.repository.ProductsPagingRepository
import com.imecatro.demosales.domain.sales.details.DetailsSaleRepository
import com.imecatro.demosales.domain.sales.details.SaleDetailsDomainModel
import com.imecatro.demosales.domain.sales.list.model.SaleOnListDomainModel
import com.imecatro.demosales.domain.sales.list.repository.AllSalesRepository
import com.imecatro.demosales.domain.sales.list.usecases.*
import com.imecatro.demosales.domain.sales.model.OrderStatus
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import com.imecatro.demosales.ui.sales.list.model.SalesDateRange
import com.imecatro.demosales.ui.sales.list.model.StatusFilterUiModel
import com.imecatro.demosales.ui.sales.list.viewmodel.SalesListViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SalesListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val day = LocalDate.of(2026, 11, 10)
    private fun sale(id: Long, date: LocalDate, status: OrderStatus = OrderStatus.COMPLETED) =
        SaleOnListDomainModel(id, "Client", date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10.0, status)
    private val sales = MutableStateFlow(listOf(
        sale(1, day.minusDays(1)), sale(2, day), sale(3, day, OrderStatus.PENDING), sale(4, day.plusDays(1))
    ))
    private var subscriptionDelayMillis = 0L
    private val repository = object : AllSalesRepository {
        override fun getAllSales() = sales.onStart { delay(subscriptionDelayMillis) }
        override suspend fun getSalesWithIds(ids: List<Long>): List<SaleDomainModel> = error("Unused")
    }
    private val productCount = MutableStateFlow(0)
    private var productCountQuery: ProductsQuery? = null
    private val productsRepository = object : ProductsPagingRepository {
        override fun getProductsPaged(query: ProductsQuery) = error("Unused")
        override suspend fun getMatchingIds(query: ProductsQuery) = error("Unused")
        override fun observeCount(query: ProductsQuery) = productCount.also { productCountQuery = query }
    }
    private val details = object : DetailsSaleRepository {
        override suspend fun getSaleDetailsById(id: Long): SaleDetailsDomainModel = error("Unused")
        override suspend fun updateSaleStatusWithId(id: Long, status: OrderStatus): Unit = error("Unused")
        override suspend fun deleteSaleWithId(id: Long): Unit = error("Unused")
    }
    private val files = object : FileInteractor {
        override fun writeCsvToTickets(filename: String, rows: List<List<String>>): File = error("Unused")
    }

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun createViewModel(): SalesListViewModel {
        val coroutines = object : CoroutineProvider {
            override val io = dispatcher
            override val main = dispatcher
        }
        return SalesListViewModel(GetAllSalesUseCase(repository), coroutines,
            ExportSalesReportUseCase(repository, files, coroutines),
            ExportProductsFromSaleUseCase(details, files, coroutines), GetSalesMetricsUseCase(repository), productsRepository)
    }

    private fun TestScope.observe(): SalesListViewModel {
        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.salesListUiState.collect() }
        advanceUntilIdle()
        return vm
    }

    @Test fun `import availability waits for the catalog and ignores sales filters`() = runTest(dispatcher) {
        val vm = createViewModel()
        assertNull(vm.hasNoProducts.value)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.hasNoProducts.collect() }
        advanceUntilIdle()
        assertEquals(true, vm.hasNoProducts.value)
        assertEquals(ProductsQuery(), productCountQuery)
        productCount.value = 4
        advanceUntilIdle()
        assertEquals(false, vm.hasNoProducts.value)
        vm.onSearchQueryChange("no sale matches")
        vm.onDateFilterChange(SalesDateRange(day))
        advanceUntilIdle()
        assertEquals(false, vm.hasNoProducts.value)
        assertEquals(ProductsQuery(), productCountQuery)
        productCount.value = 0
        advanceUntilIdle()
        assertEquals(true, vm.hasNoProducts.value)
    }

    @Test fun `all dates is default and clearing date restores full list`() = runTest(dispatcher) {
        val vm = observe()
        assertEquals(listOf(1L, 2L, 3L, 4L), vm.salesListUiState.value.map { it.id })
        vm.onDateFilterChange(SalesDateRange(day))
        advanceUntilIdle()
        assertEquals(listOf(2L, 3L), vm.salesListUiState.value.map { it.id })
        vm.onDateFilterChange(null)
        advanceUntilIdle()
        assertEquals(4, vm.salesListUiState.value.size)
    }

    @Test fun `date status and ID search intersect and retain other filters on clear`() = runTest(dispatcher) {
        val vm = observe()
        vm.onDateFilterChange(SalesDateRange(day, day.plusDays(1)))
        vm.onStatusFilterChange(vm.statusFilterState.value.first { it.type == StatusFilterUiModel.Type.COMPLETED })
        advanceUntilIdle()
        assertEquals(listOf(2L, 4L), vm.salesListUiState.value.map { it.id })
        vm.onSearchQueryChange("2")
        advanceUntilIdle()
        assertEquals(listOf(2L), vm.salesListUiState.value.map { it.id })
        vm.onDateFilterChange(null)
        advanceUntilIdle()
        assertEquals(listOf(2L), vm.salesListUiState.value.map { it.id })
        vm.onSearchQueryChange("")
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 4L), vm.salesListUiState.value.map { it.id })
    }

    @Test fun `new sales are evaluated against active date and empty results recover`() = runTest(dispatcher) {
        val vm = observe()
        vm.onDateFilterChange(SalesDateRange(day.plusDays(5)))
        advanceUntilIdle()
        assertTrue(vm.salesListUiState.value.isEmpty())
        sales.value += sale(5, day.plusDays(5))
        advanceUntilIdle()
        assertEquals(listOf(5L), vm.salesListUiState.value.map { it.id })
    }

    @Test fun `changing dates clears hidden export selection and select all uses visible rows`() = runTest(dispatcher) {
        val vm = observe()
        vm.onSelectAllSales(true)
        advanceUntilIdle()
        assertTrue(vm.reportState.value.allSelected)
        vm.onDateFilterChange(SalesDateRange(day))
        advanceUntilIdle()
        assertTrue(vm.reportState.value.ids.isEmpty())
        assertFalse(vm.reportState.value.allSelected)
        assertFalse(vm.reportState.value.enableSelection)
        vm.onSelectAllSales(true)
        advanceUntilIdle()
        assertEquals(listOf(2L, 3L), vm.reportState.value.ids)
        vm.onDateFilterChange(null)
        advanceUntilIdle()
        assertTrue(vm.reportState.value.ids.isEmpty())
    }

    @Test fun `list date filter leaves today total and chart metrics independent`() = runTest(dispatcher) {
        sales.value += sale(99, LocalDate.now())
        val vm = observe()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.todayTotalAmount.collect() }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.metrics.collect() }
        advanceUntilIdle()
        val total = vm.todayTotalAmount.value
        val metrics = vm.metrics.value
        assertTrue(total > 0)
        assertTrue(metrics.today.isNotEmpty())
        vm.onDateFilterChange(SalesDateRange(day.minusYears(5)))
        advanceUntilIdle()
        assertTrue(vm.salesListUiState.value.isEmpty())
        assertEquals(total, vm.todayTotalAmount.value, 0.0)
        assertEquals(metrics, vm.metrics.value)
    }

    @Test fun `reapplying same range preserves selection`() = runTest(dispatcher) {
        val vm = observe()
        vm.onDateFilterChange(SalesDateRange(day))
        advanceUntilIdle()
        vm.onCardSelected(2)
        vm.onDateFilterChange(SalesDateRange(day))
        advanceUntilIdle()
        assertEquals(listOf(2L), vm.reportState.value.ids)
    }

    @Test fun `selection survives search and toggling a selected sale clears its row`() = runTest(dispatcher) {
        val vm = observe()
        vm.onCardSelected(2)
        advanceUntilIdle()
        vm.onSearchQueryChange("3")
        advanceUntilIdle()
        assertFalse(vm.salesListUiState.value.single().isSelected)
        vm.onSearchQueryChange("")
        advanceUntilIdle()
        assertEquals(listOf(2L), vm.salesListUiState.value.filter { it.isSelected }.map { it.id })
        vm.onCardSelected(2)
        advanceUntilIdle()
        assertTrue(vm.reportState.value.ids.isEmpty())
        assertTrue(vm.salesListUiState.value.none { it.isSelected })
    }

    @Test fun `select all and clear update every visible row`() = runTest(dispatcher) {
        val vm = observe()
        vm.onSelectAllSales(true)
        advanceUntilIdle()
        assertTrue(vm.salesListUiState.value.all { it.isSelected })
        vm.onSelectAllSales(false)
        advanceUntilIdle()
        assertTrue(vm.salesListUiState.value.none { it.isSelected })
        assertTrue(vm.reportState.value.ids.isEmpty())
        assertFalse(vm.reportState.value.allSelected)
    }

    @Test fun `toggling a sale retains other selected and unselected row instances`() = runTest(dispatcher) {
        val vm = observe()
        val initial = vm.salesListUiState.value
        vm.onCardSelected(2)
        advanceUntilIdle()
        val firstSelection = vm.salesListUiState.value
        assertSame(initial[0], firstSelection[0])
        assertNotSame(initial[1], firstSelection[1])
        vm.onCardSelected(3)
        advanceUntilIdle()
        val secondSelection = vm.salesListUiState.value
        assertSame(firstSelection[0], secondSelection[0])
        assertSame(firstSelection[1], secondSelection[1])
        assertNotSame(firstSelection[2], secondSelection[2])
        vm.onCardSelected(3)
        advanceUntilIdle()
        assertSame(secondSelection[1], vm.salesListUiState.value[1])
        assertFalse(vm.salesListUiState.value[2].isSelected)
    }

    @Test fun `updated and reordered source sales refresh selected rows`() = runTest(dispatcher) {
        val vm = observe()
        vm.onCardSelected(2)
        advanceUntilIdle()
        sales.value = sales.value.map { if (it.id == 2L) it.copy(total = 42.0) else it }.reversed()
        advanceUntilIdle()
        val rows = vm.salesListUiState.value
        assertEquals(listOf(4L, 3L, 2L, 1L), rows.map { it.id })
        assertEquals(42.0, rows.single { it.id == 2L }.total, 0.0)
        assertEquals(listOf(2L), rows.filter { it.isSelected }.map { it.id })
    }

    @Test fun `restarting collection retains cached rows while waiting for the database`() = runTest(dispatcher) {
        val vm = createViewModel()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.salesListUiState.collect()
        }
        advanceUntilIdle()
        val cachedRows = vm.salesListUiState.value
        assertEquals(4, cachedRows.size)
        collector.cancel()
        runCurrent()
        subscriptionDelayMillis = 1_000
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.salesListUiState.collect() }
        runCurrent()
        assertSame(cachedRows, vm.salesListUiState.value)
        advanceTimeBy(999)
        runCurrent()
        assertSame(cachedRows, vm.salesListUiState.value)
        advanceUntilIdle()
        assertEquals(cachedRows, vm.salesListUiState.value)
    }
}
