package com.njit.timetable.domain.engine

import org.junit.Assert.*
import org.junit.Test

class LoginNavigationPolicyTest {
    @Test fun ticketAndAuthorizationCallbacksMustNotBeReplayed() {
        listOf("ticket=ST-test", "Ticket=ST-test", "code=test", "SAMLResponse=test").forEach {
            assertTrue(LoginNavigationPolicy.requiresFreshLogin("https://ensdp.njit.edu.cn/callback?$it"))
        }
    }
    @Test fun loginPostsRequireFreshAuthentication() {
        assertTrue(LoginNavigationPolicy.requiresFreshLogin("https://ensdp.njit.edu.cn/login", "POST"))
    }
    @Test fun transientSsoAndCasPagesRequireFreshAuthentication() {
        listOf("authserver/login", "enlink/sso/login", "jwglxt/ticketlogin").forEach {
            assertTrue(LoginNavigationPolicy.requiresFreshLogin("https://ensdp.njit.edu.cn/$it"))
        }
    }
    @Test fun normalPortalAndAcademicPagesRemainReloadable() {
        assertFalse(LoginNavigationPolicy.requiresFreshLogin("https://ensdp.njit.edu.cn/http/webvpn-test/new/index.html"))
        assertFalse(LoginNavigationPolicy.requiresFreshLogin("https://ensdp.njit.edu.cn/http/webvpn-test/jwglxt/xtgl/index.html"))
    }
}
