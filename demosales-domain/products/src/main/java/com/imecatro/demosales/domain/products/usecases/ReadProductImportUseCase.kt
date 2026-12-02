package com.imecatro.demosales.domain.products.usecases

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

class ReadProductImportUseCase(
    private val repository: ProductImportRepository,
    private val coroutineProvider: CoroutineProvider
) {
    suspend fun execute(documentUri: String) = withContext(coroutineProvider.io) {
        productImportResult { repository.readTable(documentUri) }
    }
}

internal suspend fun <T> productImportResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (exception: Exception) {
    Result.failure(exception)
}
