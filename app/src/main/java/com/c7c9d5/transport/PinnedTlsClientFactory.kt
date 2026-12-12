package com.c7c9d5.transport

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Builds OkHttp clients configured with:
 * 1) Strict DER SHA-256 certificate fingerprint pinning against the PC Hub's self-signed TLS cert.
 * 2) Automatic `Authorization: Bearer <token>` injection on authenticated requests.
 */
class PinnedTlsClientFactory(
    private val connectTimeoutSec: Long = 10L,
    private val readTimeoutSec: Long = 60L,
    private val writeTimeoutSec: Long = 60L
) {
    fun createClient(
        pinnedSha256Hex: String,
        bearerToken: String? = null
    ): OkHttpClient {
        val normalizedPin = normalizeFingerprint(pinnedSha256Hex)
        require(normalizedPin.length == 64 && normalizedPin.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Invalid SHA-256 certificate fingerprint: $pinnedSha256Hex"
        }

        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Server presented an empty TLS certificate chain")
                val actual = sha256DerHex(leaf)
                if (!actual.equals(normalizedPin, ignoreCase = true)) {
                    throw CertificateException(
                        "Pinned TLS fingerprint mismatch! expected=$normalizedPin actual=$actual"
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), SecureRandom())

        val builder = OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            // Identity is cryptographically verified by exact leaf certificate DER SHA-256 pin
            // across both LAN IPs and 127.0.0.1 ADB loopback.
            .hostnameVerifier { _, session ->
                val peer = session.peerCertificates?.firstOrNull() as? X509Certificate ?: return@hostnameVerifier false
                sha256DerHex(peer).equals(normalizedPin, ignoreCase = true)
            }
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)

        if (!bearerToken.isNullOrBlank()) {
            builder.addInterceptor(bearerAuthInterceptor(bearerToken))
        }

        return builder.build()
    }

    fun createUnpinnedPlainClientForTests(bearerToken: String? = null): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
        if (!bearerToken.isNullOrBlank()) {
            builder.addInterceptor(bearerAuthInterceptor(bearerToken))
        }
        return builder.build()
    }

    private fun bearerAuthInterceptor(token: String): Interceptor = Interceptor { chain ->
        val req = chain.request()
        val path = req.url.encodedPath
        val isPublic = path.endsWith("/api/v1/health") || path.endsWith("/api/v1/pair/claim")
        val updated = if (!isPublic) {
            req.newBuilder()
                .header(ProtocolHeaders.AUTHORIZATION, "Bearer $token")
                .build()
        } else {
            req
        }
        chain.proceed(updated)
    }

    companion object {
        fun normalizeFingerprint(raw: String): String =
            raw.trim()
                .removePrefix("sha256:")
                .removePrefix("SHA256:")
                .replace(":", "")
                .lowercase(Locale.US)

        fun sha256DerHex(cert: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
