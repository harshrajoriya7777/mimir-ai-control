package dev.mimir.control.ssh

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import dev.mimir.control.data.local.SecureVault
import dev.mimir.control.data.model.HostKeyVerificationRequest
import dev.mimir.control.data.model.LifeOsService
import dev.mimir.control.data.model.ServerProfile
import dev.mimir.control.data.model.TunnelState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64

enum class AllowListedCommand(
    val id: String,
    val title: String,
    val command: String,
    val targetHermes: Boolean = false,
    val requiresConfirmation: Boolean = false
) {
    SYSTEM_STATUS(
        id = "sys_status",
        title = "System status (RAM, disk, uptime)",
        command = "uname -a && uptime && free -h && df -h /"
    ),
    DOCKER_AND_PORTS(
        id = "docker_ports",
        title = "Services & local ports",
        command = "(docker ps --format 'table {{.Names}}\\t{{.Status}}' 2>/dev/null || echo 'docker not active') && ss -tlnp 2>/dev/null | head -n 25"
    ),
    BACKUP_CHECK(
        id = "backup_check",
        title = "Nightly backup schedule check",
        command = "(crontab -l 2>/dev/null | grep -E 'backup|30 3|03:30' || echo 'No matching user crontab line') && ls -lh /var/backups /home/ubuntu/backups 2>/dev/null | head -n 15 || true"
    ),
    HERMES_GATEWAY_STATUS(
        id = "hermes_status",
        title = "Hermes gateway status",
        command = "export XDG_RUNTIME_DIR=\"\${XDG_RUNTIME_DIR:-/run/user/$(id -u)}\"; systemctl is-active hermes-gateway 2>/dev/null || systemctl --user is-active hermes-gateway 2>/dev/null || (pgrep -af hermes >/dev/null && echo 'active' || echo 'inactive')",
        targetHermes = true
    ),
    HERMES_GATEWAY_START(
        id = "hermes_start",
        title = "Start Hermes gateway",
        command = "export XDG_RUNTIME_DIR=\"\${XDG_RUNTIME_DIR:-/run/user/$(id -u)}\"; sudo -n systemctl start hermes-gateway 2>/dev/null || systemctl --user start hermes-gateway",
        targetHermes = true,
        requiresConfirmation = true
    ),
    HERMES_GATEWAY_RESTART(
        id = "hermes_restart",
        title = "Restart Hermes gateway",
        command = "export XDG_RUNTIME_DIR=\"\${XDG_RUNTIME_DIR:-/run/user/$(id -u)}\"; sudo -n systemctl restart hermes-gateway 2>/dev/null || systemctl --user restart hermes-gateway",
        targetHermes = true,
        requiresConfirmation = true
    ),
    HERMES_GATEWAY_STOP(
        id = "hermes_stop",
        title = "Stop Hermes gateway",
        command = "export XDG_RUNTIME_DIR=\"\${XDG_RUNTIME_DIR:-/run/user/$(id -u)}\"; sudo -n systemctl stop hermes-gateway 2>/dev/null || systemctl --user stop hermes-gateway",
        targetHermes = true,
        requiresConfirmation = true
    )
}

data class SshCommandResult(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val error: String? = null
)

data class TunnelSnapshot(
    val state: TunnelState = TunnelState.DISCONNECTED,
    val forwardedPorts: Map<Int, Int> = emptyMap(),
    val errorMessage: String? = null,
    val verifiedHostFingerprint: String? = null,
    val connectedServerName: String? = null,
    val connectedViaHost: String? = null,
    val includesVaultwarden: Boolean = false
)

class SshManager(private val vault: SecureVault) {

    init {
        configureJschEd25519()
    }

    companion object {
        fun configureJschEd25519() {
            // Use JSch's BouncyCastle Ed25519 backend so Android Conscrypt does not hit EdECPublicKey ClassCastException
            JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
            JSch.setConfig("keypairgen_fromprivate.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
            JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
            JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        }
    }

    private val mutex = Mutex()
    private val tofuMutex = Mutex()
    private val hostKeyVerifier = HostKeyVerifier(vault)

    private var lifeOsSession: Session? = null
    private var pendingTofuDeferred: CompletableDeferred<Boolean>? = null

    private val _tunnelSnapshot = MutableStateFlow(TunnelSnapshot())
    val tunnelSnapshot: StateFlow<TunnelSnapshot> = _tunnelSnapshot.asStateFlow()

    private val _pendingHostKeyPrompt = MutableStateFlow<HostKeyVerificationRequest?>(null)
    val pendingHostKeyPrompt: StateFlow<HostKeyVerificationRequest?> = _pendingHostKeyPrompt.asStateFlow()

    fun respondToHostKeyPrompt(trusted: Boolean) {
        _pendingHostKeyPrompt.value = null
        pendingTofuDeferred?.complete(trusted)
        pendingTofuDeferred = null
    }

    fun getLocalUrlForService(service: LifeOsService): String? {
        val localPort = _tunnelSnapshot.value.forwardedPorts[service.remotePort] ?: return null
        val normalizedPath = if (service.path.startsWith("/")) service.path else "/${service.path}"
        return "http://127.0.0.1:$localPort$normalizedPath"
    }

    suspend fun connectLifeOsTunnel(
        server: ServerProfile,
        services: List<LifeOsService>,
        includeVaultwarden: Boolean,
        hostOverride: String? = null,
        forceReconnect: Boolean = false
    ): Result<TunnelSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val targetHost = hostOverride?.takeIf { it.isNotBlank() } ?: server.host
            val current = _tunnelSnapshot.value
            if (!forceReconnect &&
                current.state == TunnelState.CONNECTED &&
                lifeOsSession?.isConnected == true &&
                current.connectedViaHost == targetHost &&
                current.includesVaultwarden == includeVaultwarden
            ) {
                return@withLock Result.success(current)
            }

            _tunnelSnapshot.value = TunnelSnapshot(
                state = TunnelState.CONNECTING,
                connectedServerName = server.name,
                connectedViaHost = targetHost
            )

            try {
                disconnectInternal()
                val effectiveServer = server.copy(host = targetHost)
                val session = createAndConnectSession(effectiveServer)
                val activeServices = services.filter {
                    it.isVisible || (it.id == "vaultwarden" && includeVaultwarden)
                }
                val portMap = mutableMapOf<Int, Int>()
                for (svc in activeServices) {
                    val localPort = bindLocalForward(session, svc.remotePort)
                    portMap[svc.remotePort] = localPort
                }
                lifeOsSession = session
                val fp = session.hostKey?.let {
                    FingerprintUtil.sha256Fingerprint(Base64.getDecoder().decode(it.key))
                }
                val snap = TunnelSnapshot(
                    state = TunnelState.CONNECTED,
                    forwardedPorts = portMap,
                    verifiedHostFingerprint = fp,
                    connectedServerName = server.name,
                    connectedViaHost = targetHost,
                    includesVaultwarden = includeVaultwarden
                )
                _tunnelSnapshot.value = snap
                Result.success(snap)
            } catch (e: Exception) {
                disconnectInternal()
                val snap = TunnelSnapshot(
                    state = TunnelState.ERROR,
                    errorMessage = e.message ?: "SSH tunnel connection failed",
                    connectedServerName = server.name,
                    connectedViaHost = targetHost
                )
                _tunnelSnapshot.value = snap
                Result.failure(e)
            }
        }
    }

    suspend fun disconnectTunnel() = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectInternal()
            _tunnelSnapshot.value = TunnelSnapshot(state = TunnelState.DISCONNECTED)
        }
    }

    fun isTunnelAlive(): Boolean = lifeOsSession?.isConnected == true

    suspend fun executeAllowListedCommand(
        server: ServerProfile,
        cmd: AllowListedCommand,
        hostOverride: String? = null
    ): SshCommandResult = withContext(Dispatchers.IO) {
        var transientSession: Session? = null
        try {
            val targetHost = hostOverride?.takeIf { it.isNotBlank() } ?: server.host
            val effectiveServer = server.copy(host = targetHost)
            val pooledSession = if (!server.isHermes &&
                lifeOsSession?.isConnected == true &&
                _tunnelSnapshot.value.connectedViaHost == targetHost
            ) {
                lifeOsSession
            } else {
                null
            }
            val session = if (pooledSession != null) {
                pooledSession
            } else {
                createAndConnectSession(effectiveServer).also { transientSession = it }
            }
            val channel = try {
                session.openChannel("exec") as ChannelExec
            } catch (_: Exception) {
                if (pooledSession != null) {
                    val fresh = createAndConnectSession(effectiveServer).also { transientSession = it }
                    fresh.openChannel("exec") as ChannelExec
                } else {
                    throw JSchException("Unable to open SSH exec channel on $targetHost:${server.sshPort}")
                }
            }
            channel.setCommand(cmd.command)
            val stdoutBuf = ByteArrayOutputStream()
            val stderrBuf = ByteArrayOutputStream()
            channel.outputStream = null
            channel.setErrStream(stderrBuf)
            val inputStream = channel.inputStream
            channel.connect(10_000)

            val buffer = ByteArray(4096)
            val start = System.currentTimeMillis()
            while (true) {
                while (inputStream.available() > 0) {
                    val read = inputStream.read(buffer, 0, buffer.size)
                    if (read < 0) break
                    stdoutBuf.write(buffer, 0, read)
                }
                if (channel.isClosed) {
                    if (inputStream.available() > 0) continue
                    break
                }
                if (System.currentTimeMillis() - start > 15_000) {
                    channel.disconnect()
                    return@withContext SshCommandResult(
                        command = cmd.command,
                        exitCode = -1,
                        stdout = stdoutBuf.toString(Charsets.UTF_8.name()),
                        stderr = stderrBuf.toString(Charsets.UTF_8.name()),
                        error = "Command timed out after 15s"
                    )
                }
                Thread.sleep(60)
            }
            val exitStatus = channel.exitStatus
            channel.disconnect()
            SshCommandResult(
                command = cmd.command,
                exitCode = exitStatus,
                stdout = stdoutBuf.toString(Charsets.UTF_8.name()).trim(),
                stderr = stderrBuf.toString(Charsets.UTF_8.name()).trim()
            )
        } catch (e: Exception) {
            SshCommandResult(
                command = cmd.command,
                exitCode = -1,
                stdout = "",
                stderr = "",
                error = e.message ?: "SSH command failed"
            )
        } finally {
            transientSession?.disconnect()
        }
    }

    suspend fun probeServerReachable(
        server: ServerProfile,
        hostOverride: String? = null
    ): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        var session: Session? = null
        try {
            val targetHost = hostOverride?.takeIf { it.isNotBlank() } ?: server.host
            session = createAndConnectSession(server.copy(host = targetHost))
            val latency = System.currentTimeMillis() - start
            val fp = session.hostKey?.let {
                FingerprintUtil.sha256Fingerprint(Base64.getDecoder().decode(it.key))
            } ?: ""
            Result.success(latency to fp)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            session?.disconnect()
        }
    }

    private fun createAndConnectSession(server: ServerProfile): Session {
        if (server.host.isBlank()) {
            throw IllegalStateException("Server host not configured. Edit server profile in Server Control.")
        }
        val keyBytes = vault.getSshPrivateKeyBytes()
            ?: throw IllegalStateException("No SSH private key imported. Import your key in Server Control or Settings.")
        val passphrase = vault.getSshPassphrase()

        when (val validation = SshKeyValidator.validate(keyBytes, passphrase)) {
            is KeyValidationResult.ValidUnencrypted,
            is KeyValidationResult.ValidDecrypted -> Unit
            is KeyValidationResult.NeedsPassphrase ->
                throw IllegalStateException("SSH key requires a passphrase. Re-import it with its passphrase.")
            is KeyValidationResult.WrongPassphrase ->
                throw IllegalStateException("Stored SSH passphrase is incorrect. Re-import the key.")
            is KeyValidationResult.Invalid ->
                throw IllegalStateException("Stored SSH key is invalid: ${validation.reason}")
        }

        val jsch = JSch()
        jsch.addIdentity("mimir_user_key", keyBytes, null, passphrase?.toByteArray(Charsets.UTF_8))

        var verificationFailure: Throwable? = null
        jsch.hostKeyRepository = object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val alg = runCatching { HostKey(host, key).type }.getOrDefault("ssh-ed25519")
                return when (val outcome = hostKeyVerifier.verify(server, alg, key)) {
                    is HostKeyCheckOutcome.Trusted -> HostKeyRepository.OK
                    is HostKeyCheckOutcome.Mismatch -> {
                        verificationFailure = HostKeyMismatchException(
                            host = host,
                            expectedFingerprint = outcome.expected,
                            actualFingerprint = outcome.actual
                        )
                        HostKeyRepository.CHANGED
                    }
                    is HostKeyCheckOutcome.NeedsTofuApproval -> {
                        // Serialize concurrent TOFU prompts so parallel probes never clash
                        val accepted = runBlocking {
                            tofuMutex.withLock {
                                val recheck = hostKeyVerifier.verify(server, alg, key)
                                if (recheck is HostKeyCheckOutcome.Trusted) {
                                    true
                                } else {
                                    val deferred = CompletableDeferred<Boolean>()
                                    pendingTofuDeferred = deferred
                                    _pendingHostKeyPrompt.value = outcome.request
                                    val ok = withTimeoutOrNull(90_000) { deferred.await() } ?: false
                                    if (ok) {
                                        hostKeyVerifier.trustOnFirstUse(server, outcome.request.sha256Fingerprint)
                                    }
                                    ok
                                }
                            }
                        }
                        if (accepted) {
                            HostKeyRepository.OK
                        } else {
                            verificationFailure = HostKeyRejectedException(
                                host = host,
                                fingerprint = outcome.request.sha256Fingerprint
                            )
                            HostKeyRepository.NOT_INCLUDED
                        }
                    }
                }
            }

            override fun add(hostkey: HostKey?, ui: UserInfo?) {}
            override fun remove(host: String?, type: String?) {}
            override fun remove(host: String?, type: String?, key: ByteArray?) {}
            override fun getKnownHostsRepositoryID(): String = "mimir-keystore-pinned"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }

        val session = jsch.getSession(server.username, server.host, server.sshPort)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "publickey")
        session.setConfig("server_host_key", "ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256")
        session.serverAliveInterval = 15_000
        session.serverAliveCountMax = 3
        session.timeout = 12_000

        try {
            session.connect(12_000)
        } catch (e: JSchException) {
            verificationFailure?.let { throw it }
            throw e
        }
        return session
    }

    private fun bindLocalForward(session: Session, remotePort: Int): Int {
        return try {
            session.setPortForwardingL("127.0.0.1", remotePort, "127.0.0.1", remotePort)
            remotePort
        } catch (_: JSchException) {
            val freePort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            session.setPortForwardingL("127.0.0.1", freePort, "127.0.0.1", remotePort)
            freePort
        }
    }

    private fun disconnectInternal() {
        runCatching { lifeOsSession?.disconnect() }
        lifeOsSession = null
    }
}
