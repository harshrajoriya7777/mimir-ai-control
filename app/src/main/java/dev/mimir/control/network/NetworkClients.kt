package dev.mimir.control.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import dev.mimir.control.BuildConfig
import dev.mimir.control.data.model.ChatMessage
import dev.mimir.control.data.model.LifeOsService
import dev.mimir.control.data.model.ServiceHealthStatus
import dev.mimir.control.data.model.UpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object EndpointPolicy {
    fun isAllowedLocalOrTailscaleHost(host: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        if (h == "127.0.0.1" ||
            h.endsWith(".ts.net")
        ) {
            return true
        }
        val parts = h.split(".")
        if (parts.size == 4) {
            val octets = parts.mapNotNull { it.toIntOrNull() }
            if (octets.size == 4 && octets[0] == 100 && octets[1] in 64..127) {
                return true
            }
        }
        return false
    }

    fun isSafeUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.startsWith("https://")) return true
        if (lower.startsWith("http://")) {
            val hostPort = lower.removePrefix("http://").substringBefore("/")
            val host = hostPort.substringBefore(":")
            return isAllowedLocalOrTailscaleHost(host)
        }
        return false
    }
}

class NetworkClients {

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val shortClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun probeLifeOsService(
        service: LifeOsService,
        baseUrl: String
    ): ServiceHealthStatus = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!EndpointPolicy.isSafeUrl(baseUrl)) {
            return@withContext ServiceHealthStatus(
                serviceId = service.id,
                isReachable = false,
                metricText = "Blocked",
                detail = "Cleartext blocked for non-local host",
                checkedAtEpochMs = now
            )
        }
        val cleanBase = baseUrl.trimEnd('/')
        val probeUrl = when (service.id) {
            "memos" -> "$cleanBase/api/v1/memos?pageSize=1"
            "vikunja" -> "$cleanBase/api/v1/info"
            "ntfy" -> "$cleanBase/v1/health"
            "gatus" -> "$cleanBase/health"
            else -> "$cleanBase/"
        }
        val start = System.currentTimeMillis()
        try {
            var chosenCode = 0
            var chosenBody = ""
            val req = Request.Builder().url(probeUrl).get().build()
            shortClient.newCall(req).execute().use { resp ->
                chosenCode = resp.code
                chosenBody = resp.body?.string().orEmpty()
            }
            // Newer Memos releases deprecate/remove /api/v1/memos unauthenticated check (404/410)
            // even while the Memos service and web UI are healthy on /healthz or /.
            if (service.id == "memos" && (chosenCode == 404 || chosenCode == 410)) {
                for (fallbackUrl in listOf("$cleanBase/healthz", "$cleanBase/")) {
                    val fbReq = Request.Builder().url(fallbackUrl).get().build()
                    val (fbCode, fbBody) = shortClient.newCall(fbReq).execute().use { fbResp ->
                        fbResp.code to fbResp.body?.string().orEmpty()
                    }
                    chosenCode = fbCode
                    chosenBody = fbBody
                    if (fbCode in 200..299 || fbCode == 401 || fbCode == 403) break
                }
            }
            val latency = System.currentTimeMillis() - start
            val eval = ServiceProbePolicy.evaluateResponse(
                serviceId = service.id,
                httpCode = chosenCode,
                body = chosenBody,
                latencyMs = latency,
                memosCountParser = { raw -> parseMemosCount(raw) }
            )
            ServiceHealthStatus(
                serviceId = service.id,
                isReachable = eval.isReachable,
                latencyMs = latency,
                metricText = eval.metricText,
                detail = eval.statusDetail,
                checkedAtEpochMs = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            ServiceHealthStatus(
                serviceId = service.id,
                isReachable = false,
                metricText = "—",
                detail = e.message ?: "Unreachable",
                checkedAtEpochMs = System.currentTimeMillis()
            )
        }
    }

    private fun parseMemosCount(body: String): String? {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val total = obj["totalSize"]?.jsonPrimitive?.content?.toIntOrNull()
            if (total != null) return "$total notes"
            val arr = obj["memos"]?.jsonArray
            if (arr != null) return "${arr.size} shown"
            null
        }.getOrNull()
    }

    suspend fun testOpenAiCompatibleConnection(
        baseUrl: String,
        model: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("API base URL must use HTTPS."))
        }
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("API key is required."))
        }
        try {
            val modelsReq = Request.Builder()
                .url("$cleanBase/models")
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()
            httpClient.newCall(modelsReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    return@withContext Result.success("Connected (HTTP ${resp.code}, /models verified)")
                }
                val errBody = resp.body?.string().orEmpty().take(180)
                if (resp.code == 404 || resp.code == 405) {
                    val payload = buildJsonObject {
                        put("model", model.ifBlank { "gpt-4o-mini" })
                        put("max_tokens", 1)
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", "ping")
                            })
                        })
                    }.toString()
                    val chatReq = Request.Builder()
                        .url("$cleanBase/chat/completions")
                        .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                        .post(payload.toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(chatReq).execute().use { chatResp ->
                        return@withContext if (chatResp.isSuccessful) {
                            Result.success("Connected (HTTP ${chatResp.code}, /chat/completions verified)")
                        } else {
                            Result.failure(RuntimeException("HTTP ${chatResp.code}: ${chatResp.body?.string().orEmpty().take(160)}"))
                        }
                    }
                }
                Result.failure(RuntimeException("HTTP ${resp.code}: $errBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendOpenAiChat(
        baseUrl: String,
        model: String,
        apiKey: String,
        history: List<ChatMessage>,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("API base URL must use HTTPS."))
        }
        try {
            val msgs = buildJsonArray {
                history.takeLast(12).filter { it.role == "user" || it.role == "assistant" }.forEach { msg ->
                    add(buildJsonObject {
                        put("role", msg.role)
                        put("content", msg.content)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }
            val payload = buildJsonObject {
                put("model", model)
                put("messages", msgs)
            }.toString()

            val req = Request.Builder()
                .url("$cleanBase/chat/completions")
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("HTTP ${resp.code}: ${raw.take(220)}"))
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val content = root["choices"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content
                    ?: return@withContext Result.failure(RuntimeException("Empty model response"))
                Result.success(content)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchNtfyRecentMessages(baseUrl: String, topic: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val cleanTopic = topic.trim()
            if (cleanTopic.isEmpty()) return@withContext Result.success(emptyList())
            val url = "${baseUrl.trimEnd('/')}/$cleanTopic/json?poll=1&since=24h"
            if (!EndpointPolicy.isSafeUrl(url)) {
                return@withContext Result.failure(IllegalArgumentException("Unsafe ntfy endpoint"))
            }
            try {
                val req = Request.Builder().url(url).get().build()
                shortClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(RuntimeException("HTTP ${resp.code}"))
                    }
                    val lines = resp.body?.string().orEmpty().lines().filter { it.isNotBlank() }
                    val parsed = lines.mapNotNull { line ->
                        runCatching {
                            val obj = json.parseToJsonElement(line) as? JsonObject ?: return@runCatching null
                            if (obj["event"]?.jsonPrimitive?.content != "message") return@runCatching null
                            val title = obj["title"]?.jsonPrimitive?.content
                            val msg = obj["message"]?.jsonPrimitive?.content ?: return@runCatching null
                            if (!title.isNullOrBlank()) "$title: $msg" else msg
                        }.getOrNull()
                    }.reversed()
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun fetchUpdateManifest(manifestUrl: String): Result<UpdateManifest> =
        withContext(Dispatchers.IO) {
            if (!manifestUrl.trim().startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("Update manifest URL must use HTTPS."))
            }
            try {
                val req = Request.Builder().url(manifestUrl.trim()).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(RuntimeException("HTTP ${resp.code}"))
                    }
                    val manifest = json.decodeFromString<UpdateManifest>(resp.body?.string().orEmpty())
                    Result.success(manifest)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun downloadAndVerifyUpdateApk(
        context: Context,
        manifest: UpdateManifest
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!manifest.apkUrl.startsWith("https://")) {
            return@withContext Result.failure(SecurityException("APK URL must use HTTPS."))
        }
        try {
            val outFile = File(context.cacheDir, "mimir-update-${manifest.versionCode}.apk")
            val req = Request.Builder().url(manifest.apkUrl).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Download failed: HTTP ${resp.code}"))
                }
                val bytes = resp.body?.bytes()
                    ?: return@withContext Result.failure(RuntimeException("Empty APK body"))
                outFile.writeBytes(bytes)
            }

            // 1. Verify SHA-256 of APK file
            val digest = MessageDigest.getInstance("SHA-256").digest(outFile.readBytes())
            val actualSha = digest.joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(manifest.sha256.replace(":", "").trim(), ignoreCase = true)) {
                outFile.delete()
                return@withContext Result.failure(SecurityException("APK SHA-256 checksum mismatch."))
            }

            // 2. Verify APK packageName, newer versionCode, and signing certificate
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(outFile.absolutePath, flags)
            if (archiveInfo == null) {
                outFile.delete()
                return@withContext Result.failure(SecurityException("Downloaded file is not a valid Android APK."))
            }
            if (archiveInfo.packageName != context.packageName) {
                outFile.delete()
                return@withContext Result.failure(
                    SecurityException("APK package mismatch: ${archiveInfo.packageName} != ${context.packageName}")
                )
            }
            val downloadedVer = PackageInfoCompat.getLongVersionCode(archiveInfo)
            if (downloadedVer <= BuildConfig.VERSION_CODE.toLong()) {
                outFile.delete()
                return@withContext Result.failure(
                    SecurityException("Downloaded APK versionCode ($downloadedVer) is not newer than installed (${BuildConfig.VERSION_CODE}).")
                )
            }

            val installedCerts = getInstalledSigningSha256(context)
            val downloadedCerts = getApkFileSigningSha256(archiveInfo)
            if (installedCerts.isEmpty() || downloadedCerts.none { it in installedCerts }) {
                outFile.delete()
                return@withContext Result.failure(
                    SecurityException("Downloaded APK signature does not match installed app signature.")
                )
            }
            val expectedManifestCert = manifest.signingCertSha256.replace(":", "").trim().lowercase()
            if (expectedManifestCert.isNotEmpty() && expectedManifestCert !in downloadedCerts) {
                outFile.delete()
                return@withContext Result.failure(
                    SecurityException("Downloaded APK signature does not match manifest signingCertSha256.")
                )
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledSigningSha256(context: Context): Set<String> {
        val pm = context.packageManager
        val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        } ?: return emptySet()
        return pkg.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun getApkFileSigningSha256(pkg: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.signingInfo?.apkContentsSigners
        } else {
            pkg.signatures
        } ?: return emptySet()
        return sigs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
