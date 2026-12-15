package com.imecatro.demosales.domain.products.usecases

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.core.architecture.usecase.BackgroundUseCase
import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.core.onboarding.recordOnboardingProgress
import com.imecatro.demosales.domain.products.repository.CatalogRepository

/**
 * Use case to check if the current user has a published web catalog and retrieve it.
 */
class IsCatalogPublishedUseCase(
    private val catalogRepository: CatalogRepository,
    private val onboardingProgress: OnboardingProgressRecorder,
    coroutineProvider: CoroutineProvider
) : BackgroundUseCase<Unit, WebCatalogDomainModel?>(coroutineProvider) {

    override suspend fun doInBackground(input: Unit): WebCatalogDomainModel? {
        val catalog = catalogRepository.getPublishedCatalog()
        if (catalog != null) {
            recordOnboardingProgress { onboardingProgress.recordPublishedCatalog() }
        }
        return catalog
    }
}
