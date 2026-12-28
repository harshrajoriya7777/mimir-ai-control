package dev.mimir.control.network

import androidx.core.net.toUri
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.util.Locale

data class HlsVariantOption(
    val label: String,
    val width: Int?,
    val height: Int?,
    val bandwidthBps: Long,
    val url: String,
    val estimatedSizeBytes: Long? = null
)

data class MetaEfgInfo(
    val assetId: String?,
    val isAudioOnly: Boolean,
    val durationSeconds: Double?,
    val bitrateBps: Long?,
    val qualityLabel: String?
)

data class DetectedVideoStream(
    val url: String,
    val title: String,
    val formatLabel: String,
    val sourceLabel: String,
    val isHls: Boolean,
    val mimeType: String,
    val referer: String? = null,
    val origin: String? = null,
    val isPreview: Boolean = false,
    val resolutionLabel: String? = null,
    val sizeBytes: Long? = null,
    val isEstimatedSize: Boolean = false,
    val durationSeconds: Double? = null,
    val isLive: Boolean = false,
    val isMetadataProbed: Boolean = false,
    val drmReason: String? = null,
    val variants: List<HlsVariantOption> = emptyList(),
    val pairedAudioUrl: String? = null,
    val assetGroupId: String? = null,
    val bitrateBps: Long? = null
)

data class HlsMediaDetails(
    val segmentUrls: List<String>,
    val initSegmentUrl: String?,
    val durationSeconds: Double,
    val isVod: Boolean
)

sealed class HlsParseResult {
    data class MasterPlaylist(val bestVariantUrl: String, val variantCount: Int) : HlsParseResult()
    data class MediaPlaylist(val segmentUrls: List<String>, val initSegmentUrl: String?) : HlsParseResult()
    data class Unsupported(val reason: String) : HlsParseResult()
}

/**
 * Pure URL & HLS playlist helper for live in-browser video detection and downloading.
 */
object VideoStreamHelper {

    private val videoExtensions = listOf(".mp4", ".m4v", ".webm", ".mov", ".mkv", ".3gp", ".m3u8", ".m3u")
    private val ignoredExtensions = listOf(
        ".ts", ".m4s", ".vtt", ".srt", ".js", ".css", ".png", ".jpg", ".jpeg", ".webp",
        ".gif", ".svg", ".ico", ".woff", ".woff2", ".json", ".xml"
    )
    private val maskedHlsPathPatterns = listOf(
        "/master.txt",
        "/index.txt",
        "/playlist.txt",
        "/manifest.txt",
        "master.m3u8",
        "index-v1"
    )

    const val DOM_VIDEO_SCAN_JS = """
        (function() {
          var found = [];
          var seen = {};
          function pushItem(u, label, docTitle, w, h, dur) {
            if (!u || typeof u !== 'string') return;
            var clean = u.trim();
            if (!clean || clean.indexOf('blob:') === 0) return;
            if (clean.indexOf('http://') !== 0 && clean.indexOf('https://') !== 0) return;
            if (seen[clean]) return;
            seen[clean] = true;
            var item = { url: clean, label: label || docTitle || 'Page video' };
            if (w && h && w > 0 && h > 0) {
              item.width = Math.round(w);
              item.height = Math.round(h);
            }
            if (dur && isFinite(dur) && dur > 0) {
              item.duration = Math.round(dur * 10) / 10;
            }
            found.push(item);
          }
          function scanDoc(doc) {
            if (!doc) return;
            var docTitle = doc.title || document.title || 'Page video';
            var videos = doc.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
              var v = videos[i];
              var vw = v.videoWidth || 0;
              var vh = v.videoHeight || 0;
              var vdur = (typeof v.duration === 'number') ? v.duration : 0;
              if (v.currentSrc) pushItem(v.currentSrc, 'Playing video #' + (i + 1), docTitle, vw, vh, vdur);
              if (v.src) pushItem(v.src, 'Video element #' + (i + 1), docTitle, vw, vh, vdur);
              var sources = v.querySelectorAll('source');
              for (var j = 0; j < sources.length; j++) {
                if (sources[j].src) pushItem(sources[j].src, 'Video source', docTitle, vw, vh, vdur);
              }
            }
            var metas = doc.querySelectorAll('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[name="twitter:player:stream"]');
            for (var k = 0; k < metas.length; k++) {
              pushItem(metas[k].getAttribute('content'), 'Meta video', docTitle);
            }
            var links = doc.querySelectorAll('a[href]');
            for (var m = 0; m < links.length; m++) {
              var href = links[m].href || '';
              if (/\.(mp4|webm|mov|m3u8)(\?|#|$)/i.test(href)) {
                pushItem(href, (links[m].innerText || '').trim() || 'Video link', docTitle);
              }
            }
            var frames = doc.querySelectorAll('iframe');
            for (var f = 0; f < frames.length; f++) {
              try {
                if (frames[f].contentDocument) scanDoc(frames[f].contentDocument);
              } catch (e) {}
            }
          }
          scanDoc(document);
          try {
            if (window.performance && performance.getEntriesByType) {
              var res = performance.getEntriesByType('resource');
              for (var r = 0; r < res.length; r++) {
                var ru = res[r].name || '';
                if (/\.(mp4|m4v|webm|mov|m3u8)(\?|#|$)/i.test(ru) || /mime=video/i.test(ru)) {
                  pushItem(ru, document.title || 'Media stream', document.title);
                }
              }
            }
          } catch (e) {}
          try {
            var scripts = document.querySelectorAll('script[type="application/json"],script:not([src])');
            for (var s = 0; s < scripts.length; s++) {
              var txt = scripts[s].textContent || '';
              if (txt.indexOf('video_url') !== -1 || txt.indexOf('video_versions') !== -1 || txt.indexOf('.mp4') !== -1) {
                var rx = /"(?:video_url|url)"\s*:\s*"(https?:[^"]+?\.(?:mp4|m3u8)[^"]*)"/gi;
                var m;
                var capCount = 0;
                while ((m = rx.exec(txt)) !== null && capCount < 12) {
                  var unescaped = m[1].replace(/\\\//g, '/').replace(/\\u0026/gi, '&');
                  if (!/\.js|\.css|audio/i.test(unescaped)) {
                    pushItem(unescaped, document.title || 'Embedded MP4', document.title);
                    capCount++;
                  }
                }
              }
            }
          } catch (e) {}
          if (window.MimirVideoBridge && window.MimirVideoBridge.onDomVideosJson) {
            window.MimirVideoBridge.onDomVideosJson(JSON.stringify(found));
          }
        })();
    """

    /**
     * Removes CDN chunk range parameters (e.g. Meta/Instagram `bytestart`/`byteend`)
     * so downloading saves the complete MP4 file instead of a partial segment.
     */
    fun normalizeStreamUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.contains("bytestart=", ignoreCase = true) &&
            !trimmed.contains("byteend=", ignoreCase = true)
        ) {
            return trimmed
        }
        val base = trimmed.substringBefore('?')
        val query = trimmed.substringAfter('?', "")
        if (query.isEmpty()) return trimmed
        val kept = query.split('&').filter { param ->
            val key = param.substringBefore('=').lowercase()
            key != "bytestart" && key != "byteend"
        }
        return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
    }

    /**
     * Decodes Meta/Instagram CDN `efg` base64 JSON query metadata to distinguish audio-only DASH tracks,
     * bitrate/HD tiers, asset ID (for pairing video + audio muxing), and video duration.
     */
    fun parseMetaEfg(rawUrl: String): MetaEfgInfo? {
        val query = rawUrl.substringAfter('?', "")
        if (query.isEmpty()) return null
        val rawEfg = query.split('&')
            .firstOrNull { it.startsWith("efg=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
            ?: return null

        val decodedJson = runCatching {
            val unescaped = URLDecoder.decode(rawEfg, "UTF-8")
            val normalizedB64 = unescaped.replace('-', '+').replace('_', '/')
            val pad = (4 - (normalizedB64.length % 4)) % 4
            val bytes = Base64.getDecoder().decode(normalizedB64 + "=".repeat(pad))
            String(bytes, Charsets.UTF_8)
        }.getOrNull() ?: return null

        if (!decodedJson.trimStart().startsWith("{")) return null
        val encodeTag = Regex(""""v?encode_tag"\s*:\s*"([^"]+)"""")
            .find(decodedJson)?.groupValues?.getOrNull(1).orEmpty()
        val assetId = Regex(""""(?:xpv_asset_id|video_id)"\s*:\s*"?(\d+)"?""")
            .find(decodedJson)?.groupValues?.getOrNull(1)
        val durationSec = Regex(""""duration_s"\s*:\s*([0-9]+(?:\.[0-9]+)?)""")
            .find(decodedJson)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val bitrate = Regex(""""bitrate"\s*:\s*(\d+)""")
            .find(decodedJson)?.groupValues?.getOrNull(1)?.toLongOrNull()

        val tagLower = encodeTag.lowercase()
        val isAudio = tagLower.contains("_audio") ||
            tagLower.contains("heaac") ||
            tagLower.contains("dash_audio")
        val quality = when {
            isAudio -> null
            bitrate != null && bitrate >= 750_000L -> "HD"
            tagLower.contains("_1_v1") -> "HD"
            bitrate != null && bitrate > 0L -> "SD"
            else -> null
        }
        return MetaEfgInfo(
            assetId = assetId,
            isAudioOnly = isAudio,
            durationSeconds = durationSec,
            bitrateBps = bitrate,
            qualityLabel = quality
        )
    }

    /**
     * Extracts `(assetGroupId, normalizedAudioUrl)` if this URL is an Instagram/Meta audio-only DASH track
     * that can be auto-muxed onto the matching video track on save.
     */
    fun extractMetaAudioTrack(rawUrl: String): Pair<String, String>? {
        val clean = normalizeStreamUrl(rawUrl)
        val info = parseMetaEfg(clean) ?: return null
        if (!info.isAudioOnly || info.assetId.isNullOrBlank()) return null
        return info.assetId to clean
    }

    fun siteCompatibilityNotice(hostOrUrl: String): String? {
        val lower = hostOrUrl.lowercase()
        return when {
            "youtube.com" in lower || "youtu.be" in lower ->
                "YouTube uses encrypted SABR/MSE streaming and playback tokens, so standalone MP4/HLS download is blocked by YouTube in WebView."
            "instagram.com" in lower ->
                "Tap 'Continue on web' or Play on the Reel (sign in if prompted), wait 2-3 seconds, then tap Rescan. Audio and video tracks are combined automatically when detected."
            else -> null
        }
    }

    fun looksLikePlayableVideoUrl(
        rawUrl: String,
        contentTypeHint: String? = null,
        acceptHint: String? = null
    ): Boolean {
        val url = normalizeStreamUrl(rawUrl)
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        val lower = url.lowercase()
        val pathPart = lower.substringBefore('?').substringBefore('#')

        // Avoid crowding the user list with single 2-second HLS/DASH chunks, audio-only tracks, or assets
        if (ignoredExtensions.any { pathPart.endsWith(it) }) {
            return false
        }
        if (lower.contains("mime=audio") ||
            lower.contains("mime=audio%2f") ||
            lower.contains("dash_audio") ||
            lower.contains("audio_dash")
        ) {
            return false
        }
        if (lower.contains("googlevideo.com") &&
            (lower.contains("sabr=1") || lower.contains("ump=1") || lower.contains("range="))
        ) {
            return false
        }
        if (parseMetaEfg(url)?.isAudioOnly == true) {
            return false
        }

        if (videoExtensions.any { pathPart.endsWith(it) } ||
            maskedHlsPathPatterns.any { pathPart.endsWith(it) || lower.contains(it) }
        ) {
            return true
        }

        val mime = contentTypeHint?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val accept = acceptHint?.lowercase().orEmpty()
        if (mime == "application/vnd.apple.mpegurl" ||
            mime == "application/x-mpegurl" ||
            mime == "video/mp4" ||
            mime == "video/webm" ||
            mime == "video/quicktime" ||
            mime == "video/x-matroska" ||
            accept.contains("mpegurl")
        ) {
            return true
        }

        val hasVideoQueryHint = (lower.contains("mime=video%2f") ||
            lower.contains("mime=video/") ||
            lower.contains("type=video/") ||
            lower.contains(".mp4?") ||
            lower.contains(".m3u8?") ||
            lower.contains(".m3u?") ||
            lower.contains(".webm?"))
        return hasVideoQueryHint
    }

    fun isHlsPlaylistUrl(rawUrl: String, contentTypeHint: String? = null): Boolean {
        val lower = rawUrl.trim().lowercase()
        val pathPart = lower.substringBefore('?').substringBefore('#')
        val mime = contentTypeHint?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return pathPart.endsWith(".m3u8") ||
            pathPart.endsWith(".m3u") ||
            maskedHlsPathPatterns.any { pathPart.endsWith(it) || lower.contains(it) } ||
            lower.contains(".m3u8?") ||
            mime == "application/vnd.apple.mpegurl" ||
            mime == "application/x-mpegurl"
    }

    fun isPreviewClipUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        return lower.contains("_240p") ||
            lower.contains("_180p") ||
            lower.contains("/preview/") ||
            lower.contains("preview.mp4") ||
            lower.contains("_preview") ||
            lower.contains("thumb") ||
            lower.contains("teaser")
    }

    fun classifyStream(
        rawUrl: String,
        titleHint: String?,
        sourceLabel: String,
        mimeHint: String? = null,
        referer: String? = null,
        origin: String? = null,
        resolutionHint: String? = null,
        durationHint: Double? = null
    ): DetectedVideoStream {
        val cleanUrl = rawUrl.trim()
        val isHls = isHlsPlaylistUrl(cleanUrl, mimeHint)
        val preview = !isHls && isPreviewClipUrl(cleanUrl)
        val pathLower = cleanUrl.lowercase().substringBefore('?').substringBefore('#')
        val format = when {
            isHls -> "HLS .m3u8"
            pathLower.endsWith(".webm") || mimeHint?.contains("webm", ignoreCase = true) == true -> "WEBM"
            pathLower.endsWith(".mov") || mimeHint?.contains("quicktime", ignoreCase = true) == true -> "MOV"
            pathLower.endsWith(".mkv") -> "MKV"
            else -> "MP4"
        }
        val fileSegment = runCatching { cleanUrl.toUri().lastPathSegment }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && it.length <= 64 }
        val cleanTitle = titleHint?.trim()?.takeIf { it.isNotBlank() }
            ?: fileSegment
            ?: "Video stream"
        val resolvedMime = when {
            isHls -> "video/mp2t"
            format == "WEBM" -> "video/webm"
            format == "MOV" -> "video/quicktime"
            else -> mimeHint?.substringBefore(';')?.trim()?.takeIf { it.contains('/') } ?: "video/mp4"
        }
        val normalizedSource = if (preview) "Preview clip" else sourceLabel
        val efg = parseMetaEfg(cleanUrl)
        val resolvedRes = resolutionHint?.takeIf { it.isNotBlank() }
            ?: parseResolutionFromUrl(cleanUrl)
            ?: efg?.qualityLabel
        val resolvedDur = durationHint?.takeIf { it > 0.0 } ?: efg?.durationSeconds
        return DetectedVideoStream(
            url = cleanUrl,
            title = cleanTitle,
            formatLabel = format,
            sourceLabel = normalizedSource,
            isHls = isHls,
            mimeType = resolvedMime,
            referer = referer?.takeIf { it.isNotBlank() },
            origin = origin?.takeIf { it.isNotBlank() },
            isPreview = preview,
            resolutionLabel = resolvedRes,
            durationSeconds = resolvedDur,
            assetGroupId = efg?.assetId,
            bitrateBps = efg?.bitrateBps
        )
    }

    fun formatResolution(width: Int?, height: Int?): String? {
        if (height != null && height > 0) {
            return when {
                height >= 2160 -> "4K"
                height >= 1440 -> "1440p"
                height in 1070..1090 -> "1080p"
                height in 710..730 -> "720p"
                height in 470..490 -> "480p"
                height in 350..370 -> "360p"
                height in 230..250 -> "240p"
                height in 140..190 -> "${height}p"
                width != null && width > 0 -> "${width}x${height}"
                else -> "${height}p"
            }
        }
        return null
    }

    fun parseResolutionFromUrl(rawUrl: String): String? {
        val lower = rawUrl.lowercase()
        val pMatch = Regex("""(?:^|[_\-./?=])(2160|1440|1080|720|540|480|360|240|180|144)p(?:$|[_\-./?&#])""")
            .find(lower)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
        if (pMatch != null) {
            return if (pMatch >= 2160) "4K" else "${pMatch}p"
        }
        val dimMatch = Regex("""(?:^|[_\-./?=])(\d{3,4})x(\d{3,4})(?:$|[_\-./?&#])""").find(lower)
        if (dimMatch != null) {
            val w = dimMatch.groupValues[1].toIntOrNull()
            val h = dimMatch.groupValues[2].toIntOrNull()
            if (w != null && h != null && h in 120..4320) {
                return formatResolution(w, h)
            }
        }
        if (Regex("""[_\-.]fhd[_\-.]?""").containsMatchIn(lower)) return "1080p"
        if (Regex("""[_\-.]hd[_\-.]?""").containsMatchIn(lower)) return "720p"
        return null
    }

    fun formatFileSize(bytes: Long?, estimated: Boolean = false): String? {
        if (bytes == null || bytes <= 0L) return null
        val prefix = if (estimated) "~" else ""
        return when {
            bytes < 1024L -> "$prefix$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%s%.0f KB", prefix, bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%s%.1f MB", prefix, bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%s%.2f GB", prefix, bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDuration(seconds: Double?): String? {
        if (seconds == null || seconds <= 0.0 || !seconds.isFinite()) return null
        val total = seconds.toLong()
        val hrs = total / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun parseContentRangeTotalBytes(contentRangeHeader: String?): Long? {
        if (contentRangeHeader.isNullOrBlank()) return null
        return Regex("""/\s*(\d+)\s*$""").find(contentRangeHeader.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    }

    /**
     * Extracts all selectable quality variants from an HLS Master playlist, sorted highest quality first.
     */
    fun parseMasterVariants(baseUrl: String, playlistBody: String): List<HlsVariantOption> {
        val lines = playlistBody.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) return emptyList()
        val result = mutableListOf<HlsVariantOption>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val resMatch = Regex("""RESOLUTION=(\d+)x(\d+)""").find(line)
                val w = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                val h = resMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
                val nameTag = Regex("""NAME="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                var nextIdx = i + 1
                while (nextIdx < lines.size && lines[nextIdx].startsWith("#")) {
                    nextIdx++
                }
                if (nextIdx < lines.size) {
                    val vUrl = resolveRelativeUrl(baseUrl, lines[nextIdx])
                    val label = formatResolution(w, h)
                        ?: nameTag?.takeIf { it.isNotBlank() }
                        ?: parseResolutionFromUrl(vUrl)
                        ?: if (bw > 0L) "${(bw / 1000L)} kbps" else "Stream"
                    result += HlsVariantOption(
                        label = label,
                        width = w,
                        height = h,
                        bandwidthBps = bw,
                        url = vUrl
                    )
                    i = nextIdx
                }
            }
            i++
        }
        return result
            .distinctBy { it.url }
            .sortedWith(
                compareByDescending<HlsVariantOption> { it.height ?: 0 }
                    .thenByDescending { it.bandwidthBps }
            )
    }

    /**
     * Parses segment URLs, total duration (#EXTINF), and VOD vs Live status from a Media playlist.
     */
    fun parseMediaDetails(baseUrl: String, playlistBody: String): HlsMediaDetails? {
        val lines = playlistBody.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) return null
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF:") }) return null

        var initUri: String? = null
        val segments = mutableListOf<String>()
        var totalDuration = 0.0
        var isVod = false
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-ENDLIST") -> isVod = true
                line.startsWith("#EXT-X-PLAYLIST-TYPE:VOD", ignoreCase = true) -> isVod = true
                line.startsWith("#EXT-X-MAP:") -> {
                    val rawUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                    if (!rawUri.isNullOrBlank()) {
                        initUri = resolveRelativeUrl(baseUrl, rawUri)
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    val sec = line.removePrefix("#EXTINF:")
                        .substringBefore(',')
                        .trim()
                        .toDoubleOrNull()
                    if (sec != null && sec > 0.0) {
                        totalDuration += sec
                    }
                }
                !line.startsWith("#") -> {
                    segments += resolveRelativeUrl(baseUrl, line)
                }
            }
        }
        if (segments.isEmpty()) return null
        return HlsMediaDetails(
            segmentUrls = segments,
            initSegmentUrl = initUri,
            durationSeconds = totalDuration,
            isVod = isVod
        )
    }

    /**
     * Ranks full HLS / HD streams (and highest file size / bitrate) above lower quality & preview clips.
     */
    fun sortStreamsByPriority(streams: List<DetectedVideoStream>): List<DetectedVideoStream> {
        return streams.sortedWith(
            compareBy<DetectedVideoStream>(
                { it.isPreview },
                { !it.isHls },
                { it.sourceLabel == "Preview clip" },
                { -(it.sizeBytes ?: 0L) },
                { -(it.bitrateBps ?: 0L) }
            )
        )
    }

    /**
     * Parses an HLS `.m3u8` playlist (master or media) cleanly without DRM bypass.
     */
    fun parseHlsPlaylist(baseUrl: String, playlistBody: String): HlsParseResult {
        val lines = playlistBody.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) {
            return HlsParseResult.Unsupported("Response is not a valid M3U8 playlist.")
        }

        // Refuse encrypted / DRM streams honestly
        val keyLine = lines.firstOrNull { it.startsWith("#EXT-X-KEY:") }
        if (keyLine != null && !keyLine.contains("METHOD=NONE", ignoreCase = true)) {
            return HlsParseResult.Unsupported("Encrypted/DRM HLS stream cannot be downloaded.")
        }

        // Check if master playlist with #EXT-X-STREAM-INF variants
        val variants = mutableListOf<Pair<Long, String>>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                var nextUriIdx = i + 1
                while (nextUriIdx < lines.size && lines[nextUriIdx].startsWith("#")) {
                    nextUriIdx++
                }
                if (nextUriIdx < lines.size) {
                    variants += bw to resolveRelativeUrl(baseUrl, lines[nextUriIdx])
                    i = nextUriIdx
                }
            }
            i++
        }
        if (variants.isNotEmpty()) {
            val best = variants.maxBy { it.first }
            return HlsParseResult.MasterPlaylist(best.second, variants.size)
        }

        // Media playlist segments
        var initUri: String? = null
        val segments = mutableListOf<String>()
        for (line in lines) {
            if (line.startsWith("#EXT-X-MAP:")) {
                val rawUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                if (!rawUri.isNullOrBlank()) {
                    initUri = resolveRelativeUrl(baseUrl, rawUri)
                }
            } else if (!line.startsWith("#")) {
                segments += resolveRelativeUrl(baseUrl, line)
            }
        }
        if (segments.isEmpty()) {
            return HlsParseResult.Unsupported("Playlist contains no downloadable media segments.")
        }
        return HlsParseResult.MediaPlaylist(segments, initUri)
    }

    internal fun resolveRelativeUrl(baseUrl: String, ref: String): String {
        val cleanRef = ref.trim()
        if (cleanRef.startsWith("http://", ignoreCase = true) ||
            cleanRef.startsWith("https://", ignoreCase = true)
        ) {
            return cleanRef
        }
        return runCatching {
            URI(baseUrl).resolve(cleanRef).toString()
        }.getOrDefault(cleanRef)
    }
}
