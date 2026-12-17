package kz.lexi.app.di

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kz.lexi.core.common.ClockProvider
import kz.lexi.core.common.IdGenerator
import org.junit.Assert.*
import org.junit.Test

class ProvidersTest {
    @Test fun productionSourcesDelegateToCore() {
        val clock = CoreModule.clock()
        val ids = CoreModule.ids()
        assertSame(ClockProvider.SYSTEM, clock)
        assertSame(IdGenerator.RANDOM, ids)
        val first = ids.nextId()
        assertEquals(4, first.version())
        assertNotEquals(first, ids.nextId())
    }

    @Test fun injectedAlternativesGiveRepeatableInputsWithoutChangingProduction() {
        val moment = Instant.parse("2026-12-17T00:00:00Z")
        val fixed = UUID.randomUUID()
        fun sample(clock: ClockProvider, ids: IdGenerator) = clock.now() to ids.nextId()
        val clock = ClockProvider { moment }
        val ids = IdGenerator { fixed }
        assertEquals(moment to fixed, sample(clock, ids))
        assertNotEquals(fixed, sample(CoreModule.clock(), CoreModule.ids()).second)
        assertEquals(moment to fixed, sample(clock, ids))
    }

    @Test fun dispatcherProvidersUseIntendedPools() {
        assertSame(Dispatchers.IO, DispatcherModule.io())
        assertSame(Dispatchers.Default, DispatcherModule.defaultDispatcher())
        assertSame(Dispatchers.Main, DispatcherModule.main())
    }
}
