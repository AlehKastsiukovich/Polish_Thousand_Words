package com.polish.thousand.di

import com.polish.thousand.AppViewModel
import com.polish.thousand.audio.AppAudioPlayer
import com.polish.thousand.audio.AppAudioPlayerImpl
import com.polish.thousand.audio.providePlatformAudioPlayer
import com.polish.thousand.content.AppPersistence
import com.polish.thousand.content.provideAppPersistence
import com.polish.thousand.core.mvi.AppDispatchers
import com.polish.thousand.core.mvi.provideAppDispatchers
import com.polish.thousand.payments.PaymentClient
import com.polish.thousand.payments.providePaymentClient
import com.polish.thousand.ui.LessonViewModel
import com.polish.thousand.sync.ProgressSyncCoordinator
import com.polish.thousand.sync.ProgressSyncDependencies
import com.polish.thousand.sync.provideProgressSyncDependencies
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    single<AppDispatchers> { provideAppDispatchers() }
    single<PaymentClient> { providePaymentClient() }
    single { providePlatformAudioPlayer() }
    single<AppPersistence> { provideAppPersistence() }
    single<ProgressSyncDependencies> { provideProgressSyncDependencies() }
    // A singleton, so that it outlives Activity recreation together with the ViewModels.
    single { ProgressSyncCoordinator(get(), get(), get()) }
    single<AppAudioPlayer> { AppAudioPlayerImpl(get(), get()) }
    viewModel { AppViewModel(get(), get(), get(), get()) }
    viewModel { LessonViewModel(get(), get(), get()) }
}
