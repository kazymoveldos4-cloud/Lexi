package kz.lexi.app.di

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kz.lexi.app.LexiApplication
import kz.lexi.core.common.ClockProvider
import kz.lexi.core.common.IdGenerator
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GraphInstrumentedTest {
    @Test fun applicationExposesExpectedBindings() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        assertTrue(app is LexiApplication)
        val graph = EntryPointAccessors.fromApplication(app, DebugGraph::class.java)
        assertSame(ClockProvider.SYSTEM, graph.clock())
        assertSame(IdGenerator.RANDOM, graph.ids())
        assertSame(Dispatchers.IO, graph.io())
        assertSame(Dispatchers.Default, graph.defaultDispatcher())
        assertSame(Dispatchers.Main, graph.main())
    }
}
