package com.imecatro.products.ui.importing.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.ProductsQuery
import com.imecatro.demosales.domain.products.repository.ProductsPagingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProductImportEntryViewModel @Inject constructor(
    repository: ProductsPagingRepository,
    coroutines: CoroutineProvider
) : ViewModel() {
    // null until Room has answered: never flash the import prompt for an existing catalog.
    val isCatalogEmpty = repository.observeCount(ProductsQuery()).map<Int, Boolean?> { it == 0 }
        .catch { emit(null) }.flowOn(coroutines.io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
