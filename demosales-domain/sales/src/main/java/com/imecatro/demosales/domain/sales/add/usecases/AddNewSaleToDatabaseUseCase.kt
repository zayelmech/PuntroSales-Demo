package com.imecatro.demosales.domain.sales.add.usecases

import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.core.onboarding.recordOnboardingProgress
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.model.ResultDomainCodes
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import com.imecatro.demosales.domain.sales.model.isSavedOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AddNewSaleToDatabaseUseCase(
    private val addSaleRepository: AddSaleRepository,
    private val onboardingProgress: OnboardingProgressRecorder,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend operator fun invoke(saleModelDomain: SaleDomainModel): Result<ResultDomainCodes> =
        withContext(dispatcher) {
            return@withContext try {
                addSaleRepository.saveSale(saleModelDomain)
                if (isSavedOrder(saleModelDomain.status, saleModelDomain.productsList.isNotEmpty())) {
                    recordOnboardingProgress { onboardingProgress.recordSavedOrder() }
                }
                Result.success(ResultDomainCodes.SUCCESS)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Result.failure(Throwable(e))
            }
        }
}


