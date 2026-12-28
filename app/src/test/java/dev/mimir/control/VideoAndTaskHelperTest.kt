package dev.mimir.control

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.network.HlsParseResult
import dev.mimir.control.network.VideoStreamHelper
import dev.mimir.control.ui.MimirViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoAndTaskHelperTest {

    @Test
    fun detectsPlayableVideoStreamsAndExcludesChunksOrAssets() {
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/media/clip.mp4?token=abc"))
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl("https://video.example.org/hls/master.m3u8"))
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/stream?mime=video/webm"))

        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/seg_001.ts"))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/thumb.webp"))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/app.js"))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://rr1---sn.googlevideo.com/videoplayback?range=0-1000&mime=video/mp4"))
    }

    @Test
    fun parsesMasterAndMediaHlsAndRejectsDrmKeys() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720
            hd/prog.m3u8
        """.trimIndent()
        val masterRes = VideoStreamHelper.parseHlsPlaylist("https://stream.test.invalid/live/master.m3u8", master)
        assertTrue(masterRes is HlsParseResult.MasterPlaylist)
        assertEquals("https://stream.test.invalid/live/hd/prog.m3u8", (masterRes as HlsParseResult.MasterPlaylist).bestVariantUrl)

        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:6.0,
            seg1.m4s
            #EXTINF:6.0,
            seg2.m4s
        """.trimIndent()
        val mediaRes = VideoStreamHelper.parseHlsPlaylist("https://stream.test.invalid/live/hd/prog.m3u8", media)
        assertTrue(mediaRes is HlsParseResult.MediaPlaylist)
        val mp = mediaRes as HlsParseResult.MediaPlaylist
        assertEquals("https://stream.test.invalid/live/hd/init.mp4", mp.initSegmentUrl)
        assertEquals(2, mp.segmentUrls.size)

        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.test.invalid/k"
            #EXTINF:4.0,
            seg1.ts
        """.trimIndent()
        val drmRes = VideoStreamHelper.parseHlsPlaylist("https://stream.test.invalid/drm/index.m3u8", encrypted)
        assertTrue(drmRes is HlsParseResult.Unsupported)
    }

    @Test
    fun mimirTaskRunnerDispatchesAndCapturesOutputBack() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MimirViewModel(app)
        val webAi = Defaults.defaultAis.first { it.providerType == AiProviderType.WEB && it.id == "chatgpt" }

        vm.startMimirTask(webAi, "Compare WireGuard vs Tailscale throughput", app)
        val activeId = vm.activeMimirTaskId.value
        assertTrue(activeId != null)
        val pending = vm.mimirTasks.value.first { it.id == activeId }
        assertEquals(MimirTaskStatus.AWAITING_RETURN, pending.status)

        vm.completeActiveTaskWithOutput("WireGuard kernel module handles near-line-rate throughput.")
        val completed = vm.mimirTasks.value.first { it.id == activeId }
        assertEquals(MimirTaskStatus.COMPLETED, completed.status)
        assertEquals("WireGuard kernel module handles near-line-rate throughput.", completed.outputText)
        assertEquals(null, vm.activeMimirTaskId.value)
        assertTrue(vm.showTaskRunner.value)
    }

    @Test
    fun detectsMaskedCdnStreamsAndPrioritizesFullHlsOverPreviews() {
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.embed.example/v/abc/master.txt?t=xyz"))
        assertTrue(
            VideoStreamHelper.looksLikePlayableVideoUrl(
                "https://edge.example.net/stream/token123",
                acceptHint = "application/vnd.apple.mpegurl, */*"
            )
        )

        val preview = VideoStreamHelper.classifyStream(
            rawUrl = "https://media.test.invalid/237475_240p_h264.mp4",
            titleHint = "Index clip",
            sourceLabel = "Live network",
            referer = "https://site.example/"
        )
        val fullMp4 = VideoStreamHelper.classifyStream(
            rawUrl = "https://cdn.embed.example/video_1080p.mp4",
            titleHint = "Full Video",
            sourceLabel = "Live network",
            referer = "https://embed.example/e/123",
            origin = "https://embed.example"
        )
        val masterHls = VideoStreamHelper.classifyStream(
            rawUrl = "https://edge.embed.example/hls/master.txt?sig=1",
            titleHint = "Main Player",
            sourceLabel = "Live network",
            referer = "https://embed.example/e/123",
            origin = "https://embed.example"
        )

        assertTrue(preview.isPreview)
        assertTrue(masterHls.isHls)
        assertEquals("https://embed.example/e/123", masterHls.referer)
        assertEquals("https://embed.example", masterHls.origin)

        val sorted = VideoStreamHelper.sortStreamsByPriority(listOf(preview, fullMp4, masterHls))
        assertEquals(masterHls.url, sorted[0].url)
        assertEquals(fullMp4.url, sorted[1].url)
        assertEquals(preview.url, sorted[2].url)
    }

    @Test
    fun extractsVideoResolutionByteSizeDurationAndHlsVariants() {
        assertEquals("1080p", VideoStreamHelper.parseResolutionFromUrl("https://cdn.test.invalid/clip_1080p.mp4"))
        assertEquals("720p", VideoStreamHelper.parseResolutionFromUrl("https://cdn.test.invalid/stream/1280x720/master.m3u8"))
        assertEquals("240p", VideoStreamHelper.parseResolutionFromUrl("https://media.test.invalid/248832_240p.m3u8"))

        assertEquals(1234567L, VideoStreamHelper.parseContentRangeTotalBytes("bytes 0-0/1234567"))
        assertEquals("770 KB", VideoStreamHelper.formatFileSize(788493L))
        assertEquals("~12.5 MB", VideoStreamHelper.formatFileSize(13107200L, estimated = true))
        assertEquals("1:05:12", VideoStreamHelper.formatDuration(3912.0))
        assertEquals("9:54", VideoStreamHelper.formatDuration(594.2))

        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080
            1080/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2600000,RESOLUTION=1280x720
            720/index.m3u8
        """.trimIndent()
        val variants = VideoStreamHelper.parseMasterVariants("https://cdn.test.invalid/hls/master.m3u8", master)
        assertEquals(3, variants.size)
        assertEquals("1080p", variants[0].label)
        assertEquals("720p", variants[1].label)
        assertEquals("360p", variants[2].label)

        val vodMedia = """
            #EXTM3U
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXTINF:10.0,
            seg1.ts
            #EXTINF:10.5,
            seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val details = VideoStreamHelper.parseMediaDetails("https://cdn.test.invalid/hls/1080/index.m3u8", vodMedia)
        assertTrue(details != null)
        assertTrue(details!!.isVod)
        assertEquals(20.5, details.durationSeconds, 0.01)
    }

    @Test
    fun normalizesInstagramByteRangeUrlsFiltersAudioTracksAndGivesHonestSiteNotices() {
        val ranged = "https://scontent.cdninstagram.com/v/t50.2886-16/reel.mp4?efg=abc&bytestart=0&byteend=524287"
        val normalized = VideoStreamHelper.normalizeStreamUrl(ranged)
        assertEquals("https://scontent.cdninstagram.com/v/t50.2886-16/reel.mp4?efg=abc", normalized)
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl(normalized))

        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://scontent.cdninstagram.com/v/audio.mp4?efg=dash_audio"))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://cdn.test.invalid/stream?mime=audio%2Fmp4"))

        assertTrue(VideoStreamHelper.siteCompatibilityNotice("https://m.youtube.com/watch?v=123")?.contains("SABR", ignoreCase = true) == true)
        assertTrue(VideoStreamHelper.siteCompatibilityNotice("https://www.instagram.com/reels/")?.contains("Continue on web", ignoreCase = true) == true)
        assertEquals(null, VideoStreamHelper.siteCompatibilityNotice("https://www.w3schools.com/html/html5_video.asp"))
    }

    @Test
    fun decodesMetaEfgFiltersAudioTracksAndPairsVideoAudioForMuxing() {
        val igHd = "https://scontent-bom2-3.cdninstagram.com/v/clip.mp4?efg=eyJ2ZW5jb2RlX3RhZyI6ImlnLXhwdmRzLmNsaXBzLmlnd3d3LUMzLmRhc2hfYmFzZWxpbmVfMV92MSIsInhwdl9hc3NldF9pZCI6MTE0NTkwNjQ3ODIzODE4NCwiZHVyYXRpb25fcyI6NDQsImJpdHJhdGUiOjEwNTE3OTR9&bytestart=0&byteend=999"
        val igSd = "https://scontent-bom2-4.cdninstagram.com/v/sd.mp4?efg=eyJ2ZW5jb2RlX3RhZyI6ImlnLXhwdmRzLmNsaXBzLmlnd3d3LUMzLmRhc2hfYmFzZWxpbmVfM192MSIsInhwdl9hc3NldF9pZCI6MTE0NTkwNjQ3ODIzODE4NCwiZHVyYXRpb25fcyI6NDQsImJpdHJhdGUiOjI4MTQ1MH0%3D&bytestart=0&byteend=999"
        val igAud = "https://scontent-bom5-2.cdninstagram.com/v/aud.mp4?efg=eyJ2ZW5jb2RlX3RhZyI6ImlnLXhwdmRzLmNsaXBzLmlnd3d3LUMzLmRhc2hfbG5faGVhYWNfdmJyM19hdWRpbyIsInhwdl9hc3NldF9pZCI6MTE0NTkwNjQ3ODIzODE4NCwiZHVyYXRpb25fcyI6NDQsImJpdHJhdGUiOjc3Mzg3fQ%3D%3D&bytestart=0&byteend=999"

        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl(igHd))
        assertTrue(VideoStreamHelper.looksLikePlayableVideoUrl(igSd))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl(igAud))
        assertFalse(VideoStreamHelper.looksLikePlayableVideoUrl("https://rr1---sn.googlevideo.com/videoplayback?sabr=1&rn=1"))

        val audioPair = VideoStreamHelper.extractMetaAudioTrack(igAud)
        assertEquals(
            "1145906478238184" to "https://scontent-bom5-2.cdninstagram.com/v/aud.mp4?efg=eyJ2ZW5jb2RlX3RhZyI6ImlnLXhwdmRzLmNsaXBzLmlnd3d3LUMzLmRhc2hfbG5faGVhYWNfdmJyM19hdWRpbyIsInhwdl9hc3NldF9pZCI6MTE0NTkwNjQ3ODIzODE4NCwiZHVyYXRpb25fcyI6NDQsImJpdHJhdGUiOjc3Mzg3fQ%3D%3D",
            audioPair
        )

        val hdStream = VideoStreamHelper.classifyStream(VideoStreamHelper.normalizeStreamUrl(igHd), "Instagram", "Live network")
        val sdStream = VideoStreamHelper.classifyStream(VideoStreamHelper.normalizeStreamUrl(igSd), "Instagram", "Live network")
        assertEquals("HD", hdStream.resolutionLabel)
        assertEquals("SD", sdStream.resolutionLabel)
        assertEquals(44.0, hdStream.durationSeconds ?: 0.0, 0.1)
        assertEquals("1145906478238184", hdStream.assetGroupId)

        val ranked = VideoStreamHelper.sortStreamsByPriority(listOf(sdStream, hdStream))
        assertEquals(hdStream.url, ranked.first().url)
    }
}
