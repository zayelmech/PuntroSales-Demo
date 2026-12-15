package com.imecatro.demosales.onboarding

import com.imecatro.demosales.domain.products.model.ProductDomainModel
import com.imecatro.demosales.domain.products.repository.CatalogRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportResult

class OnboardingProductImportRepository(
    private val productImportRepository: ProductImportRepository,
    private val onboardingStore: OnboardingStore,
    private val productsRepository: ProductsRepository
) : ProductImportRepository by productImportRepository {
    override suspend fun importProducts(products: List<ProductDomainModel>, fields: Set<ProductImportField>): ProductImportResult {
        val result = productImportRepository.importProducts(products, fields)
        onboardingStore.productsSaved(productsRepository.countProducts())
        return result
    }
}

// Decorate existing domain contracts at the app composition root. Feature UI and
// data modules never depend on onboarding, and failed writes never earn a milestone.
class OnboardingProductsRepository(
    private val productsRepository: ProductsRepository,
    private val onboardingStore: OnboardingStore
) : ProductsRepository by productsRepository {
    override suspend fun addProduct(product: ProductDomainModel) {
        productsRepository.addProduct(product)
        onboardingStore.productsSaved(productsRepository.countProducts())
    }

    override suspend fun deleteProductById(id: Long) {
        // Preserve a pre-existing milestone even if deletion is the first action.
        onboardingStore.productsSaved(productsRepository.countProducts())
        productsRepository.deleteProductById(id)
        onboardingStore.productsSaved(productsRepository.countProducts())
    }
}

class OnboardingSalesRepository(
    private val addSaleRepository: AddSaleRepository,
    private val onboardingStore: OnboardingStore
) : AddSaleRepository by addSaleRepository {
    override suspend fun saveSale(sale: SaleDomainModel) {
        addSaleRepository.saveSale(sale)
        if (isSavedOrder(sale.status, sale.productsList.isNotEmpty())) {
            onboardingStore.complete(OnboardingStep.ORDER)
        }
    }
}

class OnboardingCatalogRepository(
    private val catalogRepository: CatalogRepository,
    private val onboardingStore: OnboardingStore
) : CatalogRepository by catalogRepository {
    override suspend fun createsFinalUrl(jsonCatalogUrl: String): String {
        val url = catalogRepository.createsFinalUrl(jsonCatalogUrl)
        if (url.isNotBlank()) onboardingStore.complete(OnboardingStep.CATALOG)
        return url
    }

    override suspend fun isCatalogPublished(): Boolean {
        val published = catalogRepository.isCatalogPublished()
        if (published) onboardingStore.complete(OnboardingStep.CATALOG)
        return published
    }

    override suspend fun getPublishedCatalog() = catalogRepository.getPublishedCatalog().also {
        if (it != null) onboardingStore.complete(OnboardingStep.CATALOG)
    }
}
