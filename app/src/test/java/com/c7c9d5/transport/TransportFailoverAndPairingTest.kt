package com.c7c9d5.transport

import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.engine.AdaptiveZstdClassifier
import com.c7c9d5.engine.FastFingerprintEngine
import com.c7c9d5.engine.ZstdCodec
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicLong

class TransportFailoverAndPairingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsePairingUriExtractsAllCanonicalFields() {
        val fp = "a".repeat(64)
        val uri = "c7c9d5://pair?host=192.168.1.42&port=8443&fp=$fp&nonce=abc123&hubId=hub-win-01&name=Studio%20PC"
        val parsed = HubDiscoveryManager.parsePairingUri(uri).getOrThrow()
        assertEquals("192.168.1.42", parsed.host)
        assertEquals(8443, parsed.port)
        assertEquals(fp, parsed.certSha256Fingerprint)
        assertEquals("abc123", parsed.nonce)
        assertEquals("hub-win-01", parsed.hubId)
        assertEquals("Studio PC", parsed.displayName)
    }

    @Test
    fun parsePairingUriRejectsInvalidFingerprint() {
        val uri = "c7c9d5://pair?host=192.168.1.42&port=8443&fp=not-a-sha256&nonce=abc&hubId=h1&name=PC"
        assertTrue(HubDiscoveryManager.parsePairingUri(uri).isFailure)
    }

    @Test
    fun dropBasenameSanitizerRejectsSubpathsAndTraversal() {
        assertEquals("photo.jpg", DropZoneReceiver.sanitizeDropBasename("photo.jpg"))
        val badNames = listOf("sub/photo.jpg", "sub\\photo.jpg", "../evil.apk", "..", ".", "a..b.txt", "")
        for (bad in badNames) {
            var threw = false
            try {
                DropZoneReceiver.sanitizeDropBasename(bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected rejection for drop filename: $bad", threw)
        }
    }

    @Test
    fun failoverFromUsbToWifiPreservesCommittedOffset() = runTest {
        val file = tempFolder.newFile("video_clip.mp4")
        val content = ByteArray(100 * 1024) { (it % 251).toByte() } // 100 KB
        file.writeBytes(content)

        val sharedCommittedOffset = AtomicLong(0L)
        val usbChunkCalls = AtomicLong(0L)

        val usbServer = MockWebServer()
        val wifiServer = MockWebServer()

        usbServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/v1/health" -> {
                        if (usbChunkCalls.get() >= 2L) {
                            MockResponse().setResponseCode(503)
                        } else {
                            MockResponse().setResponseCode(200).setBody("""{"hubId":"h1","hubName":"PC","version":"1.0"}""")
                        }
                    }
                    path == "/api/v1/sessions/init" -> MockResponse().setResponseCode(200)
                        .setBody("""{"sessionId":"sess-1","committedOffset":0,"status":"ACTIVE"}""")
                    path.startsWith("/api/v1/sessions/sess-1/chunks/") -> {
                        val callNum = usbChunkCalls.incrementAndGet()
                        if (callNum == 1L) {
                            val rawSize = request.getHeader(ProtocolHeaders.CHUNK_RAW_SIZE)!!.toLong()
                            val newOffset = sharedCommittedOffset.addAndGet(rawSize)
                            MockResponse().setResponseCode(200)
                                .setBody("""{"sessionId":"sess-1","committedOffset":$newOffset,"rawBytes":$rawSize,"wireBytes":$rawSize}""")
                        } else {
                            // Simulate abrupt USB cable unplug on chunk 2
                            MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        wifiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/v1/health" -> MockResponse().setResponseCode(200).setBody("""{"hubId":"h1","hubName":"PC","version":"1.0"}""")
                    path == "/api/v1/failover/signal" -> MockResponse().setResponseCode(200)
                        .setBody("""{"accepted":true,"sessionId":"sess-1","targetTransport":"WIFI","usbPort":8443,"committedOffset":${sharedCommittedOffset.get()}}""")
                    path == "/api/v1/sessions/sess-1/status" -> MockResponse().setResponseCode(200)
                        .setBody("""{"sessionId":"sess-1","committedOffset":${sharedCommittedOffset.get()},"totalBytes":${content.size},"status":"ACTIVE","transport":"WIFI"}""")
                    path.startsWith("/api/v1/sessions/sess-1/chunks/") -> {
                        val rawSize = request.getHeader(ProtocolHeaders.CHUNK_RAW_SIZE)!!.toLong()
                        val newOffset = sharedCommittedOffset.addAndGet(rawSize)
                        MockResponse().setResponseCode(200)
                            .setBody("""{"sessionId":"sess-1","committedOffset":$newOffset,"rawBytes":$rawSize,"wireBytes":$rawSize}""")
                    }
                    path == "/api/v1/sessions/sess-1/commit" -> MockResponse().setResponseCode(200)
                        .setBody("""{"verified":true,"resolvedPath":"2024/05/video_clip.mp4","rawBytes":${content.size},"wireBytes":${content.size}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        usbServer.start()
        wifiServer.start()
        try {
            val noOpCodec = object : ZstdCodec {
                override fun compress(raw: ByteArray, level: Int): ByteArray = raw
                override fun decompress(compressed: ByteArray, originalSize: Int): ByteArray = compressed
            }
            val syncClient = ChunkedSyncClient(AdaptiveZstdClassifier(), FastFingerprintEngine(), noOpCodec)
            val stateFlow = SyncEngineStateFlow()
            val controller = TransportFailoverController(
                chunkedSyncClient = syncClient,
                stateFlow = stateFlow,
                chunkSizeBytes = 32 * 1024 // 32 KB chunks -> 4 chunks total
            )

            val httpClient = PinnedTlsClientFactory().createUnpinnedPlainClientForTests("test-bearer-token")
            val result = controller.uploadFileWithFailover(
                client = httpClient,
                wifiEndpoint = TransportEndpoint(ActiveTransport.WIFI, wifiServer.url("").toString().trimEnd('/')),
                usbEndpoint = TransportEndpoint(ActiveTransport.USB_ADB, usbServer.url("").toString().trimEnd('/')),
                sourceFile = file,
                relativeDestinationPath = "2024/05/video_clip.mp4",
                captureEpochMs = 1_716_129_022_000L,
                sessionId = "sess-1"
            ).getOrThrow()

            assertTrue(result.verified)
            assertEquals(content.size.toLong(), result.rawBytes)
            assertEquals(ActiveTransport.WIFI, result.finalTransport)
            assertTrue("Expected at least 1 failover event", result.failoverCount >= 1)
            assertEquals(content.size.toLong(), sharedCommittedOffset.get())
        } finally {
            usbServer.shutdown()
            wifiServer.shutdown()
        }
    }
}
