package com.njit.timetable.data.remote

import android.net.Uri
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * ensdp（深信服 aTrust / webvpn）URL 编解码。
 *
 * webvpn 把内网目标地址表示为：
 *   https://ensdp.njit.edu.cn/<http|https>/<加密主机名>/<原始路径>?<原始query>
 * 其中「加密主机名」是对目标 host（含端口）做 AES-128-CBC（Pkcs7）后的十六进制串，
 * key 与 iv 相同，均为固定 ASCII 串 [SECRET]（逆向 /webvpn/bundle.debug.js 得到，
 * 并用 ehall / authserver 两个已知地址校验一致）。
 *
 * 注意：未登录（GUEST）会话直接访问 /http/<hash> 会被网关 404，必须走网关认可的
 * 入口 302 链来建立后端连接（见 Config.LOGIN_ENTRY_URL）；登录成功后，已认证会话
 * 即可直接访问任意 /http/<hash>。本类主要用于把页面里跳出的「真实内网地址」实时
 * 改写回 webvpn 地址，保证手机校外始终只连 ensdp 网关，杜绝直连内网导致的白屏。
 */
object WebVpnCodec {

    /** AES-128 key 与 iv（同一串，16 字节） */
    private const val SECRET = "CASB2021EnLink!!"

    /** webvpn 网关主机名；URL 已在该域上时无需改写 */
    const val GATEWAY_HOST = "ensdp.njit.edu.cn"

    private val secretBytes = SECRET.toByteArray(Charsets.UTF_8)

    /** 加密主机名（含端口），输出小写十六进制 */
    fun encryptHost(host: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding") // PKCS5Padding 在块为 8 的倍数时等价 PKCS7
        val key = SecretKeySpec(secretBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(secretBytes))
        val out = cipher.doFinal(host.toByteArray(Charsets.UTF_8))
        return out.joinToString("") { "%02x".format(it) }
    }

    /**
     * 把任意真实内网 URL 改写为 webvpn URL。
     * 若 [rawUrl] 已在网关域上（含已包装的 /http/<hash>），返回 null 表示无需改写。
     */
    fun toWebVpn(rawUrl: String): String? {
        if (rawUrl.startsWith("appbridge://") || rawUrl.startsWith("about:")) return null
        val u = try { Uri.parse(rawUrl) } catch (e: Exception) { null } ?: return null
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val host = u.host ?: return null
        if (host.equals(GATEWAY_HOST, ignoreCase = true)) return null

        // 主机名需含端口（非默认端口时），与浏览器 URL 的 .host 一致
        val hostWithPort = if (u.port != -1) "$host:${u.port}" else host
        val protoSegment = if (scheme == "https") "/https/" else "/http/"
        val sb = StringBuilder("https://")
            .append(GATEWAY_HOST)
            .append(protoSegment)
            .append(encryptHost(hostWithPort))
        // encodedPath 以 '/' 开头
        if (!u.encodedPath.isNullOrBlank()) sb.append(u.encodedPath)
        if (!u.encodedQuery.isNullOrBlank()) sb.append('?').append(u.encodedQuery)
        if (!u.encodedFragment.isNullOrBlank()) sb.append('#').append(u.encodedFragment)
        return sb.toString()
    }
}
