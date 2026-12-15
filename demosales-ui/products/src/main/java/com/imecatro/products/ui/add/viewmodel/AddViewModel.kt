package com.imecatro.products.ui.add.viewmodel

import androidx.lifecycle.viewModelScope
import com.imecatro.demosales.analytics.AnalyticsTracker
import com.imecatro.demosales.domain.products.usecases.AddCategoryUseCase
import com.imecatro.demosales.domain.products.usecases.AddNewProductUseCase
import com.imecatro.demosales.domain.products.usecases.GetAllCategoriesUseCase
import com.imecatro.demosales.domain.products.usecases.GetListOfUnitsUseCase
import com.imecatro.demosales.ui.theme.architect.BaseViewModel
import com.imecatro.products.ui.add.mappers.toDomain
import com.imecatro.products.ui.add.model.AddProductUiModel
import com.imecatro.products.ui.add.state.AddProductUiState
import com.imecatro.products.ui.categories.mappers.toCategoryUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AddViewModel @Inject constructor(
    private val addNewProduct: AddNewProductUseCase,
    private val getAllCategoriesUseCase: GetAllCategoriesUseCase,
    private val addCategoryUseCase: AddCategoryUseCase,
    private val getListOfUnitsUseCase: GetListOfUnitsUseCase,
    private val analyticsTracker: AnalyticsTracker
) : BaseViewModel<AddProductUiState>(AddProductUiState.idle) {

    fun onSaveAction(addProductUiModel: AddProductUiModel) {
        if (uiState.value.isSavingProduct || uiState.value.productSaved) return
        updateState { copy(isSavingProduct = true, errorMsj = null) }
        viewModelScope.launch {
            val result = addNewProduct(addProductUiModel.toDomain())
            val saved = result.id != null
            updateState { copy(isSavingProduct = false, productSaved = saved, errorMsj = result.error) }
            if (saved) {
                analyticsTracker.trackEvent("product_created", mapOf("name" to addProductUiModel.name))
            }
        }
    }

    fun onProductSaveHandled() {
        updateState { copy(productSaved = false) }
    }

    fun getUnities(): List<String> {
        return getListOfUnitsUseCase() //listOf("pz", "kg", "g", "m", "cm")
    }


    override fun onStart() {
        viewModelScope.launch {
            getAllCategoriesUseCase().collect { list ->
                updateState { copy(categories = list.map(::toCategoryUiModel)) }
            }
        }
    }

    fun onAddCategory(category: String) {
        viewModelScope.launch {
            addCategoryUseCase
                .execute {
                    name = category
                }.onSuccess {
                    updateState { copy(category = category) }
                }.onFailure {
                    updateState { copy(errorMsj = it.message) }
                }
        }
    }

    fun onCategoryPicked(category: String) {
        viewModelScope.launch {
            updateState { copy(category = category) }
        }
    }

    fun onErrorMessageDismissed() {
        viewModelScope.launch {
            updateState { copy(errorMsj = null) }
        }
    }
}

