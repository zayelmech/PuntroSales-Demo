package com.imecatro.demosales.domain.core.onboarding

import kotlinx.coroutines.CancellationException

interface OnboardingProgressRecorder {
    suspend fun recordProductCount(count: Int)
    suspend fun recordSavedOrder()
    suspend fun recordPublishedCatalog()
}

/** A progress tracking failure must not change the result of the operation it observes. */
suspend fun recordOnboardingProgress(record: suspend () -> Unit) {
    try {
        record()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Onboarding can recover from the persisted product, order or catalog data.
    }
}
