package dev.mimir.control

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.MimirDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MimirRobolectricTest {

    @Test
    fun databaseSeedsDefaultAisAndTemplates() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = MimirDatabase.getInstance(app)
        MimirDatabase.ensureSeeded(db)
        val ais = db.aiDao().getAll()
        val templates = db.templateDao().getAll()
        assertEquals(Defaults.defaultAis.size + Defaults.catalogueAis.size, ais.size)
        assertEquals(Defaults.defaultTemplates.size, templates.size)
    }

    @Test
    fun mainActivityLaunchesAndRecreatesCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(!activity.isFinishing)
        controller.recreate()
        assertTrue(!controller.get().isFinishing)
    }

    @Test
    fun firstLaunchHealthProbeHandlesUnconfiguredServersSafely() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = dev.mimir.control.ui.MimirViewModel(app)
        vm.refreshAllHealth()
        kotlinx.coroutines.delay(150)
        assertTrue(vm.settings.value.servers.all { it.host.isEmpty() })
    }
}
