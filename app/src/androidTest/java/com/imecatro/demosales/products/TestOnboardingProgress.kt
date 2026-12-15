package com.imecatro.demosales.products

import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.onboarding.OnboardingPersistence
import com.imecatro.demosales.onboarding.OnboardingProgress
import com.imecatro.demosales.onboarding.OnboardingStore

internal fun testOnboardingStore(dispatchers: CoroutineProvider) =
    OnboardingStore(object : OnboardingPersistence {
        private var progress = OnboardingProgress()
        override fun read() = progress
        override fun write(progress: OnboardingProgress) {
            this.progress = progress
        }
    }, dispatchers)
