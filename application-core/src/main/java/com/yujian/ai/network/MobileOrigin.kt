package com.yujian.ai.network

import com.yujian.ai.core.BuildConfig
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID

object MobileOrigin {
    val enabled get() = BuildConfig.MOBILE_BACKEND_SHA.isNotEmpty()
    val environment get() = BuildConfig.USER_API_BASE_URL

    fun resolve(root: String, path: String): String? = runCatching {
        val origin = URI(root)
        require(origin.scheme == "https" && origin.host != null && origin.rawUserInfo == null)
        require(!path.startsWith("//") && '%' !in path.substringBefore('#') && '?' !in path)
        val ref = URI(path)
        require(ref.normalize() == ref && !ref.isOpaque)
        val target = origin.resolve(ref)
        require(target.scheme == origin.scheme && target.rawAuthority == origin.rawAuthority)
        require(target.rawPath == "/" || target.rawPath.startsWith("/api/v1/"))
        target.toASCIIString()
    }.getOrNull()

    /** All remote bitmap paths share the same redirect and credential policy. */
    fun image(url: String, token: String? = null): HttpURLConnection {
        val trusted = resolve(environment, url) == url
        require(!enabled || trusted)
        return (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            if (trusted && !token.isNullOrBlank() && privateMedia(URL(url).path)) {
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
            }
            stamp(this)
        }
    }

    internal fun privateMedia(path: String) = path == "/api/v1/me/avatar/media" ||
        Regex("/api/v1/catches/[a-zA-Z0-9_-]+/(media|bside-media)").matches(path)

    internal fun stamp(connection: HttpURLConnection) {
        if (!enabled) return
        require(connection.url.toURI().rawAuthority == URI(environment).rawAuthority &&
            connection.url.protocol == "https")
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("X-Yujian-Request", UUID.randomUUID().toString())
    }
}
