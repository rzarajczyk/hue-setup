package pl.zarajczyk.huesetup.hue.httpclient

import pl.zarajczyk.huesetup.hue.httpclient.Method.*
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import kotlin.reflect.KClass

enum class Method { GET, POST, PUT, DELETE }
enum class ApiVersion { V1, V2 }

class HueHttpClient internal constructor(
    val ip: String,
    val token: String,
    private val request: (URL, String?, String, Map<String, String>) -> String
) {
    constructor(ip: String, token: String) : this(ip, token, Http::request)

    private val json = HueJson()

    fun <T : Any> v1(method: Method, resource: String, klass: KClass<T>, reqBody: Any? = null): T =
        execute(ApiVersion.V1, method, resource, klass, reqBody)

    fun <T : Any> v2(method: Method, resource: String, klass: KClass<T>, reqBody: Any? = null): T =
        execute(ApiVersion.V2, method, resource, klass, reqBody)

    private fun <T : Any> execute(
        version: ApiVersion,
        method: Method,
        resource: String,
        klass: KClass<T>,
        reqBody: Any?
    ): T = try {
        val (prefix, headers) = when (version) {
            ApiVersion.V1 -> "/api/$token" to emptyMap()
            ApiVersion.V2 -> "/clip/v2" to mapOf("hue-application-key" to token)
        }
        val response = request(
            URI.create("https://$ip$prefix$resource").toURL(),
            reqBody?.let { json.serialize(it) },
            method.name,
            headers
        )
        when (version) {
            ApiVersion.V1 -> json.v1Deserialize(response, klass)
            ApiVersion.V2 -> {
                val result = json.v2Deserialize(response, klass)
                if (method != GET) {
                    Thread.sleep(50) // do not flood bridge with the requests
                }
                result
            }
        }
    } catch (e: HueErrorResponse) {
        throw HueErrorResponse(e.details.map {
            it.copy(address = redactToken(it.address), description = redactToken(it.description))
        })
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw e
    } catch (e: Exception) {
        val reason = when (e) {
            is HttpStatusException -> "HTTP ${e.status}"
            is SocketTimeoutException -> "timed out"
            else -> e.javaClass.simpleName
        }
        // The original exception may include the URL, request, or bridge response.
        throw HueRequestException("${method.name} ${version.name} ${redactToken(resource)} failed ($reason)")
    }

    private fun redactToken(value: String) =
        if (token.isEmpty()) value else value.replace(token, "[redacted]")
}

class HueRequestException(message: String) : RuntimeException(message)

inline fun <reified T : Any> HueHttpClient.get(resource: String, version: ApiVersion = ApiVersion.V2) =
    when (version) {
        ApiVersion.V1 -> v1(GET, resource, T::class)
        ApiVersion.V2 -> v2(GET, resource, T::class)
    }

inline fun <reified T : Any> HueHttpClient.post(resource: String, body: Any, version: ApiVersion = ApiVersion.V2) =
    when (version) {
        ApiVersion.V1 -> v1(POST, resource, T::class, body)
        ApiVersion.V2 -> v2(POST, resource, T::class, body)
    }

inline fun <reified T : Any> HueHttpClient.delete(resource: String, version: ApiVersion = ApiVersion.V2) =
    when (version) {
        ApiVersion.V1 -> v1(DELETE, resource, T::class)
        ApiVersion.V2 -> v2(DELETE, resource, T::class)
    }

inline fun <reified T : Any> HueHttpClient.put(resource: String, body: Any, version: ApiVersion = ApiVersion.V2) =
    when (version) {
        ApiVersion.V1 -> v1(PUT, resource, T::class, body)
        ApiVersion.V2 -> v2(PUT, resource, T::class, body)
    }
