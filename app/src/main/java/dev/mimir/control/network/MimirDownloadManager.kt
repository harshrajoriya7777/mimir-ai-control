package dev.mimir.control.network

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.mimir.control.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class DecodedDataUri(
    val bytes: ByteArray,
    val mimeType: String
)

data class SavedDownloadInfo(
    val fileName: String,
    val mimeType: String,
    val uri: Uri?,
    val sizeBytes: Long = 0L
)

enum class DownloadStatus {
    DOWNLOADING,
    SAVING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DownloadTaskProgress(
    val id: String,
    val notifId: Int,
    val fileName: String,
    val status: DownloadStatus,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val progressFraction: Float? = null,
    val speedBytesPerSec: Long = 0L,
    val segmentsDone: Int = 0,
    val segmentsTotal: Int = 0,
    val statusDetail: String = "Preparing...",
    val savedUri: Uri? = null,
    val mimeType: String = "application/octet-stream",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Sliding-window smoothed byte-rate calculator for live download speed readouts.
 */
class DownloadSpeedMeter(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastSampleAtMs: Long = clockMs()
    private var lastSampleBytes: Long = 0L
    private var smoothedBps: Long = 0L

    @Synchronized
    fun sample(totalBytesSoFar: Long): Long {
        val now = clockMs()
        val elapsedMs = now - lastSampleAtMs
        if (elapsedMs >= 350L) {
            val deltaBytes = (totalBytesSoFar - lastSampleBytes).coerceAtLeast(0L)
            val instantBps = (deltaBytes * 1000L) / elapsedMs.coerceAtLeast(1L)
            smoothedBps = if (smoothedBps <= 0L) {
                instantBps
            } else {
                ((smoothedBps * 5L) + (instantBps * 5L)) / 10L
            }
            lastSampleAtMs = now
            lastSampleBytes = totalBytesSoFar
        }
        return smoothedBps
    }
}

/**
 * Shared system-download coordinator for AI WebViews, API chat exports, and Mimir's built-in browser.
 * Saves HTTP(S), blob:, data:, and generated text files directly to the Android Downloads folder
 * cleanly under Scoped Storage (API 29+) and legacy external storage (API 26-28), with live progress & speed.
 */
object MimirDownloadManager {

    private const val DOWNLOAD_CHANNEL_ID = "mimir_downloads"
    private val notificationIdSeq = AtomicInteger(4000)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _downloadTasks = MutableStateFlow<List<DownloadTaskProgress>>(emptyList())
    val downloadTasks: StateFlow<List<DownloadTaskProgress>> = _downloadTasks.asStateFlow()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 6
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return when {
            bytesPerSec < 1024L -> "$bytesPerSec B/s"
            bytesPerSec < 1024L * 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        }
    }

    private fun registerDownloadTask(
        fileName: String,
        mimeType: String,
        totalBytes: Long? = null,
        segmentsTotal: Int = 0
    ): DownloadTaskProgress {
        val task = DownloadTaskProgress(
            id = UUID.randomUUID().toString(),
            notifId = notificationIdSeq.incrementAndGet(),
            fileName = fileName,
            status = DownloadStatus.DOWNLOADING,
            totalBytes = totalBytes?.takeIf { it > 0L },
            segmentsTotal = segmentsTotal,
            statusDetail = "Connecting..."
        )
        _downloadTasks.update { current ->
            (listOf(task) + current).take(20)
        }
        return task
    }

    private fun updateDownloadTask(
        id: String,
        transform: (DownloadTaskProgress) -> DownloadTaskProgress
    ): DownloadTaskProgress? {
        var updated: DownloadTaskProgress? = null
        _downloadTasks.update { current ->
            current.map { item ->
                if (item.id == id) {
                    val next = transform(item).copy(updatedAtMs = System.currentTimeMillis())
                    updated = next
                    next
                } else {
                    item
                }
            }
        }
        return updated
    }

    fun cancelDownload(id: String, context: Context? = null) {
        activeJobs.remove(id)?.cancel()
        val cancelled = updateDownloadTask(id) {
            it.copy(
                status = DownloadStatus.CANCELLED,
                speedBytesPerSec = 0L,
                statusDetail = "Cancelled"
            )
        }
        if (context != null && cancelled != null) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(cancelled.notifId)
        }
    }

    fun clearFinishedDownloads() {
        _downloadTasks.update { list ->
            list.filter {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.SAVING
            }
        }
    }

    fun openSavedDownload(context: Context, item: DownloadTaskProgress) {
        val uri = item.savedUri
        if (uri != null) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, item.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            }
        }
        openDownloadsFolder(context)
    }

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    internal fun resolveDownloadFileName(
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): String {
        val fromRfc5987 = contentDisposition?.let { disp ->
            Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;\r\n]+)""")
                .find(disp)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.trim('"')
                ?.let { raw -> runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw) }
        }
        val fromSimpleDisp = if (fromRfc5987.isNullOrBlank()) {
            contentDisposition?.let { disp ->
                Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
                    .find(disp)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim()
            }
        } else {
            null
        }

        val rawCandidate = (fromRfc5987 ?: fromSimpleDisp)?.takeIf { it.isNotBlank() }
            ?: runCatching {
                URLUtil.guessFileName(url, contentDisposition, mimeType)
            }.getOrDefault("mimir_download.bin")

        val sanitized = rawCandidate
            .replace(Regex("""[\\/:*?"<>|\x00-\x1f]"""), "_")
            .trim()
            .ifBlank { "mimir_download" }

        val hasExt = '.' in sanitized.substringAfterLast('/', sanitized) &&
            !sanitized.endsWith('.')
        if (hasExt && !sanitized.endsWith(".bin", ignoreCase = true)) {
            return sanitized
        }

        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val ext = mimeToExtension(cleanMime)
        return if (!ext.isNullOrBlank()) {
            if (sanitized.endsWith(".bin", ignoreCase = true)) {
                sanitized.dropLast(4) + "." + ext
            } else if (!hasExt) {
                "$sanitized.$ext"
            } else {
                sanitized
            }
        } else if (!hasExt) {
            "$sanitized.bin"
        } else {
            sanitized
        }
    }

    internal fun mimeToExtension(mimeType: String?): String? {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
        if (clean.isEmpty() || clean == "application/octet-stream") return null
        return when (clean) {
            "text/markdown" -> "md"
            "text/csv" -> "csv"
            "application/json" -> "json"
            "image/svg+xml" -> "svg"
            "image/webp" -> "webp"
            "text/plain" -> "txt"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)
        }
    }

    internal fun decodeDataUri(dataUri: String, fallbackMime: String? = null): DecodedDataUri {
        require(dataUri.startsWith("data:", ignoreCase = true)) { "Not a data URI" }
        val commaIdx = dataUri.indexOf(',')
        require(commaIdx > 4) { "Malformed data URI" }
        val meta = dataUri.substring(5, commaIdx)
        val payload = dataUri.substring(commaIdx + 1)
        val isBase64 = meta.split(';').any { it.equals("base64", ignoreCase = true) }
        val parsedMime = meta.split(';')
            .firstOrNull()
            ?.trim()
            ?.takeIf { it.contains('/') }
            ?: fallbackMime?.substringBefore(';')?.trim()
            ?: "application/octet-stream"

        val bytes = if (isBase64) {
            Base64.decode(payload.trim(), Base64.DEFAULT)
        } else {
            val decoded = runCatching { URLDecoder.decode(payload, "UTF-8") }.getOrDefault(payload)
            decoded.toByteArray(Charsets.UTF_8)
        }
        return DecodedDataUri(bytes = bytes, mimeType = parsedMime)
    }

    class WebBlobDownloadBridge(
        private val appContext: Context,
        private val onSaved: (SavedDownloadInfo) -> Unit,
        private val onError: (String) -> Unit
    ) {
        @JavascriptInterface
        fun saveBase64File(base64Data: String, fileName: String, mimeType: String) {
            scope.launch {
                val res = if (base64Data.startsWith("data:", ignoreCase = true)) {
                    runCatching {
                        val decoded = decodeDataUri(base64Data, mimeType)
                        val resolvedName = resolveDownloadFileName(
                            url = "https://download.local/$fileName",
                            contentDisposition = "attachment; filename=\"$fileName\"",
                            mimeType = decoded.mimeType
                        )
                        saveInputStreamToDownloads(
                            context = appContext,
                            fileName = resolvedName,
                            mimeType = decoded.mimeType,
                            input = ByteArrayInputStream(decoded.bytes)
                        )
                    }.getOrElse { Result.failure(it) }
                } else {
                    runCatching {
                        val bytes = Base64.decode(base64Data.trim(), Base64.DEFAULT)
                        val resolvedName = resolveDownloadFileName(
                            url = "https://download.local/$fileName",
                            contentDisposition = "attachment; filename=\"$fileName\"",
                            mimeType = mimeType
                        )
                        saveInputStreamToDownloads(
                            context = appContext,
                            fileName = resolvedName,
                            mimeType = mimeType.ifBlank { "application/octet-stream" },
                            input = ByteArrayInputStream(bytes)
                        )
                    }.getOrElse { Result.failure(it) }
                }

                res.onSuccess { info ->
                    notifyDownloadCompleted(appContext, info)
                    postToast(appContext, "Downloaded ${info.fileName} to Downloads")
                    mainHandler.post { onSaved(info) }
                }.onFailure { err ->
                    val msg = err.message ?: "Could not save file"
                    postToast(appContext, "Download failed: $msg")
                    mainHandler.post { onError(msg) }
                }
            }
        }

        @JavascriptInterface
        fun onDownloadError(message: String) {
            val clean = message.ifBlank { "Unable to read blob download from page" }
            postToast(appContext, "Download failed: $clean")
            mainHandler.post { onError(clean) }
        }
    }

    /**
     * Attaches blob:, data:, and HTTP(S) download support (with active session cookies) to any WebView.
     */
    fun attachWebViewDownloads(
        webView: WebView,
        context: Context,
        cookieManager: CookieManager = CookieManager.getInstance(),
        bridgeName: String = "MimirDownloadBridge",
        onStatusMessage: (String) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        webView.addJavascriptInterface(
            WebBlobDownloadBridge(
                appContext = appCtx,
                onSaved = { info -> onStatusMessage("Downloaded ${info.fileName}") },
                onError = { msg -> onStatusMessage("Download failed: $msg") }
            ),
            bridgeName
        )

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleWebDownload(
                webView = webView,
                context = appCtx,
                cookieManager = cookieManager,
                bridgeName = bridgeName,
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                onStatusMessage = onStatusMessage
            )
        }
    }

    fun handleWebDownload(
        webView: WebView?,
        context: Context,
        cookieManager: CookieManager = CookieManager.getInstance(),
        bridgeName: String = "MimirDownloadBridge",
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        onStatusMessage: (String) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return

        if (cleanUrl.startsWith("data:", ignoreCase = true)) {
            scope.launch {
                val res = runCatching {
                    val decoded = decodeDataUri(cleanUrl, mimeType)
                    val fileName = resolveDownloadFileName(
                        url = cleanUrl,
                        contentDisposition = contentDisposition,
                        mimeType = decoded.mimeType
                    )
                    saveInputStreamToDownloads(
                        context = appCtx,
                        fileName = fileName,
                        mimeType = decoded.mimeType,
                        input = ByteArrayInputStream(decoded.bytes)
                    )
                }.getOrElse { Result.failure(it) }

                res.onSuccess { info ->
                    notifyDownloadCompleted(appCtx, info)
                    postToast(appCtx, "Downloaded ${info.fileName} to Downloads")
                    mainHandler.post { onStatusMessage("Downloaded ${info.fileName}") }
                }.onFailure { err ->
                    postToast(appCtx, "Download failed: ${err.message ?: "Error"}")
                }
            }
            return
        }

        if (cleanUrl.startsWith("blob:", ignoreCase = true)) {
            val fileName = resolveDownloadFileName(cleanUrl, contentDisposition, mimeType)
            val safeUrl = cleanUrl.replace("\\", "\\\\").replace("'", "\\'")
            val safeName = fileName.replace("\\", "\\\\").replace("'", "\\'")
            val safeMime = (mimeType ?: "application/octet-stream")
                .substringBefore(';')
                .replace("'", "\\'")
            val js = """
                (function(){
                  fetch('$safeUrl')
                    .then(function(r){
                      if(!r.ok){ throw new Error('HTTP ' + r.status); }
                      return r.blob();
                    })
                    .then(function(b){
                      var resolvedMime = (b && b.type) ? b.type : '$safeMime';
                      var fr = new FileReader();
                      fr.onloadend = function() {
                        if (typeof fr.result === 'string') {
                          $bridgeName.saveBase64File(fr.result, '$safeName', resolvedMime);
                        } else {
                          $bridgeName.onDownloadError('Empty blob response');
                        }
                      };
                      fr.onerror = function() {
                        $bridgeName.onDownloadError('FileReader error');
                      };
                      fr.readAsDataURL(b);
                    })
                    .catch(function(e){
                      $bridgeName.onDownloadError(e && e.message ? e.message : 'Blob fetch failed');
                    });
                })();
            """.trimIndent()
            if (webView != null) {
                mainHandler.post {
                    webView.evaluateJavascript(js, null)
                }
            } else {
                postToast(appCtx, "Unable to capture blob download outside active WebView")
            }
            return
        }

        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            postToast(appCtx, "Unsupported download scheme")
            return
        }

        val resolvedName = resolveDownloadFileName(cleanUrl, contentDisposition, mimeType)
        val cookies = runCatching { cookieManager.getCookie(cleanUrl) }.getOrNull()
        val referer = webView?.url

        val dmResult = runCatching {
            val req = DownloadManager.Request(cleanUrl.toUri())
                .apply {
                    val cleanMime = mimeType?.substringBefore(';')?.trim()
                    if (!cleanMime.isNullOrBlank()) {
                        setMimeType(cleanMime)
                    }
                    if (!userAgent.isNullOrBlank()) {
                        addRequestHeader("User-Agent", userAgent)
                    }
                    if (!cookies.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookies)
                    }
                    if (!referer.isNullOrBlank()) {
                        addRequestHeader("Referer", referer)
                    }
                }
                .setTitle(resolvedName)
                .setDescription("Downloading via Mimir AI Control")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, resolvedName)

            val dm = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(req)
        }

        if (dmResult.isSuccess) {
            postToast(appCtx, "Downloading $resolvedName...")
            onStatusMessage("Downloading $resolvedName")
            return
        }

        // Fallback to OkHttp + MediaStore.Downloads if Android DownloadManager rejects the request
        downloadViaOkHttp(
            context = appCtx,
            url = cleanUrl,
            fileName = resolvedName,
            mimeType = mimeType ?: "application/octet-stream",
            cookies = cookies,
            userAgent = userAgent,
            referer = referer,
            onStatusMessage = onStatusMessage
        )
    }

    fun downloadDirectUrl(
        context: Context,
        url: String,
        suggestedName: String? = null,
        cookieManager: CookieManager = CookieManager.getInstance(),
        userAgent: String? = null,
        referer: String? = null,
        origin: String? = null,
        mimeHint: String? = null,
        onStatusMessage: (String) -> Unit = {}
    ) {
        val clean = url.trim()
        if (clean.startsWith("data:", ignoreCase = true)) {
            handleWebDownload(
                webView = null,
                context = context,
                cookieManager = cookieManager,
                url = clean,
                userAgent = userAgent,
                contentDisposition = suggestedName?.let { "attachment; filename=\"$it\"" },
                mimeType = mimeHint,
                onStatusMessage = onStatusMessage
            )
            return
        }
        val appCtx = context.applicationContext
        val cookies = runCatching { cookieManager.getCookie(clean) }.getOrNull()
        val fileName = suggestedName?.takeIf { it.isNotBlank() }
            ?: resolveDownloadFileName(clean, null, mimeHint)
        downloadViaOkHttp(
            context = appCtx,
            url = clean,
            fileName = fileName,
            mimeType = mimeHint ?: "application/octet-stream",
            cookies = cookies,
            userAgent = userAgent,
            referer = referer,
            origin = origin,
            cookieManager = cookieManager,
            onStatusMessage = onStatusMessage
        )
    }

    /**
     * Downloads a live video stream detected in the browser:
     * - Uses per-stream iframe Referer & Origin headers when present.
     * - Direct MP4/WebM/MOV downloads cleanly (auto-switches to HLS if a masked URL returns #EXTM3U).
     * - Unencrypted HLS (.m3u8) playlists resolve best variant and assemble segments into Downloads.
     * - Encrypted/DRM HLS streams fail honestly with an informative message.
     */
    fun downloadVideoStream(
        context: Context,
        stream: DetectedVideoStream,
        cookieManager: CookieManager = CookieManager.getInstance(),
        userAgent: String? = null,
        referer: String? = null,
        onStatusMessage: (String) -> Unit = {}
    ) {
        val baseSlug = stream.title
            .replace(Regex("""[\\/:*?"<>|\x00-\x1f]"""), "_")
            .trim('_')
            .take(48)
            .ifBlank { "mimir_video_${System.currentTimeMillis() / 1000}" }
        val effectiveReferer = stream.referer ?: referer
        val effectiveOrigin = stream.origin ?: effectiveReferer?.let { ref ->
            runCatching {
                val u = ref.toUri()
                if (!u.scheme.isNullOrBlank() && !u.authority.isNullOrBlank()) "${u.scheme}://${u.authority}" else null
            }.getOrNull()
        }
        if (stream.isHls) {
            downloadHlsStream(
                context = context,
                playlistUrl = stream.url,
                suggestedBaseName = baseSlug,
                cookieManager = cookieManager,
                userAgent = userAgent,
                referer = effectiveReferer,
                origin = effectiveOrigin,
                estimatedTotalBytes = stream.sizeBytes,
                onStatusMessage = onStatusMessage
            )
        } else if (!stream.pairedAudioUrl.isNullOrBlank()) {
            val fileName = if (baseSlug.endsWith(".mp4", ignoreCase = true)) baseSlug else "$baseSlug.mp4"
            downloadAndMuxMp4(
                context = context,
                videoUrl = stream.url,
                audioUrl = stream.pairedAudioUrl,
                fileName = fileName,
                cookieManager = cookieManager,
                userAgent = userAgent,
                referer = effectiveReferer,
                origin = effectiveOrigin,
                estimatedTotalBytes = stream.sizeBytes,
                onStatusMessage = onStatusMessage
            )
        } else {
            val ext = mimeToExtension(stream.mimeType) ?: "mp4"
            val fileName = if (baseSlug.endsWith(".$ext", ignoreCase = true)) baseSlug else "$baseSlug.$ext"
            downloadDirectUrl(
                context = context,
                url = stream.url,
                suggestedName = fileName,
                cookieManager = cookieManager,
                userAgent = userAgent,
                referer = effectiveReferer,
                origin = effectiveOrigin,
                mimeHint = stream.mimeType,
                onStatusMessage = onStatusMessage
            )
        }
    }

    private fun applyStreamHeaders(
        builder: Request.Builder,
        cookies: String?,
        userAgent: String?,
        referer: String?,
        origin: String?
    ): Request.Builder {
        if (!cookies.isNullOrBlank()) builder.header("Cookie", cookies)
        if (!userAgent.isNullOrBlank()) builder.header("User-Agent", userAgent)
        if (!referer.isNullOrBlank()) builder.header("Referer", referer)
        if (!origin.isNullOrBlank()) builder.header("Origin", origin)
        return builder
    }

    /**
     * Probes real video metadata (byte size, resolution, duration, HLS quality variants, DRM status)
     * using lightweight HEAD / Range requests and HLS playlist inspection.
     */
    suspend fun probeVideoMetadata(
        stream: DetectedVideoStream,
        cookieManager: CookieManager = CookieManager.getInstance(),
        userAgent: String? = null,
        fallbackReferer: String? = null
    ): DetectedVideoStream = withContext(Dispatchers.IO) {
        val effectiveReferer = stream.referer ?: fallbackReferer
        val effectiveOrigin = stream.origin ?: effectiveReferer?.let { ref ->
            runCatching {
                val u = ref.toUri()
                if (!u.scheme.isNullOrBlank() && !u.authority.isNullOrBlank()) "${u.scheme}://${u.authority}" else null
            }.getOrNull()
        }
        val cookies = runCatching { cookieManager.getCookie(stream.url) }.getOrNull()

        if (stream.isHls) {
            return@withContext runCatching {
                val body = fetchTextWithClient(probeClient, stream.url, cookies, userAgent, effectiveReferer, effectiveOrigin)
                val lines = body.lines().map { it.trim() }
                val keyLine = lines.firstOrNull { it.startsWith("#EXT-X-KEY:") }
                if (keyLine != null && !keyLine.contains("METHOD=NONE", ignoreCase = true)) {
                    return@withContext stream.copy(
                        isMetadataProbed = true,
                        drmReason = "Encrypted / DRM stream"
                    )
                }

                val masterVariants = VideoStreamHelper.parseMasterVariants(stream.url, body)
                if (masterVariants.isNotEmpty()) {
                    val best = masterVariants.first()
                    val bestCookies = runCatching { cookieManager.getCookie(best.url) }.getOrNull() ?: cookies
                    val mediaBody = runCatching {
                        fetchTextWithClient(probeClient, best.url, bestCookies, userAgent, effectiveReferer, effectiveOrigin)
                    }.getOrNull()
                    val mediaDetails = mediaBody?.let { VideoStreamHelper.parseMediaDetails(best.url, it) }
                    val dur = mediaDetails?.durationSeconds?.takeIf { it > 0.0 } ?: stream.durationSeconds
                    val isLive = mediaDetails != null && !mediaDetails.isVod
                    val enrichedVariants = masterVariants.map { v ->
                        val est = if (dur != null && dur > 0.0 && v.bandwidthBps > 0L && !isLive) {
                            ((v.bandwidthBps * dur) / 8.0).toLong()
                        } else {
                            null
                        }
                        v.copy(estimatedSizeBytes = est)
                    }
                    val bestEstSize = enrichedVariants.firstOrNull()?.estimatedSizeBytes
                        ?: if (mediaDetails != null && !isLive) {
                            estimateMediaPlaylistBytes(mediaDetails, cookies, userAgent, effectiveReferer, effectiveOrigin)
                        } else {
                            null
                        }
                    return@withContext stream.copy(
                        resolutionLabel = best.label,
                        sizeBytes = bestEstSize,
                        isEstimatedSize = bestEstSize != null,
                        durationSeconds = dur,
                        isLive = isLive,
                        isMetadataProbed = true,
                        variants = enrichedVariants
                    )
                }

                val mediaDetails = VideoStreamHelper.parseMediaDetails(stream.url, body)
                if (mediaDetails != null) {
                    val isLive = !mediaDetails.isVod
                    val estSize = if (!isLive) {
                        estimateMediaPlaylistBytes(mediaDetails, cookies, userAgent, effectiveReferer, effectiveOrigin)
                    } else {
                        null
                    }
                    return@withContext stream.copy(
                        resolutionLabel = stream.resolutionLabel ?: VideoStreamHelper.parseResolutionFromUrl(stream.url),
                        sizeBytes = estSize,
                        isEstimatedSize = estSize != null,
                        durationSeconds = mediaDetails.durationSeconds.takeIf { it > 0.0 } ?: stream.durationSeconds,
                        isLive = isLive,
                        isMetadataProbed = true
                    )
                }

                stream.copy(isMetadataProbed = true)
            }.getOrElse {
                stream.copy(isMetadataProbed = true)
            }
        }

        // Direct MP4 / WebM / MOV: HEAD first, then single-byte Range probe if Content-Length missing
        return@withContext runCatching {
            val headReq = applyStreamHeaders(
                Request.Builder().url(stream.url).head(),
                cookies,
                userAgent,
                effectiveReferer,
                effectiveOrigin
            ).build()
            var detectedSize: Long? = null
            var respMime: String? = null
            var maybeM3u8 = false

            probeClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val cl = resp.header("Content-Length")?.toLongOrNull()
                    if (cl != null && cl > 0L) detectedSize = cl
                    respMime = resp.header("Content-Type")?.substringBefore(';')?.trim()
                    if (respMime?.contains("mpegurl", ignoreCase = true) == true) {
                        maybeM3u8 = true
                    }
                }
            }

            if (maybeM3u8) {
                return@withContext probeVideoMetadata(
                    stream.copy(isHls = true, formatLabel = "HLS .m3u8"),
                    cookieManager,
                    userAgent,
                    fallbackReferer
                )
            }

            if (detectedSize == null) {
                val rangeReq = applyStreamHeaders(
                    Request.Builder().url(stream.url).header("Range", "bytes=0-0").get(),
                    cookies,
                    userAgent,
                    effectiveReferer,
                    effectiveOrigin
                ).build()
                probeClient.newCall(rangeReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        detectedSize = VideoStreamHelper.parseContentRangeTotalBytes(resp.header("Content-Range"))
                            ?: resp.header("Content-Length")?.toLongOrNull()?.takeIf { resp.code == 200 && it > 0L }
                    }
                }
            }

            stream.copy(
                sizeBytes = detectedSize,
                isEstimatedSize = false,
                resolutionLabel = stream.resolutionLabel ?: VideoStreamHelper.parseResolutionFromUrl(stream.url),
                isMetadataProbed = true
            )
        }.getOrElse {
            stream.copy(isMetadataProbed = true)
        }
    }

    private fun estimateMediaPlaylistBytes(
        mediaDetails: HlsMediaDetails,
        cookies: String?,
        userAgent: String?,
        referer: String?,
        origin: String?
    ): Long? {
        val sampleUrl = mediaDetails.segmentUrls.getOrNull(mediaDetails.segmentUrls.size / 2) ?: return null
        val segBytes = runCatching {
            val req = applyStreamHeaders(
                Request.Builder().url(sampleUrl).head(),
                cookies,
                userAgent,
                referer,
                origin
            ).build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } else null
            }
        }.getOrNull() ?: return null
        val count = mediaDetails.segmentUrls.size.coerceAtMost(3600)
        return segBytes * count
    }

    private fun fetchTextWithClient(
        client: OkHttpClient,
        url: String,
        cookies: String?,
        userAgent: String?,
        referer: String?,
        origin: String?
    ): String {
        val b = applyStreamHeaders(Request.Builder().url(url), cookies, userAgent, referer, origin)
        client.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string() ?: error("Empty playlist body")
        }
    }

    private fun fetchTextWithHeaders(
        url: String,
        cookies: String?,
        userAgent: String?,
        referer: String?,
        origin: String?
    ): String = fetchTextWithClient(httpClient, url, cookies, userAgent, referer, origin)

    private fun downloadHlsStream(
        context: Context,
        playlistUrl: String,
        suggestedBaseName: String,
        cookieManager: CookieManager,
        userAgent: String?,
        referer: String?,
        origin: String? = null,
        estimatedTotalBytes: Long? = null,
        existingTaskId: String? = null,
        onStatusMessage: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val task = existingTaskId?.let { id ->
            _downloadTasks.value.firstOrNull { it.id == id }
        } ?: registerDownloadTask(
            fileName = "$suggestedBaseName.ts",
            mimeType = "video/mp2t",
            totalBytes = estimatedTotalBytes
        )
        postToast(appCtx, "Starting download: ${task.fileName}")
        notifyDownloadProgress(appCtx, task)

        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            val tempFile = File(appCtx.cacheDir, "hls_${task.id}.tmp")
            val chunkFilesToClean = mutableListOf<File>()
            try {
                val cookies = runCatching { cookieManager.getCookie(playlistUrl) }.getOrNull()
                var currentUrl = playlistUrl
                var body = fetchTextWithHeaders(currentUrl, cookies, userAgent, referer, origin)
                var parsed = VideoStreamHelper.parseHlsPlaylist(currentUrl, body)

                if (parsed is HlsParseResult.MasterPlaylist) {
                    currentUrl = parsed.bestVariantUrl
                    val variantCookies = runCatching { cookieManager.getCookie(currentUrl) }.getOrNull() ?: cookies
                    body = fetchTextWithHeaders(currentUrl, variantCookies, userAgent, referer, origin)
                    parsed = VideoStreamHelper.parseHlsPlaylist(currentUrl, body)
                }

                when (parsed) {
                    is HlsParseResult.Unsupported -> error(parsed.reason)
                    is HlsParseResult.MasterPlaylist -> error("Nested master playlist unsupported")
                    is HlsParseResult.MediaPlaylist -> {
                        val isFmp4 = parsed.initSegmentUrl != null ||
                            parsed.segmentUrls.firstOrNull()?.contains(".m4s", ignoreCase = true) == true
                        val ext = if (isFmp4) "mp4" else "ts"
                        val mime = if (isFmp4) "video/mp4" else "video/mp2t"
                        val finalName = if (suggestedBaseName.endsWith(".$ext", ignoreCase = true)) {
                            suggestedBaseName
                        } else {
                            "$suggestedBaseName.$ext"
                        }
                        val allUrls = buildList {
                            parsed.initSegmentUrl?.let { add(it) }
                            addAll(parsed.segmentUrls)
                        }.take(3600)

                        val totalSegs = allUrls.size
                        updateDownloadTask(task.id) {
                            it.copy(
                                fileName = finalName,
                                mimeType = mime,
                                segmentsTotal = totalSegs,
                                segmentsDone = 0,
                                progressFraction = 0f,
                                statusDetail = "Downloading 0 / $totalSegs segments..."
                            )
                        }?.let { notifyDownloadProgress(appCtx, it) }
                        mainHandler.post { onStatusMessage("Downloading $totalSegs video segments...") }

                        val totalBytesRead = AtomicLong(0L)
                        val completedSegs = AtomicInteger(0)
                        val speedMeter = DownloadSpeedMeter()
                        val lastUiUpdateMs = AtomicLong(0L)
                        val lastNotifUpdateMs = AtomicLong(0L)

                        fun reportLiveProgress(force: Boolean = false) {
                            val now = System.currentTimeMillis()
                            val bytesNow = totalBytesRead.get()
                            val segsNow = completedSegs.get()
                            val speedBps = speedMeter.sample(bytesNow)
                            if (force || now - lastUiUpdateMs.get() >= 350L) {
                                lastUiUpdateMs.set(now)
                                val frac = (segsNow.toFloat() / totalSegs.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val sizeStr = VideoStreamHelper.formatFileSize(bytesNow) ?: "$bytesNow B"
                                val speedStr = formatSpeed(speedBps)
                                val detail = buildString {
                                    append("Seg $segsNow/$totalSegs · $sizeStr")
                                    if (speedStr.isNotEmpty()) append(" · $speedStr")
                                }
                                val latest = updateDownloadTask(task.id) {
                                    it.copy(
                                        bytesDownloaded = bytesNow,
                                        speedBytesPerSec = speedBps,
                                        segmentsDone = segsNow,
                                        progressFraction = frac,
                                        statusDetail = detail
                                    )
                                }
                                if (latest != null && (force || now - lastNotifUpdateMs.get() >= 650L)) {
                                    lastNotifUpdateMs.set(now)
                                    notifyDownloadProgress(appCtx, latest)
                                }
                            }
                        }

                        tempFile.outputStream().use { out ->
                            val batches = allUrls.withIndex().chunked(4)
                            for (batch in batches) {
                                val tempSegs = coroutineScope {
                                    batch.map { indexed ->
                                        async(Dispatchers.IO) {
                                            val segFile = File(appCtx.cacheDir, "seg_${task.id}_${indexed.index}.tmp")
                                            synchronized(chunkFilesToClean) { chunkFilesToClean += segFile }
                                            val segCookies = runCatching { cookieManager.getCookie(indexed.value) }.getOrNull() ?: cookies
                                            var downloaded = false
                                            var lastErr: Throwable? = null
                                            for (attempt in 0..1) {
                                                var writtenThisAttempt = 0L
                                                try {
                                                    val reqBuilder = applyStreamHeaders(
                                                        Request.Builder().url(indexed.value),
                                                        segCookies,
                                                        userAgent,
                                                        referer,
                                                        origin
                                                    )
                                                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                                        if (!resp.isSuccessful) error("Segment HTTP ${resp.code}")
                                                        val stream = resp.body?.byteStream() ?: error("Empty video segment")
                                                        segFile.outputStream().use { segOut ->
                                                            val buf = ByteArray(32 * 1024)
                                                            while (true) {
                                                                val read = stream.read(buf)
                                                                if (read <= 0) break
                                                                segOut.write(buf, 0, read)
                                                                writtenThisAttempt += read
                                                                totalBytesRead.addAndGet(read.toLong())
                                                                reportLiveProgress(false)
                                                            }
                                                        }
                                                    }
                                                    downloaded = true
                                                    break
                                                } catch (t: Throwable) {
                                                    if (t is CancellationException) throw t
                                                    if (writtenThisAttempt > 0L) {
                                                        totalBytesRead.addAndGet(-writtenThisAttempt)
                                                    }
                                                    lastErr = t
                                                }
                                            }
                                            if (!downloaded) {
                                                throw (lastErr ?: IllegalStateException("Segment download failed"))
                                            }
                                            completedSegs.incrementAndGet()
                                            reportLiveProgress(true)
                                            segFile
                                        }
                                    }.awaitAll()
                                }
                                for (segFile in tempSegs) {
                                    segFile.inputStream().use { src -> src.copyTo(out) }
                                    runCatching { segFile.delete() }
                                }
                            }
                        }

                        val finalBytes = tempFile.length().coerceAtLeast(totalBytesRead.get())
                        updateDownloadTask(task.id) {
                            it.copy(
                                status = DownloadStatus.SAVING,
                                bytesDownloaded = finalBytes,
                                totalBytes = finalBytes,
                                progressFraction = 1f,
                                speedBytesPerSec = 0L,
                                statusDetail = "Saving to Downloads..."
                            )
                        }?.let { notifyDownloadProgress(appCtx, it) }

                        val info = tempFile.inputStream().use { input ->
                            saveInputStreamToDownloads(
                                context = appCtx,
                                fileName = finalName,
                                mimeType = mime,
                                input = input,
                                knownSizeBytes = finalBytes
                            ).getOrThrow()
                        }

                        updateDownloadTask(task.id) {
                            it.copy(
                                status = DownloadStatus.COMPLETED,
                                fileName = info.fileName,
                                mimeType = info.mimeType,
                                bytesDownloaded = info.sizeBytes.coerceAtLeast(finalBytes),
                                totalBytes = info.sizeBytes.coerceAtLeast(finalBytes),
                                progressFraction = 1f,
                                speedBytesPerSec = 0L,
                                savedUri = info.uri,
                                statusDetail = "Saved · ${VideoStreamHelper.formatFileSize(info.sizeBytes.coerceAtLeast(finalBytes)) ?: ""}"
                            )
                        }
                        notifyDownloadCompleted(appCtx, info, task.notifId)
                        postToast(appCtx, "Saved video ${info.fileName} to Downloads")
                        mainHandler.post { onStatusMessage("Saved video ${info.fileName}") }
                    }
                }
            } catch (c: CancellationException) {
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L, statusDetail = "Cancelled")
                }
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(task.notifId)
            } catch (t: Throwable) {
                val msg = t.message ?: "Live stream download failed"
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.FAILED, speedBytesPerSec = 0L, statusDetail = "Failed: $msg")
                }
                notifyDownloadFailed(appCtx, task.fileName, msg, task.notifId)
                postToast(appCtx, "Video download failed: $msg")
                mainHandler.post { onStatusMessage("Video download failed: $msg") }
            } finally {
                activeJobs.remove(task.id)
                runCatching { tempFile.delete() }
                synchronized(chunkFilesToClean) {
                    chunkFilesToClean.forEach { f -> runCatching { f.delete() } }
                }
            }
        }
        activeJobs[task.id] = launchedJob
    }

    fun saveTextResponseToDownloads(
        context: Context,
        aiName: String,
        content: String,
        extension: String = "md"
    ) {
        val appCtx = context.applicationContext
        val slug = aiName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "ai" }
        val fileName = "mimir_${slug}_${System.currentTimeMillis() / 1000}.$extension"
        val mime = when (extension.lowercase()) {
            "json" -> "application/json"
            "csv" -> "text/csv"
            "md" -> "text/markdown"
            else -> "text/plain"
        }
        scope.launch {
            saveInputStreamToDownloads(
                context = appCtx,
                fileName = fileName,
                mimeType = mime,
                input = ByteArrayInputStream(content.toByteArray(Charsets.UTF_8))
            ).onSuccess { info ->
                notifyDownloadCompleted(appCtx, info)
                postToast(appCtx, "Saved ${info.fileName} to Downloads")
            }.onFailure { err ->
                postToast(appCtx, "Save failed: ${err.message ?: "Error"}")
            }
        }
    }

    fun openDownloadsFolder(context: Context) {
        runCatching {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            postToast(context, "Open your device Files -> Downloads folder to view saved files")
        }
    }

    private fun downloadViaOkHttp(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
        cookies: String?,
        userAgent: String?,
        referer: String?,
        origin: String? = null,
        cookieManager: CookieManager = CookieManager.getInstance(),
        onStatusMessage: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val task = registerDownloadTask(fileName = fileName, mimeType = mimeType)
        postToast(appCtx, "Downloading $fileName...")
        notifyDownloadProgress(appCtx, task)

        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            var redirectedToHls = false
            try {
                val reqBuilder = applyStreamHeaders(
                    Request.Builder().url(url),
                    cookies,
                    userAgent,
                    referer,
                    origin
                )

                val savedInfo: SavedDownloadInfo? = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}")
                    }
                    val respDisp = resp.header("Content-Disposition")
                    val respMime = resp.header("Content-Type")?.substringBefore(';')?.trim()
                        ?: mimeType
                    val isPlaylistContentType = respMime.contains("mpegurl", ignoreCase = true)
                    val isTextLike = isPlaylistContentType ||
                        respMime.startsWith("text/", ignoreCase = true) ||
                        url.substringBefore('?').endsWith(".txt", ignoreCase = true)
                    val body = resp.body ?: error("Empty download body")
                    val totalLen = body.contentLength().takeIf { it > 0L }

                    if (isTextLike) {
                        if ((totalLen != null && totalLen <= 524_288L) || isPlaylistContentType) {
                            val rawText = body.string()
                            if (rawText.trimStart().startsWith("#EXTM3U")) {
                                redirectedToHls = true
                                val baseName = fileName.substringBeforeLast('.')
                                downloadHlsStream(
                                    context = appCtx,
                                    playlistUrl = url,
                                    suggestedBaseName = baseName,
                                    cookieManager = cookieManager,
                                    userAgent = userAgent,
                                    referer = referer,
                                    origin = origin,
                                    existingTaskId = task.id,
                                    onStatusMessage = onStatusMessage
                                )
                                return@use null
                            } else {
                                val finalName = if (!respDisp.isNullOrBlank()) {
                                    resolveDownloadFileName(url, respDisp, respMime)
                                } else {
                                    resolveDownloadFileName(url, "attachment; filename=\"$fileName\"", respMime)
                                }
                                val bytes = rawText.toByteArray(Charsets.UTF_8)
                                return@use saveInputStreamToDownloads(
                                    context = appCtx,
                                    fileName = finalName,
                                    mimeType = respMime.ifBlank { "application/octet-stream" },
                                    input = ByteArrayInputStream(bytes),
                                    knownSizeBytes = bytes.size.toLong()
                                ).getOrThrow()
                            }
                        }
                    }

                    val finalName = if (!respDisp.isNullOrBlank()) {
                        resolveDownloadFileName(url, respDisp, respMime)
                    } else {
                        resolveDownloadFileName(url, "attachment; filename=\"$fileName\"", respMime)
                    }
                    updateDownloadTask(task.id) {
                        it.copy(
                            fileName = finalName,
                            mimeType = respMime.ifBlank { "application/octet-stream" },
                            totalBytes = totalLen,
                            progressFraction = if (totalLen != null) 0f else null
                        )
                    }

                    val speedMeter = DownloadSpeedMeter()
                    var lastUiAt = 0L
                    var lastNotifAt = 0L
                    saveInputStreamToDownloads(
                        context = appCtx,
                        fileName = finalName,
                        mimeType = respMime.ifBlank { "application/octet-stream" },
                        input = body.byteStream(),
                        knownSizeBytes = totalLen ?: 0L,
                        onProgress = { copiedBytes ->
                            val now = System.currentTimeMillis()
                            val speedBps = speedMeter.sample(copiedBytes)
                            if (now - lastUiAt >= 300L) {
                                lastUiAt = now
                                val frac = totalLen?.let { (copiedBytes.toFloat() / it).coerceIn(0f, 1f) }
                                val sizeStr = buildString {
                                    append(VideoStreamHelper.formatFileSize(copiedBytes) ?: "$copiedBytes B")
                                    if (totalLen != null) {
                                        append(" / ")
                                        append(VideoStreamHelper.formatFileSize(totalLen) ?: "$totalLen B")
                                    }
                                }
                                val spdStr = formatSpeed(speedBps)
                                val detail = if (spdStr.isNotEmpty()) "$sizeStr · $spdStr" else sizeStr
                                val latest = updateDownloadTask(task.id) {
                                    it.copy(
                                        bytesDownloaded = copiedBytes,
                                        totalBytes = totalLen,
                                        progressFraction = frac,
                                        speedBytesPerSec = speedBps,
                                        statusDetail = detail
                                    )
                                }
                                if (latest != null && now - lastNotifAt >= 650L) {
                                    lastNotifAt = now
                                    notifyDownloadProgress(appCtx, latest)
                                }
                            }
                        }
                    ).getOrThrow()
                }

                if (redirectedToHls || savedInfo == null) return@launch
                val finalBytes = savedInfo.sizeBytes
                updateDownloadTask(task.id) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        fileName = savedInfo.fileName,
                        mimeType = savedInfo.mimeType,
                        bytesDownloaded = finalBytes,
                        totalBytes = finalBytes,
                        progressFraction = 1f,
                        speedBytesPerSec = 0L,
                        savedUri = savedInfo.uri,
                        statusDetail = "Saved · ${VideoStreamHelper.formatFileSize(finalBytes) ?: ""}"
                    )
                }
                notifyDownloadCompleted(appCtx, savedInfo, task.notifId)
                postToast(appCtx, "Downloaded ${savedInfo.fileName} to Downloads")
                mainHandler.post { onStatusMessage("Downloaded ${savedInfo.fileName}") }
            } catch (c: CancellationException) {
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L, statusDetail = "Cancelled")
                }
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(task.notifId)
            } catch (t: Throwable) {
                val msg = t.message ?: "Network error"
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.FAILED, speedBytesPerSec = 0L, statusDetail = "Failed: $msg")
                }
                notifyDownloadFailed(appCtx, task.fileName, msg, task.notifId)
                postToast(appCtx, "Download failed: $msg")
                mainHandler.post { onStatusMessage("Download failed: $msg") }
            } finally {
                if (!redirectedToHls) {
                    activeJobs.remove(task.id)
                }
            }
        }
        activeJobs[task.id] = launchedJob
    }

    private fun downloadAndMuxMp4(
        context: Context,
        videoUrl: String,
        audioUrl: String,
        fileName: String,
        cookieManager: CookieManager,
        userAgent: String?,
        referer: String?,
        origin: String?,
        estimatedTotalBytes: Long?,
        onStatusMessage: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val task = registerDownloadTask(
            fileName = fileName,
            mimeType = "video/mp4",
            totalBytes = estimatedTotalBytes
        )
        postToast(appCtx, "Downloading video + audio: $fileName")
        notifyDownloadProgress(appCtx, task)

        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            val vidTemp = File(appCtx.cacheDir, "mux_vid_${task.id}.mp4")
            val audTemp = File(appCtx.cacheDir, "mux_aud_${task.id}.mp4")
            val outTemp = File(appCtx.cacheDir, "mux_out_${task.id}.mp4")
            try {
                val speedMeter = DownloadSpeedMeter()
                val totalCopied = AtomicLong(0L)
                val lastUiAt = AtomicLong(0L)
                val lastNotifAt = AtomicLong(0L)

                fun downloadTrackToFile(
                    trackUrl: String,
                    dest: File,
                    phaseLabel: String,
                    expectedCombinedBytes: Long?
                ) {
                    val cookies = runCatching { cookieManager.getCookie(trackUrl) }.getOrNull()
                    val req = applyStreamHeaders(
                        Request.Builder().url(trackUrl),
                        cookies,
                        userAgent,
                        referer,
                        origin
                    ).build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val body = resp.body ?: error("Empty $phaseLabel body")
                        val stream = body.byteStream()
                        dest.outputStream().use { out ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val read = stream.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                val bytesNow = totalCopied.addAndGet(read.toLong())
                                val now = System.currentTimeMillis()
                                val speedBps = speedMeter.sample(bytesNow)
                                if (now - lastUiAt.get() >= 300L) {
                                    lastUiAt.set(now)
                                    val frac = expectedCombinedBytes?.takeIf { it > 0L }?.let {
                                        (bytesNow.toFloat() / it).coerceIn(0f, 0.96f)
                                    }
                                    val sizeStr = VideoStreamHelper.formatFileSize(bytesNow) ?: "$bytesNow B"
                                    val spdStr = formatSpeed(speedBps)
                                    val detail = buildString {
                                        append("$phaseLabel · $sizeStr")
                                        if (spdStr.isNotEmpty()) append(" · $spdStr")
                                    }
                                    val latest = updateDownloadTask(task.id) {
                                        it.copy(
                                            bytesDownloaded = bytesNow,
                                            totalBytes = expectedCombinedBytes,
                                            progressFraction = frac,
                                            speedBytesPerSec = speedBps,
                                            statusDetail = detail
                                        )
                                    }
                                    if (latest != null && now - lastNotifAt.get() >= 650L) {
                                        lastNotifAt.set(now)
                                        notifyDownloadProgress(appCtx, latest)
                                    }
                                }
                            }
                        }
                    }
                }

                downloadTrackToFile(videoUrl, vidTemp, "Video", estimatedTotalBytes)
                downloadTrackToFile(audioUrl, audTemp, "Audio", vidTemp.length())

                updateDownloadTask(task.id) {
                    it.copy(
                        status = DownloadStatus.SAVING,
                        speedBytesPerSec = 0L,
                        progressFraction = 0.98f,
                        statusDetail = "Combining audio + video..."
                    )
                }?.let { notifyDownloadProgress(appCtx, it) }

                val muxedOk = runCatching {
                    muxMp4Tracks(vidTemp, audTemp, outTemp)
                }.getOrDefault(false)
                val readyFile = if (muxedOk && outTemp.length() > 0L) outTemp else vidTemp
                val finalBytes = readyFile.length()

                val info = readyFile.inputStream().use { input ->
                    saveInputStreamToDownloads(
                        context = appCtx,
                        fileName = fileName,
                        mimeType = "video/mp4",
                        input = input,
                        knownSizeBytes = finalBytes
                    ).getOrThrow()
                }

                updateDownloadTask(task.id) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        fileName = info.fileName,
                        mimeType = info.mimeType,
                        bytesDownloaded = info.sizeBytes.coerceAtLeast(finalBytes),
                        totalBytes = info.sizeBytes.coerceAtLeast(finalBytes),
                        progressFraction = 1f,
                        speedBytesPerSec = 0L,
                        savedUri = info.uri,
                        statusDetail = buildString {
                            append(if (muxedOk) "Saved with audio · " else "Saved video · ")
                            append(VideoStreamHelper.formatFileSize(info.sizeBytes.coerceAtLeast(finalBytes)) ?: "")
                        }
                    )
                }
                notifyDownloadCompleted(appCtx, info, task.notifId)
                postToast(
                    appCtx,
                    if (muxedOk) "Saved ${info.fileName} with audio to Downloads" else "Saved ${info.fileName} to Downloads"
                )
                mainHandler.post { onStatusMessage("Saved ${info.fileName}") }
            } catch (c: CancellationException) {
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L, statusDetail = "Cancelled")
                }
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(task.notifId)
            } catch (t: Throwable) {
                val msg = t.message ?: "Video/audio download failed"
                updateDownloadTask(task.id) {
                    it.copy(status = DownloadStatus.FAILED, speedBytesPerSec = 0L, statusDetail = "Failed: $msg")
                }
                notifyDownloadFailed(appCtx, task.fileName, msg, task.notifId)
                postToast(appCtx, "Download failed: $msg")
                mainHandler.post { onStatusMessage("Download failed: $msg") }
            } finally {
                activeJobs.remove(task.id)
                runCatching { vidTemp.delete() }
                runCatching { audTemp.delete() }
                runCatching { outTemp.delete() }
            }
        }
        activeJobs[task.id] = launchedJob
    }

    private fun muxMp4Tracks(videoFile: File, audioFile: File, outFile: File): Boolean {
        val vidExtractor = MediaExtractor()
        val audExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            vidExtractor.setDataSource(videoFile.absolutePath)
            audExtractor.setDataSource(audioFile.absolutePath)

            var vidSrcTrack = -1
            for (i in 0 until vidExtractor.trackCount) {
                val fmt = vidExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    vidSrcTrack = i
                    break
                }
            }
            var audSrcTrack = -1
            for (i in 0 until audExtractor.trackCount) {
                val fmt = audExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audSrcTrack = i
                    break
                }
            }
            if (vidSrcTrack < 0 || audSrcTrack < 0) return false

            vidExtractor.selectTrack(vidSrcTrack)
            audExtractor.selectTrack(audSrcTrack)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxVidTrack = muxer.addTrack(vidExtractor.getTrackFormat(vidSrcTrack))
            val muxAudTrack = muxer.addTrack(audExtractor.getTrackFormat(audSrcTrack))
            muxer.start()

            val buf = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            fun copyTrack(extractor: MediaExtractor, muxTrackIdx: Int) {
                while (true) {
                    buf.clear()
                    val sampleSize = extractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                    @SuppressLint("WrongConstant")
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(muxTrackIdx, buf, info)
                    extractor.advance()
                }
            }

            copyTrack(vidExtractor, muxVidTrack)
            copyTrack(audExtractor, muxAudTrack)
            true
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { vidExtractor.release() }
            runCatching { audExtractor.release() }
        }
    }

    private fun copyStreamWithProgress(
        input: InputStream,
        output: OutputStream,
        onProgress: ((Long) -> Unit)?
    ): Long {
        val buf = ByteArray(32 * 1024)
        var copied = 0L
        input.use { src ->
            while (true) {
                val read = src.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
                copied += read
                onProgress?.invoke(copied)
            }
        }
        return copied
    }

    private fun saveInputStreamToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        input: InputStream,
        knownSizeBytes: Long = 0L,
        onProgress: ((Long) -> Unit)? = null
    ): Result<SavedDownloadInfo> = runCatching {
        val cleanMime = mimeType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, cleanMime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore could not create entry in Downloads")
            try {
                val copied = resolver.openOutputStream(itemUri)?.use { out ->
                    copyStreamWithProgress(input, out, onProgress)
                } ?: error("Unable to open Downloads output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                SavedDownloadInfo(
                    fileName = fileName,
                    mimeType = cleanMime,
                    uri = itemUri,
                    sizeBytes = copied.coerceAtLeast(knownSizeBytes)
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dir.mkdirs()
            val target = uniqueLegacyFile(dir, fileName)
            val copied = target.outputStream().use { out ->
                copyStreamWithProgress(input, out, onProgress)
            }
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
            }.getOrNull()
            SavedDownloadInfo(
                fileName = target.name,
                mimeType = cleanMime,
                uri = uri,
                sizeBytes = copied.coerceAtLeast(knownSizeBytes)
            )
        }
    }

    private fun uniqueLegacyFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists() && idx < 500) {
            val suffix = if (ext.isNotEmpty() && ext != fileName) "${base}_$idx.$ext" else "${fileName}_$idx"
            candidate = File(dir, suffix)
            idx++
        }
        return candidate
    }

    private fun ensureDownloadChannel(context: Context): NotificationManager? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return null
        val channel = NotificationChannel(
            DOWNLOAD_CHANNEL_ID,
            context.getString(R.string.download_notification_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.download_notification_channel_desc)
        }
        nm.createNotificationChannel(channel)
        return nm
    }

    @SuppressLint("MissingPermission")
    private fun notifyDownloadProgress(context: Context, task: DownloadTaskProgress) {
        val nm = ensureDownloadChannel(context) ?: return
        val pct = task.progressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) } ?: 0
        val indeterminate = task.progressFraction == null || task.status == DownloadStatus.SAVING
        val notification = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.fileName)
            .setContentText(task.statusDetail)
            .setProgress(100, pct, indeterminate)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        nm.notify(task.notifId, notification)
    }

    @SuppressLint("MissingPermission")
    private fun notifyDownloadFailed(context: Context, fileName: String, errorMsg: String, notifId: Int) {
        val nm = ensureDownloadChannel(context) ?: return
        val notification = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed: $fileName")
            .setContentText(errorMsg)
            .setAutoCancel(true)
            .build()
        nm.notify(notifId, notification)
    }

    @SuppressLint("MissingPermission")
    private fun notifyDownloadCompleted(
        context: Context,
        info: SavedDownloadInfo,
        notifId: Int = notificationIdSeq.incrementAndGet()
    ) {
        val nm = ensureDownloadChannel(context) ?: return

        val tapIntent = if (info.uri != null) {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(info.uri, info.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sizeLabel = VideoStreamHelper.formatFileSize(info.sizeBytes)
        val notification = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Downloaded ${info.fileName}")
            .setContentText(if (sizeLabel != null) "Saved ($sizeLabel) to Downloads" else "Saved to Downloads folder")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(notifId, notification)
    }

    private fun postToast(context: Context, message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
