package com.imecatro.demosales.onboarding

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.repository.CatalogRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import com.imecatro.demosales.domain.products.usecases.CatalogForm
import com.imecatro.demosales.domain.products.usecases.DeleteProductByIdUseCase
import com.imecatro.demosales.domain.products.usecases.IsCatalogPublishedUseCase
import com.imecatro.demosales.domain.products.usecases.PublishWebCatalogUseCase
import com.imecatro.demosales.domain.products.usecases.WebCatalogDomainModel
import com.imecatro.demosales.domain.products.usecases.WebStoreDomainModel
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.add.usecases.CheckoutSaleUseCase
import com.imecatro.demosales.domain.sales.model.Order
import com.imecatro.demosales.domain.sales.model.OrderStatus
import com.imecatro.demosales.domain.sales.model.SaleDomainModel
import com.imecatro.demosales.domain.sales.model.isSavedOrder
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class OnboardingTest {
    private val dispatcher = StandardTestDispatcher()
    private val dispatchers = object : CoroutineProvider {
        override val io = dispatcher
        override val main = dispatcher
    }
    private class Memory(var value: OnboardingProgress = OnboardingProgress()) : OnboardingPersistence {
        override fun read() = value
        override fun write(progress: OnboardingProgress) { value = progress }
    }
    private fun store(memory: Memory = Memory()) = OnboardingStore(memory, dispatchers)

    @Test fun `absent version presents on clean install and upgrade`() {
        assertTrue(OnboardingProgress().needsPresentation)
        assertTrue(OnboardingProgress(steps = setOf(OnboardingStep.BUSINESS)).needsPresentation)
    }

    @Test fun `claim survives process restart and app version changes`() = runTest(dispatcher) {
        val disk = Memory()
        assertTrue(store(disk).claimPresentation())
        assertFalse(store(disk).claimPresentation())
        assertEquals(ONBOARDING_VERSION, disk.value.presentedVersion)
        assertFalse(OnboardingProgress(presentedVersion = ONBOARDING_VERSION + 1).needsPresentation)
    }

    @Test fun `concurrent claims show presentation only once`() = runTest(dispatcher) {
        val store = store()
        val results = List(5) { async { store.claimPresentation() } }.map { it.await() }
        assertEquals(1, results.count { it })
    }

    @Test fun `presentation and later do not earn progress`() = runTest(dispatcher) {
        val store = store()
        store.claimPresentation()
        assertTrue(store.progress.value.steps.isEmpty())
        assertFalse(store.progress.value.completed)
    }

    @Test fun `legacy defaults and empty names do not count`() {
        listOf(null, "", "   ", "Puntro Sales", " puntro sales ").forEach {
            assertFalse(isConfirmedLegacyBusiness(it))
        }
        assertTrue(isConfirmedLegacyBusiness("Abarrotes Ana"))
    }

    @Test fun `five products count and deletion never revokes milestone`() = runTest(dispatcher) {
        val disk = Memory()
        val store = store(disk)
        store.recordProductCount(3)
        assertEquals(3, store.progress.value.productCount)
        assertFalse(OnboardingStep.PRODUCTS in store.progress.value.steps)

        var count = 5
        val productsRepository = stub<ProductsRepository> { method ->
            when (method) {
                "countProducts" -> count
                "deleteProductById" -> { count--; Unit }
                else -> error(method)
            }
        }
        DeleteProductByIdUseCase(productsRepository, store, dispatcher)(1L)
        val restored = store(disk).progress.value
        assertEquals(4, restored.productCount)
        assertTrue(OnboardingStep.PRODUCTS in restored.steps)
    }

    @Test fun `each step persists independently and any order is allowed`() = runTest(dispatcher) {
        val disk = Memory()
        val store = store(disk)
        OnboardingStep.entries.reversed().forEachIndexed { index, step ->
            store.complete(step)
            assertEquals(index + 1, store(disk).progress.value.steps.size)
        }
        assertTrue(store(disk).progress.value.completed)
        assertNull(store.progress.value.nextStep)
        assertFalse(store.progress.value.completionAcknowledged)
        store.acknowledgeCompletion()
        assertTrue(store(disk).progress.value.completionAcknowledged)
    }

    @Test fun `duplicate events cannot advance other steps`() = runTest(dispatcher) {
        val store = store()
        repeat(5) { store.complete(OnboardingStep.ORDER) }
        assertEquals(1, store.progress.value.steps.size)
        assertEquals(OnboardingStep.BUSINESS, store.progress.value.nextStep)
    }

    @Test fun `only saved nonempty orders qualify`() {
        OrderStatus.entries.forEach { assertFalse(isSavedOrder(it, false)) }
        assertFalse(isSavedOrder(OrderStatus.INITIALIZED, true))
        assertFalse(isSavedOrder(OrderStatus.CANCEL, true))
        assertTrue(isSavedOrder(OrderStatus.PENDING, true))
        assertTrue(isSavedOrder(OrderStatus.COMPLETED, true))
    }

    @Test fun `successful empty or covered plans qualify but errors and incomplete data do not`() {
        assertTrue(isSuccessfulPlan(false, false, false))
        assertFalse(isSuccessfulPlan(true, false, false))
        assertFalse(isSuccessfulPlan(false, true, false))
        assertFalse(isSuccessfulPlan(false, false, true))
    }

    @Test fun `failed checkout does not earn milestone but successful save does`() = runTest(dispatcher) {
        val store = store()
        var fails = true
        val item = Order(1, 1, "Coffee", 1.0, 1.0)
        var orders = listOf(item)
        val addSaleRepository = stub<AddSaleRepository> { name ->
            when (name) {
                "getCartFlow" -> flowOf(SaleDomainModel(1, 0, date = "0", productsList = orders))
                "saveSale" -> if (fails) error("Database unavailable") else Unit
                else -> error(name)
            }
        }
        val checkout = CheckoutSaleUseCase(addSaleRepository, store)
        try {
            checkout(1L) {}
            fail("The save failure must reach checkout")
        } catch (_: IllegalStateException) { }
        assertTrue(store.progress.value.steps.isEmpty())

        fails = false
        orders = emptyList()
        checkout(1L) {}
        assertTrue(store.progress.value.steps.isEmpty())

        orders = listOf(item)
        checkout(1L) {}
        assertTrue(OnboardingStep.ORDER in store.progress.value.steps)
    }

    @Test fun `catalog preview and failed publication do not count`() = runTest(dispatcher) {
        val store = store()
        var published = false
        val catalogRepository = stub<CatalogRepository> { name ->
            when (name) {
                "uploadJsonCatalog" -> "https://example.com/catalog.json"
                "previewUrl" -> "https://example.com/preview"
                "createsFinalUrl" -> if (published) "https://example.com/public" else error("Offline")
                "getPublishedCatalog" -> null
                else -> error(name)
            }
        }
        val products = stub<ProductsRepository> { name ->
            check(name == "getProductsForExport")
            emptyList<Any>()
        }
        val publish = PublishWebCatalogUseCase(catalogRepository, products, store, dispatchers)
        val form = CatalogForm(whatsAppNumber = "123")
        assertNull(IsCatalogPublishedUseCase(catalogRepository, store, dispatchers).execute(Unit).getOrThrow())
        assertTrue(publish.execute(form).isFailure)
        assertTrue(store.progress.value.steps.isEmpty())

        published = true
        assertEquals("https://example.com/public", publish.execute(form).getOrThrow().publicCatalogUrl)
        assertTrue(OnboardingStep.CATALOG in store.progress.value.steps)
    }

    @Test fun `existing published catalog is recognized`() = runTest(dispatcher) {
        val store = store()
        val catalog = WebCatalogDomainModel(
            catalogId = "store",
            template = "store",
            store = WebStoreDomainModel("Store", "", "", "MXN", "", ""),
            expiresAt = "",
            categories = emptyList(),
            products = emptyList()
        )
        val getCatalog = IsCatalogPublishedUseCase(stub { catalog }, store, dispatchers)
        assertEquals(catalog, getCatalog.execute(Unit).getOrThrow())
        assertTrue(OnboardingStep.CATALOG in store.progress.value.steps)
    }
}

internal inline fun <reified T> stub(crossinline call: (String) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> call(method.name) } as T
