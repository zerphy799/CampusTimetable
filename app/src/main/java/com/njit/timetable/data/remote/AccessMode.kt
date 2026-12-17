package com.njit.timetable.data.remote

import java.net.URI
import java.net.InetAddress
import kotlinx.coroutines.withTimeoutOrNull

enum class AccessMode(val entry: String) {
    CAMPUS(Config.REAL_PORTAL_INDEX_URL), PORTAL(Config.PORTAL_INDEX_URL);

    companion object {
        // 门户首页在校外也可能返回 200。只在校园内网解析明确时自动直连。
        fun select(addresses: List<InetAddress>) =
            if (addresses.isNotEmpty() && addresses.all { it.isSiteLocalAddress }) CAMPUS else PORTAL

        suspend fun resolve(): AccessMode = withTimeoutOrNull(1800) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                java.util.concurrent.ForkJoinPool.commonPool().execute {
                    val ips = runCatching { InetAddress.getAllByName("ehall.njit.edu.cn").toList() }.getOrDefault(emptyList())
                    if (cont.isActive) cont.resumeWith(Result.success(select(ips)))
                }
            }
        } ?: PORTAL

        fun school(url: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            return uri.scheme in listOf("http", "https") && uri.userInfo == null &&
                uri.host?.endsWith(".njit.edu.cn", true) == true &&
                (uri.scheme == "https" || (!uri.host.equals(WebVpnCodec.GATEWAY_HOST, true) &&
                    !uri.host.endsWith("." + WebVpnCodec.GATEWAY_HOST, true)))
        }

        fun academicBase(url: String): String? {
            if (!school(url)) return null
            val uri = URI(url)
            val path = uri.rawPath
            val prefix = path.substringBefore("/jwglxt/", missingDelimiterValue = "#")
            if (uri.host.equals(WebVpnCodec.GATEWAY_HOST, true)) {
                if (!prefix.matches(Regex("/https?/webvpn[a-fA-F0-9]+"))) return null
            } else if (prefix.isNotEmpty()) return null
            return "${uri.scheme}://${uri.rawAuthority}$prefix/jwglxt"
        }
    }
}
