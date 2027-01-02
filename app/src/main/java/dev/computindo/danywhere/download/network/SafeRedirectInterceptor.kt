package dev.computindo.danywhere.download.network

import dev.computindo.danywhere.sniffer.PublicSuffixHelper
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * Follows HTTP redirects manually and strips sensitive auth/session headers
 * when redirecting across schemes or registrable sites.
 *
 * Clients using this interceptor MUST disable OkHttp's built-in redirect
 * following (`followRedirects(false)` and `followSslRedirects(false)`).
 */
class SafeRedirectInterceptor(
    private val maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var currentRequest = chain.request()
        var response = chain.proceed(currentRequest)
        var hops = 0

        while (response.code in REDIRECT_CODES && hops < maxRedirects) {
            val location = response.header("Location")?.trim()
            if (location.isNullOrEmpty()) break
            val nextUrl = response.request.url.resolve(location) ?: break
            if (!nextUrl.scheme.equals("http", ignoreCase = true) &&
                !nextUrl.scheme.equals("https", ignoreCase = true)
            ) {
                break
            }

            val stripSensitive = shouldStripSensitiveHeaders(currentRequest.url, nextUrl)
            val nextRequest = buildRedirectRequest(
                original = currentRequest,
                nextUrl = nextUrl,
                statusCode = response.code,
                stripSensitive = stripSensitive,
            )

            response.close()
            currentRequest = nextRequest
            response = chain.proceed(currentRequest)
            hops += 1
        }
        return response
    }

    companion object {
        const val DEFAULT_MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SENSITIVE_HEADERS = setOf(
            "cookie",
            "authorization",
            "x-csrftoken",
            "proxy-authorization",
        )

        fun shouldStripSensitiveHeaders(fromUrl: HttpUrl, toUrl: HttpUrl): Boolean {
            if (!fromUrl.scheme.equals(toUrl.scheme, ignoreCase = true)) return true
            return !PublicSuffixHelper.isSameSite(fromUrl.host, toUrl.host)
        }

        fun buildRedirectRequest(
            original: Request,
            nextUrl: HttpUrl,
            statusCode: Int,
            stripSensitive: Boolean,
        ): Request {
            val builder = original.newBuilder().url(nextUrl)

            if (stripSensitive) {
                for (name in original.headers.names()) {
                    if (name.lowercase() in SENSITIVE_HEADERS) {
                        builder.removeHeader(name)
                    }
                }
            }

            val switchToGet = when (statusCode) {
                303 -> original.method != "GET" && original.method != "HEAD"
                301, 302 -> original.method == "POST"
                else -> false
            }
            if (switchToGet) {
                builder.method("GET", null)
                builder.removeHeader("Transfer-Encoding")
                builder.removeHeader("Content-Length")
                builder.removeHeader("Content-Type")
            }

            return builder.build()
        }
    }
}
