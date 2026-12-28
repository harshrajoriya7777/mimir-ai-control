package dev.mimir.control

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.MimirDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimirInstrumentedTest {

    @Test
    fun appContextAndDatabaseDefaultsArePopulated() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<MimirApplication>()
        assertEquals("dev.mimir.control", app.packageName)
        MimirDatabase.ensureSeeded(app.database)
        val ais = app.database.aiDao().getAll()
        assertEquals(Defaults.defaultAis.size + Defaults.catalogueAis.size, ais.size)
    }
}
