package com.imecatro.demosales.domain.products.usecases

import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.core.onboarding.recordOnboardingProgress
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeleteProductByIdUseCase(
    private val productsRepository: ProductsRepository,
    private val onboardingProgress: OnboardingProgressRecorder,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend operator fun invoke(id: Long) = withContext(dispatcher) {
        // Keep evidence of an already earned milestone before removing a product.
        recordProductCount()
        productsRepository.deleteProductById(id)
        recordProductCount()
    }

    private suspend fun recordProductCount() = recordOnboardingProgress {
        onboardingProgress.recordProductCount(productsRepository.countProducts())
    }
}