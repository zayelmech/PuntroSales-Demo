package com.imecatro.demosales.ui.sales.list.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.ProductsQuery
import com.imecatro.demosales.domain.products.repository.ProductsPagingRepository
import com.imecatro.demosales.domain.sales.list.model.SalesMetricsDomainModel
import com.imecatro.demosales.domain.sales.list.usecases.ExportProductsFromSaleUseCase
import com.imecatro.demosales.domain.sales.list.usecases.ExportSalesReportUseCase
import com.imecatro.demosales.domain.sales.list.usecases.GetAllSalesUseCase
import com.imecatro.demosales.domain.sales.list.usecases.GetSalesMetricsUseCase
import com.imecatro.demosales.domain.sales.model.OrderStatus
import com.imecatro.demosales.ui.sales.list.mappers.toUiModel
import com.imecatro.demosales.ui.sales.list.model.SalesDateRange
import com.imecatro.demosales.ui.sales.list.model.SalesList
import com.imecatro.demosales.ui.sales.list.model.StatusFilterUiModel
import com.imecatro.demosales.ui.sales.list.model.toDomain
import com.imecatro.demosales.ui.sales.list.state.ExportSalesReportInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

private const val TAG = "SalesListViewModel"

@HiltViewModel
class SalesListViewModel @Inject constructor(
    private val getAllSalesUseCase: GetAllSalesUseCase,
    private val coroutineProvider: CoroutineProvider,
    private val exportSalesReportUseCase: ExportSalesReportUseCase,
    private val exportProductsFromSaleUseCase: ExportProductsFromSaleUseCase,
    private val getSalesMetricsUseCase: GetSalesMetricsUseCase,
    productsRepository: ProductsPagingRepository,
) : ViewModel() {

    // Wait for the unfiltered catalog count before offering the empty-catalog import action.
    val hasNoProducts: StateFlow<Boolean?> = productsRepository.observeCount(ProductsQuery())
        .map<Int, Boolean?> { it == 0 }
        .distinctUntilChanged()
        .catch { emit(null) }
        .flowOn(coroutineProvider.io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _reportState = MutableStateFlow(ExportSalesReportInput())

    val reportState: StateFlow<ExportSalesReportInput> = _reportState.asStateFlow()

    private val selectedIds = reportState
        .map { it.ids }
        .distinctUntilChanged()
        .map { it.toSet() }

    private val _statusFilterState: MutableStateFlow<List<StatusFilterUiModel>> =
        MutableStateFlow(StatusFilterUiModel.filters)

    val statusFilterState: StateFlow<List<StatusFilterUiModel>> = _statusFilterState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _dateFilter = MutableStateFlow<SalesDateRange?>(null)
    val dateFilter: StateFlow<SalesDateRange?> = _dateFilter.asStateFlow()

    val metrics: StateFlow<SalesMetricsDomainModel> = getSalesMetricsUseCase.invoke()
        .flowOn(coroutineProvider.io)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(),
            SalesMetricsDomainModel(emptyList(), emptyList(), emptyList())
        )

    val todayTotalAmount: StateFlow<Double> =
        getAllSalesUseCase.invoke()
            .map { sales ->
                val today = LocalDate.now()
                sales.filter { sale ->
                    sale.status == OrderStatus.COMPLETED &&
                            Instant.ofEpochMilli(sale.date)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate() == today
                }.sumOf { it.total }
            }
            .catch { Log.e(TAG, "todayTotalAmount calculation error: ", it) }
            .flowOn(coroutineProvider.io)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), 0.0)

    val salesListUiState: StateFlow<SalesList> =
        getAllSalesUseCase.invoke()
            .combine(dateFilter) { sales, range ->
                if (range == null) sales else sales.filter { range.contains(it.date) }
            }
            .map { sales -> sales.toUiModel() }
            .combine(statusFilterState) { sales, statusFilter ->
                // Filter by status
                val statusSelected: List<String> =
                    statusFilter.filter { it.isChecked }.map { it.toDomain() }

                if (statusSelected.isEmpty())
                    sales // By default, show all sales
                else
                    sales.filter { sale -> sale.status in statusSelected }
            }
            .combine(searchQuery) { sales, query ->
                if (query.isBlank()) {
                    sales
                } else {
                    sales.filter { sale ->
                        sale.id.toString().contains(query, ignoreCase = true)
                    }
                }
            }
            .combine(selectedIds) { sales, ids ->
                sales to ids
            }
            .runningFold(SalesListSelection()) { previous, (sales, ids) ->
                SalesListSelection(
                    source = sales,
                    rows = sales.mapIndexed { index, sale ->
                        val isSelected = sale.id in ids
                        val previousRow = previous.rows.getOrNull(index)
                        when {
                            previousRow != null && previousRow.isSelected == isSelected &&
                                previous.source.getOrNull(index) == sale -> previousRow
                            sale.isSelected == isSelected -> sale
                            else -> sale.copy(isSelected = isSelected)
                        }
                    }
                )
            }
            .drop(1) // Keep the cached rows until the source emits after a lifecycle restart.
            .map { it.rows }
            .catch { Log.e(TAG, ": ", it) }
            .flowOn(coroutineProvider.io)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), listOf())


    fun onDateFilterChange(range: SalesDateRange?) {
        if (_dateFilter.value == range) return
        onClearSelections()
        _dateFilter.value = range
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onStatusFilterChange(status: StatusFilterUiModel) =
        viewModelScope.launch(coroutineProvider.io) {
            _statusFilterState.update { lst ->
                val index = lst.indexOf(status)
                lst.mapIndexed { i, statusFilterUiModel ->
                    if (i == index)
                        statusFilterUiModel.copy(isChecked = !statusFilterUiModel.isChecked)
                    else
                        statusFilterUiModel
                }
            }
        }

    fun onCardSelected(id: Long) {
        if (id == 0L) {
            _reportState.update { it.copy(enableSelection = true) }
            return
        }
        _reportState.update { state ->
            val newIds = if (state.ids.contains(id)) state.ids.minus(id) else state.ids.plus(id)
            state.copy(
                ids = newIds,
                allSelected = newIds.isNotEmpty() && newIds.size == salesListUiState.value.size
            )
        }
    }

    fun onClearSelections() {
        _reportState.update { it.copy(ids = emptyList(), enableSelection = false, allSelected = false) }
    }

    fun onDownloadCsv() = viewModelScope.launch(coroutineProvider.io) {
        launch {
            exportSalesReportUseCase.execute {
                ids = reportState.value.ids
            }.onSuccess { file ->
                _reportState.update { it.copy(salesFile = file) }
            }.onFailure { err ->
                Log.e(TAG, "onDownloadCsv: ", err)
            }
        }

        launch {
            exportProductsFromSaleUseCase.execute {
                ids = reportState.value.ids
            }.onSuccess { file ->
                _reportState.update { it.copy(groupedProductsFile = file) }
            }.onFailure { err ->
                Log.e(TAG, "onDownloadCsv: ", err)
            }
        }
    }

    fun onReportSent() {
        _reportState.update { it.copy(salesFile = null, groupedProductsFile = null) }
    }


    fun onSelectAllSales(checked: Boolean) = viewModelScope.launch(coroutineProvider.io) {
        _reportState.update { it.copy(allSelected = checked) }
        val currentIds = salesListUiState.value.map { it.id }
        if (checked)
            _reportState.update { it.copy(ids = currentIds) }
        else
            _reportState.update { it.copy(ids = emptyList()) }

    }

}

private data class SalesListSelection(
    val source: SalesList = emptyList(),
    val rows: SalesList = emptyList()
)
