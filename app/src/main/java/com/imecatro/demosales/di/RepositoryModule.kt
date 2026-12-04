package com.imecatro.demosales.di

import android.content.Context
import com.imecatro.demosales.data.clients.datasource.ClientsDao
import com.imecatro.demosales.data.clients.repository.ClientsRepositoryImpl
import com.imecatro.demosales.data.sales.add.repository.AddSaleRepositoryImpl
import com.imecatro.demosales.data.sales.datasource.OrdersRoomDao
import com.imecatro.demosales.data.sales.datasource.SalesRoomDao
import com.imecatro.demosales.data.sales.details.DetailsSaleRepositoryImpl
import com.imecatro.demosales.data.sales.list.repository.AllSalesRepositoryImpl
import com.imecatro.demosales.domain.clients.repository.ClientsRepository
import com.imecatro.demosales.domain.products.repository.CategoriesRepository
import com.imecatro.demosales.domain.products.repository.ProductsRepository
import com.imecatro.demosales.domain.products.repository.ProductsPagingRepository
import com.imecatro.demosales.datasource.AppRoomDatabase
import com.imecatro.products.data.repository.ProductsPagingRepositoryImpl
import com.imecatro.demosales.domain.sales.add.repository.AddSaleRepository
import com.imecatro.demosales.domain.sales.details.DetailsSaleRepository
import com.imecatro.demosales.domain.sales.list.repository.AllSalesRepository
import com.imecatro.products.data.datasource.CategoriesDao
import com.imecatro.products.data.datasource.ProductsDao
import com.imecatro.products.data.repository.CategoriesRepositoryImpl
import com.imecatro.products.data.repository.ProductsRepositoryImpl
import com.imecatro.demosales.onboarding.OnboardingStore
import com.imecatro.demosales.onboarding.OnboardingProductsRepository
import com.imecatro.demosales.onboarding.OnboardingSalesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.products.data.importing.ProductImportRepositoryImpl
import com.imecatro.demosales.onboarding.OnboardingProductImportRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for providing Repository implementations.
 *
 * This module binds the domain-level Repository interfaces to their concrete
 * data-level implementations using Room as the data source.
 */
@Module
@InstallIn(SingletonComponent::class)
class RepositoryModule {
    @Provides
    fun provideProductImportRepository(
        @ApplicationContext context: Context,
        database: AppRoomDatabase,
        dao: ProductsDao,
        categories: CategoriesDao,
        onboarding: OnboardingStore,
        products: ProductsRepository
    ): ProductImportRepository = OnboardingProductImportRepository(
        ProductImportRepositoryImpl(context.contentResolver, database, dao, categories), onboarding, products
    )


    @Provides
    @Singleton
    fun provideProductsPagingRepository(database: AppRoomDatabase, dao: ProductsDao): ProductsPagingRepository =
        ProductsPagingRepositoryImpl(database, dao)

    /**
     * Provides the [ProductsRepository] implementation.
     *
     * @param dao The DAO for products.
     * @param categories The DAO for categories.
     * @return An instance of [ProductsRepositoryImpl].
     */
    @Provides
    fun provideRoomRepositoryImplementation(
        dao: ProductsDao,
        categories: CategoriesDao,
        onboarding: OnboardingStore
    ): ProductsRepository =
        OnboardingProductsRepository(ProductsRepositoryImpl(dao, categories), onboarding)

    /**
     * Provides the [CategoriesRepository] implementation.
     *
     * @param categories The DAO for categories.
     * @return An instance of [CategoriesRepositoryImpl].
     */
    @Provides
    fun providesCategoriesRepoImplementation(categories: CategoriesDao): CategoriesRepository =
        CategoriesRepositoryImpl(categories)

    /**
     * Provides the [AllSalesRepository] implementation for listing sales.
     *
     * @param dao The DAO for sales.
     * @return An instance of [AllSalesRepositoryImpl].
     */
    @Provides
    fun providesSalesListRepository(
        dao: SalesRoomDao
    ): AllSalesRepository =
        AllSalesRepositoryImpl(dao)

    /**
     * Provides a singleton instance of [AddSaleRepository] for managing new sales.
     *
     * @param dao The DAO for sales.
     * @param ordersRoomDao The DAO for orders.
     * @return An instance of [AddSaleRepositoryImpl].
     */
    @Provides
    @Singleton
    fun providesAddSaleRepoImpl(
        dao: SalesRoomDao,
        ordersRoomDao: OrdersRoomDao,
        onboarding: OnboardingStore
    ): AddSaleRepository = OnboardingSalesRepository(AddSaleRepositoryImpl(dao, ordersRoomDao), onboarding)


    /**
     * Provides the [DetailsSaleRepository] implementation for viewing sale details.
     *
     * @param salesRoomDao The DAO for sales.
     * @param ordersRoomDao The DAO for orders.
     * @return An instance of [DetailsSaleRepositoryImpl].
     */
    @Provides
    fun providesDetailsSaleRepoImpl(
        salesRoomDao: SalesRoomDao,
        ordersRoomDao: OrdersRoomDao
    ): DetailsSaleRepository = DetailsSaleRepositoryImpl(salesRoomDao, ordersRoomDao)


    /**
     * Provides a singleton instance of [ClientsRepository].
     *
     * @param clientsDao The DAO for clients.
     * @return An instance of [ClientsRepositoryImpl].
     */
    @Provides
    @Singleton
    fun providesClientsRepository(
        clientsDao: ClientsDao
    ): ClientsRepository = ClientsRepositoryImpl(clientsDao)
}
