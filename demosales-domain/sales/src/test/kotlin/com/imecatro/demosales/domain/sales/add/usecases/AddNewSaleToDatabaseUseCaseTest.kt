package com.imecatro.demosales.domain.sales.add.usecases

import com.imecatro.demosales.domain.core.onboarding.OnboardingProgressRecorder
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.model.Order
import com.imecatro.demosales.domain.sales.model.OrderStatus
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AddNewSaleToDatabaseUseCaseTest {
    @Test fun `saving a qualifying sale records progress after persistence`() = runTest {
        val sale = SaleDomainModel(
            id = 0,
            clientId = 1,
            date = "today",
            productsList = listOf(Order(0, 0, "Coffee", 2.0, 2.0)),
            status = OrderStatus.COMPLETED
        )
        var savedSale: SaleDomainModel? = null
        val repository = Proxy.newProxyInstance(
            AddSaleRepository::class.java.classLoader,
            arrayOf(AddSaleRepository::class.java)
        ) { _, method, args ->
            check(method.name == "saveSale")
            savedSale = args[0] as SaleDomainModel
            Unit
        } as AddSaleRepository
        var recorded = false
        val onboarding = object : OnboardingProgressRecorder {
            override suspend fun recordProductCount(count: Int) = error("Unexpected product count")
            override suspend fun recordSavedOrder() {
                assertEquals(sale, savedSale)
                recorded = true
            }
            override suspend fun recordPublishedCatalog() = error("Unexpected catalog")
        }
        val useCase = AddNewSaleToDatabaseUseCase(repository, onboarding, StandardTestDispatcher(testScheduler))

        assertTrue(useCase(sale).isSuccess)
        assertTrue(recorded)
        assertEquals(sale, savedSale)
    }
}
