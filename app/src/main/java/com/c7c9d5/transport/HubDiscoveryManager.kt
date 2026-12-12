package com.c7c9d5.transport

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.repository.C7C9D5Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

data class DiscoveredHub(
    val serviceName: String,
    val hubId: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val certSha256Fingerprint: String,
    val version: String = "1.0.0"
)

data class PairingQrPayload(
    val host: String,
    val port: Int,
    val certSha256Fingerprint: String,
    val nonce: String,
    val hubId: String,
    val displayName: String
)

/**
 * Discovers PC Companion Sync Hubs on the local LAN via Android NsdManager (`_c7c9d5._tcp.`),
 * parses canonical QR pairing URIs (`c7c9d5://pair?host=...&port=...&fp=...&nonce=...&hubId=...&name=...`),
 * verifies pinned TLS, and completes `/api/v1/pair/claim`.
 */
class HubDiscoveryManager(
    private val context: Context?,
    private val repository: C7C9D5Repository,
    private val tlsClientFactory: PinnedTlsClientFactory
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _discoveredHubs = MutableStateFlow<List<DiscoveredHub>>(emptyList())
    val discoveredHubs: StateFlow<List<DiscoveredHub>> = _discoveredHubs.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var activeListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery() {
        val nsd = context?.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        if (_isDiscovering.value) return

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                _isDiscovering.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_c7c9d5")) return
                @Suppress("DEPRECATION")
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val hostAddr = resolved.host?.hostAddress ?: return
                        val attrs = resolved.attributes
                        val hubId = attrs["hubId"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                        val name = attrs["name"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                        val fp = attrs["fp"]?.toString(Charsets.UTF_8).orEmpty()
                        val version = attrs["version"]?.toString(Charsets.UTF_8) ?: "1.0.0"

                        val hub = DiscoveredHub(
                            serviceName = resolved.serviceName,
                            hubId = hubId,
                            displayName = name,
                            host = hostAddr,
                            port = resolved.port,
                            certSha256Fingerprint = PinnedTlsClientFactory.normalizeFingerprint(fp),
                            version = version
                        )
                        upsertDiscovered(hub)
                    }
                })
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredHubs.value = _discoveredHubs.value.filterNot {
                    it.serviceName == serviceInfo.serviceName
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }
        }

        activeListener = listener
        try {
            nsd.discoverServices(MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
            _isDiscovering.value = false
        }
    }

    fun stopDiscovery() {
        val nsd = context?.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val listener = activeListener ?: return
        activeListener = null
        try {
            nsd.stopServiceDiscovery(listener)
        } catch (_: Throwable) {
        }
        _isDiscovering.value = false
    }

    /**
     * Completes `/api/v1/pair/claim` over pinned TLS, fetches `/api/v1/health` capabilities,
     * and persists the paired hub + encrypted Bearer token.
     */
    suspend fun claimPairing(
        payload: PairingQrPayload,
        deviceId: String = getOrGenerateDeviceId(),
        deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }
    ): Result<PairedHubEntity> = withContext(Dispatchers.IO) {
        try {
            val client = tlsClientFactory.createClient(payload.certSha256Fingerprint)
            val baseUrl = "https://${payload.host}:${payload.port}"

            val claimBody = json.encodeToString(
                PairClaimRequest(
                    nonce = payload.nonce,
                    deviceId = deviceId,
                    deviceName = deviceName
                )
            ).toRequestBody(JSON_MEDIA_TYPE)

            val claimReq = Request.Builder()
                .url("$baseUrl/api/v1/pair/claim")
                .post(claimBody)
                .build()

            val claimResponse = client.newCall(claimReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Pairing failed (HTTP ${resp.code}): $raw")
                    )
                }
                json.decodeFromString(PairClaimResponse.serializer(), raw)
            }

            val healthJson = try {
                val healthReq = Request.Builder().url("$baseUrl/api/v1/health").get().build()
                client.newCall(healthReq).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() ?: "{}" else "{}"
                }
            } catch (_: Throwable) {
                "{}"
            }

            val entity = PairedHubEntity(
                hubId = claimResponse.hubId.ifBlank { payload.hubId },
                displayName = claimResponse.hubName.ifBlank { payload.displayName },
                lanHost = payload.host,
                lanPort = payload.port,
                usbTunnelPort = DEFAULT_USB_PORT,
                certSha256Fingerprint = payload.certSha256Fingerprint,
                isolatedRoot = claimResponse.isolatedRoot,
                tokenKeyAlias = "hub_token_${claimResponse.hubId.ifBlank { payload.hubId }}",
                capabilitiesJson = healthJson,
                lastSeenEpochMs = System.currentTimeMillis(),
                pairedEpochMs = System.currentTimeMillis()
            )
            repository.savePairedHub(entity, claimResponse.deviceToken)
            Result.success(entity)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun upsertDiscovered(hub: DiscoveredHub) {
        val current = _discoveredHubs.value.toMutableList()
        val idx = current.indexOfFirst { it.hubId == hub.hubId || it.serviceName == hub.serviceName }
        if (idx >= 0) current[idx] = hub else current.add(hub)
        _discoveredHubs.value = current
    }

    private fun getOrGenerateDeviceId(): String {
        val prefs = context?.getSharedPreferences("c7c9d5_device_identity", Context.MODE_PRIVATE)
        val existing = prefs?.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = "android-${UUID.randomUUID().toString().take(12)}"
        prefs?.edit()?.putString("device_id", created)?.apply()
        return created
    }

    companion object {
        const val MDNS_SERVICE_TYPE = "_c7c9d5._tcp."
        const val DEFAULT_HTTPS_PORT = 8443
        const val DEFAULT_USB_PORT = 8443
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Parses `c7c9d5://pair?host=<ip>&port=8443&fp=<sha256>&nonce=<nonce>&hubId=<id>&name=<name>`.
         */
        fun parsePairingUri(rawUri: String): Result<PairingQrPayload> = runCatching {
            val trimmed = rawUri.trim()
            val uri = URI(trimmed)
            require(uri.scheme.equals("c7c9d5", ignoreCase = true)) {
                "Unsupported URI scheme: ${uri.scheme}"
            }
            require(uri.host.equals("pair", ignoreCase = true)) {
                "Unsupported pairing host action: ${uri.host}"
            }

            val query = uri.rawQuery.orEmpty()
            val params = query.split('&')
                .filter { it.isNotEmpty() }
                .associate { pair ->
                    val idx = pair.indexOf('=')
                    if (idx < 0) {
                        URLDecoder.decode(pair, "UTF-8") to ""
                    } else {
                        URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                            URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    }
                }

            val host = params["host"]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing 'host' in pairing URI")
            val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: DEFAULT_HTTPS_PORT
            val fp = PinnedTlsClientFactory.normalizeFingerprint(
                params["fp"]?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Missing 'fp' SHA-256 fingerprint in pairing URI")
            )
            require(fp.length == 64 && fp.all { it in '0'..'9' || it in 'a'..'f' }) {
                "Invalid 64-hex SHA-256 fingerprint in pairing URI"
            }
            val nonce = params["nonce"]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing 'nonce' in pairing URI")
            val hubId = params["hubId"]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing 'hubId' in pairing URI")
            val name = params["name"]?.takeIf { it.isNotBlank() } ?: "c7c9d5 Hub"

            PairingQrPayload(
                host = host,
                port = port,
                certSha256Fingerprint = fp,
                nonce = nonce,
                hubId = hubId,
                displayName = name
            )
        }
    }
}
