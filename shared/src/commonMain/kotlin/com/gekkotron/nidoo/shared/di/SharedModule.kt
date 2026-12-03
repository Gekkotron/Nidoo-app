package com.gekkotron.nidoo.shared.di

import com.gekkotron.nidoo.shared.AppShellViewModel
import com.gekkotron.nidoo.shared.PendingLinks
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * The shell's ViewModels and its pending link; the platform module supplies the repositories, the session, `EntitySource`
 * and the shell's hooks (`SetUpAgainHook`, `NotificationStepHook`).
 */
val sharedModule: Module = module {
    single { PendingLinks() }
    viewModelOf(::AppShellViewModel)
}
