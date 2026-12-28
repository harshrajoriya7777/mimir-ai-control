package dev.mimir.control

import android.util.Base64
import dev.mimir.control.network.DownloadSpeedMeter
import dev.mimir.control.network.MimirDownloadManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadManagerHelperTest {

    @Test
    fun resolvesRfc5987AndMimeExtensions() {
        val rfcName = MimirDownloadManager.resolveDownloadFileName(
            url = "https://chatgpt.com/backend-api/files/123/download",
            contentDisposition = "attachment; filename*=UTF-8''quarterly%20report%202026.csv",
            mimeType = "text/csv; charset=utf-8"
        )
        assertEquals("quarterly report 2026.csv", rfcName)

        val inferredMd = MimirDownloadManager.resolveDownloadFileName(
            url = "blob:https://claude.ai/a1b2c3",
            contentDisposition = "attachment; filename=\"artifact.bin\"",
            mimeType = "text/markdown"
        )
        assertEquals("artifact.md", inferredMd)

        val sanitized = MimirDownloadManager.resolveDownloadFileName(
            url = "https://files.test.invalid/file",
            contentDisposition = "attachment; filename=\"../../bad:name?.json\"",
            mimeType = "application/json"
        )
        assertEquals(".._.._bad_name_.json", sanitized)
    }

    @Test
    fun decodesBase64AndUrlEncodedDataUris() {
        val rawBytes = "hello-ai-artifact".toByteArray(Charsets.UTF_8)
        val b64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
        val decodedB64 = MimirDownloadManager.decodeDataUri("data:text/plain;base64,$b64")
        assertEquals("text/plain", decodedB64.mimeType)
        assertArrayEquals(rawBytes, decodedB64.bytes)

        val decodedPlain = MimirDownloadManager.decodeDataUri("data:text/csv;charset=utf-8,a%2Cb%0A1%2C2")
        assertEquals("text/csv", decodedPlain.mimeType)
        assertEquals("a,b\n1,2", String(decodedPlain.bytes, Charsets.UTF_8))
    }

    @Test
    fun calculatesAndFormatsLiveDownloadSpeeds() {
        assertEquals("", MimirDownloadManager.formatSpeed(0L))
        assertEquals("512 B/s", MimirDownloadManager.formatSpeed(512L))
        assertEquals("480 KB/s", MimirDownloadManager.formatSpeed(480 * 1024L))
        assertEquals("3.5 MB/s", MimirDownloadManager.formatSpeed((3.5 * 1024 * 1024).toLong()))

        var fakeClockMs = 1000L
        val meter = DownloadSpeedMeter(clockMs = { fakeClockMs })
        // Within first 350ms window -> remains 0
        fakeClockMs = 1100L
        assertEquals(0L, meter.sample(100_000L))
        // After 1000ms with 2 MB downloaded -> ~2 MB/s
        fakeClockMs = 2000L
        val rate = meter.sample(2_000_000L)
        assertTrue(rate > 1_500_000L)
    }
}
