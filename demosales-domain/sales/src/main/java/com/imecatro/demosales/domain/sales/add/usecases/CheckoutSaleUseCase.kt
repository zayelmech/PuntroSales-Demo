package com.imecatro.demosales.domain.sales.add.usecases

import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.core.onboarding.recordOnboardingProgress
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.model.OrderStatus
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import com.imecatro.demosales.domain.sales.model.isSavedOrder
import kotlinx.coroutines.flow.first

class CheckoutSaleUseCase(
    private val addSaleRepository: AddSaleRepository,
    private val onboardingProgress: OnboardingProgressRecorder
) {

    suspend operator fun invoke(id: Long, sale: CheckoutDomainModel.() -> Unit) {
        val cart = addSaleRepository.getCartFlow(id).first()
        val checkout = CheckoutDomainModel().apply(sale)
        val order = cart.copy(
            status = if (checkout.tickedPaid) OrderStatus.COMPLETED else OrderStatus.PENDING,
            clientName = checkout.client.name.orEmpty(),
            clientAddress = checkout.client.address.orEmpty(),
            clientId = checkout.client.id ?: 0,
            note = checkout.note,
            date = checkout.date,
            totals = checkout.totals
        )
        addSaleRepository.saveSale(order)
        if (isSavedOrder(order.status, order.productsList.isNotEmpty())) {
            recordOnboardingProgress { onboardingProgress.recordSavedOrder() }
        }
    }
}

data class CheckoutDomainModel(
    var note: String = "",
    var date: String = "",
    var totals: SaleDomainModel.Costs = SaleDomainModel.Costs(),

    var client : SaleDomainModel.Client = SaleDomainModel.Client(),
    var tickedPaid: Boolean = false
)
