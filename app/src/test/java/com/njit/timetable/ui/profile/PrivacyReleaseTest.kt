package com.njit.timetable.ui.profile

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.njit.timetable.data.remote.AccessMode
import org.junit.Assert.*
import org.junit.Test

class PrivacyReleaseTest {
    @Test fun consentOnlyForExactRevision() {
        assertTrue(needsConsent(""))
        assertTrue(needsConsent("2026-10-01.1"))
        assertFalse(needsConsent(POLICY_REVISION))
        assertEquals(listOf("隐私政策","免责声明","用户协议"), Policy.values().map { it.title })
        Policy.values().forEach { assertFalse(it.content.contains("U-Coder")) }
    }

    @Test fun fixedOriginOnly() {
        listOf("", "a/bc", "//other", "https://user@host", "a%2fb", "abcd?key=", "a#bc",
            "ab\\cd", "a".repeat(33), "abcd\n").forEach { assertNull(Distribution.downloadUrl(it)) }
        assertEquals("https://www.pgyer.com/Test_5", Distribution.downloadUrl("Test_5"))
    }

    @Test fun destinationIsOnlyTheStableDownloadPage() {
        assertEquals("https://www.pgyer.com/xykbzs-android", Distribution.link)
        val uri = java.net.URI(Distribution.link)
        assertNull(uri.userInfo)
        assertNull(uri.query)
        assertNull(uri.fragment)
    }

    @Test fun policyDescribesManualUpdate() {
        assertTrue(Policy.PRIVACY.content.contains("不在后台检查版本"))
        assertFalse(Policy.PRIVACY.content.contains("自动检查"))
        assertTrue(Policy.PRIVACY.content.contains("HTTP"))
    }

    @Test fun releaseNotesReflectShippingVersion() {
        assertTrue(Distribution.history.startsWith(com.njit.timetable.BuildConfig.VERSION_NAME))
    }

    @Test fun projectLinkIsPublicAndDistinctFromDownloads() {
        assertEquals("https://github.com/zerphy799/CampusTimetable", Distribution.repository)
        assertTrue(Policy.PRIVACY.content.contains("GitHub"))
        assertTrue(Policy.PRIVACY.content.contains("蒲公英"))
        assertFalse(Distribution.history.contains("安装口令"))
    }

    @Test fun shareIncludesOnlyThePublicDownloadLink() {
        val text = Distribution.shareMessage
        assertEquals(listOf(Distribution.link), Regex("""https?://\S+""").findAll(text).map { it.value }.toList())
        assertTrue(text.endsWith(Distribution.link))
        listOf("奥卢", "绩点分析", "考前提醒", "空教室", "无广告").forEach { assertTrue(text.contains(it)) }
        listOf("口令", "密码", "内测", "学号", "Cookie", "token", "github.com").forEach { assertFalse(text.contains(it)) }
    }

    @Test fun qrRoundTrip() {
        val link = Distribution.link
        val pixels = Distribution.qrPixels(link, 512)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(512, 512, pixels)))
        assertEquals(link, MultiFormatReader().decode(bitmap).text)
    }

    @Test fun schoolBoundaries() {
        assertTrue(AccessMode.school("http://ehall.njit.edu.cn/new/index.html"))
        assertTrue(AccessMode.school("https://ensdp.njit.edu.cn/"))
        listOf("http://ensdp.njit.edu.cn/", "http://ENSDP.njit.edu.cn/", "http://sub.ensdp.njit.edu.cn/",
            "https://evil.test@ehall.njit.edu.cn/", "https://ehall.njit.edu.cn.evil.test/",
            "file:///etc/hosts", "javascript:void(0)", "https://njit.edu.cn.evil.test/jwglxt/").forEach {
            assertFalse(AccessMode.school(it))
        }
    }
}
