package com.imecatro.demosales.di

import android.content.Context
import com.imecatro.products.ui.importing.mappers.ProductImportErrorMapper
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.qualifiers.ApplicationContext

@Module
@InstallIn(ViewModelComponent::class)
object ProductsUiModule {
    @Provides
    fun providesProductImportErrorMapper(@ApplicationContext context: Context) =
        ProductImportErrorMapper { resource, args -> context.getString(resource, *args) }
}
