package dev.mimir.control

import android.app.Application
import android.webkit.CookieManager
import dev.mimir.control.data.local.MimirDatabase
import dev.mimir.control.data.local.SecureVault
import dev.mimir.control.data.local.SettingsDataStore
import dev.mimir.control.network.NetworkClients
import dev.mimir.control.ssh.SshManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MimirApplication : Application() {

    lateinit var database: MimirDatabase
        private set
    lateinit var settingsStore: SettingsDataStore
        private set
    lateinit var secureVault: SecureVault
        private set
    lateinit var sshManager: SshManager
        private set
    lateinit var networkClients: NetworkClients
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = MimirDatabase.getInstance(this)
        settingsStore = SettingsDataStore(this)
        secureVault = SecureVault(this)
        sshManager = SshManager(secureVault)
        networkClients = NetworkClients()

        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
        }

        appScope.launch {
            MimirDatabase.ensureSeeded(database)
        }
    }
}
