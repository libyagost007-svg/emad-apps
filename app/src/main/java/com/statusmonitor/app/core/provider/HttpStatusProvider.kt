package com.statusmonitor.app.core.provider

import com.statusmonitor.app.core.model.MonitoredService
import com.statusmonitor.app.core.model.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Real, authorized data source: an uptime probe over HTTP(S). A service is
 * ONLINE when the endpoint answers with any HTTP status < 500 within the
 * timeout; OFFLINE on 5xx, connection failure, or timeout.
 *
 * Uses only java.net (no third-party HTTP library) so there is nothing extra to
 * resolve at build time.
 */
class HttpStatusProvider(
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 8_000,
) : StatusProvider {

    override val sourceId: String = "http"

    override suspend fun probe(service: MonitoredService): ProbeResult = withContext(Dispatchers.IO) {
        val urlString = normalize(service.endpoint)
        val started = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StatusMonitor/1.0")
                if (this is HttpsURLConnection) {
                    // default SSL context; no custom trust handling
                }
            }
            val code = connection.responseCode
            val latency = System.currentTimeMillis() - started
            if (code in 100..499) {
                ProbeResult(ServiceStatus.ONLINE, latencyMillis = latency, detail = "HTTP $code")
            } else {
                ProbeResult(ServiceStatus.OFFLINE, latencyMillis = latency, detail = "HTTP $code")
            }
        } catch (e: Exception) {
            ProbeResult(ServiceStatus.OFFLINE, latencyMillis = null, detail = e.javaClass.simpleName)
        } finally {
            connection?.disconnect()
        }
    }

    private fun normalize(endpoint: String): String {
        val trimmed = endpoint.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
