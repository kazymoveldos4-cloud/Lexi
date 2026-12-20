package kz.lexi.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kz.lexi.core.common.ClockProvider
import kz.lexi.core.common.IdGenerator

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {
    @Provides fun clock(): ClockProvider = ClockProvider.SYSTEM

    @Provides fun ids(): IdGenerator = IdGenerator.RANDOM
}
