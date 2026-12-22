package pl.zarajczyk.huesetup.hue.httpclient

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.GeneralSecurityException
import java.security.cert.X509Certificate
import javax.net.ssl.*


/**
 * Inspiration:
 * https://github.com/ZeroOne3010/yetanotherhueapi/blob/master/src/main/java/io/github/zeroone3010/yahueapi/HttpUtil.java
 *
 * Thank you!
 */
object Http {
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 10_000

    fun request(url: URL, body: String?, method: String, headers: Map<String, String> = emptyMap()): String {
        val connection: HttpURLConnection = if (url.protocol.equals("https")) {
            TrustEverythingManager.createAllTrustedConnection(url)
        } else {
            url.openConnection() as HttpURLConnection
        }
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = method
            connection.setRequestProperty("Host", connection.url.host)
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.bufferedWriter().use { it.write(body) }
            }

            val status = connection.responseCode
            if (status !in 200..299) {
                throw HttpStatusException(status)
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

}

internal class HttpStatusException(val status: Int) : IOException("HTTP $status")

class TrustEverythingManager : X509TrustManager {
    override fun getAcceptedIssuers() = arrayOf<X509Certificate>()

    override fun checkClientTrusted(certs: Array<X509Certificate?>?, authType: String?) {
        // Do nothing
    }

    override fun checkServerTrusted(certs: Array<X509Certificate?>?, authType: String?) {
        // Do nothing
    }

    companion object {
        @Throws(GeneralSecurityException::class)
        fun createSSLSocketFactory(): SSLSocketFactory {
            val sslContext = SSLContext.getInstance("SSL")
            sslContext.init(null, arrayOf<TrustManager>(TrustEverythingManager()), null)
            return sslContext.socketFactory
        }

        private fun createHostnameVerifier(bridgeIp: String?): HostnameVerifier {
            return HostnameVerifier { hostname: String, session: SSLSession? -> bridgeIp == null || hostname == bridgeIp }
        }

        fun createAllTrustedConnection(url: URL): HttpsURLConnection {
            val connection = url.openConnection() as HttpsURLConnection
            connection.setHostnameVerifier(createHostnameVerifier(null))
            connection.setSSLSocketFactory(createSSLSocketFactory())
            return connection
        }
    }
}
