package dev.computindo.danywhere

import dev.computindo.danywhere.ui.browser.NavigationAction
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class WebViewNavigationHelperTest {
    @Test
    fun blocksInstagramApplinkIntentWithoutFallback() {
        val url = "intent://applink.instagram.com/?ig_mid=B27C35B1-05F9-41FC-B1E8-B22801B39A19" +
            "&utm_source=instagramweb&fall_back_to_web=false&instagram_carbon=true" +
            "&original_path=%2F#Intent;action=android.intent.action.VIEW;scheme=https;end"
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation(url))
    }

    @Test
    fun extractsHttpFallbackFromIntentUrl() {
        val url = "intent://example.com/item#Intent;scheme=https;" +
            "S.browser_fallback_url=https%3A%2F%2Fwww.instagram.com%2Faccounts%2Flogin%2F;end"
        assertEquals(
            NavigationAction.LoadFallback("https://www.instagram.com/accounts/login/"),
            WebViewNavigationHelper.classifyNavigation(url),
        )
    }

    @Test
    fun allowsHttpHttpsAndBlocksCustomAppSchemes() {
        assertEquals(NavigationAction.Allow, WebViewNavigationHelper.classifyNavigation("https://www.instagram.com/"))
        assertEquals(NavigationAction.Allow, WebViewNavigationHelper.classifyNavigation("http://example.com"))
        assertEquals(NavigationAction.Allow, WebViewNavigationHelper.classifyNavigation("about:blank"))
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation("instagram://mainfeed"))
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation("fb://facewebmodal/f?href=test"))
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation("snssdk1233://feed"))
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation("javascript:alert(1)"))
        assertEquals(NavigationAction.Block, WebViewNavigationHelper.classifyNavigation("data:text/html,<script>alert(1)</script>"))
        assertEquals(NavigationAction.Allow, WebViewNavigationHelper.classifyNavigation("blob:https://example.com/1234-5678"))
    }

    @Test
    fun isHttpOrHttpsAllowsOnlyStandardWebSchemes() {
        assertEquals(true, WebViewNavigationHelper.isHttpOrHttps("https://www.tiktok.com/"))
        assertEquals(true, WebViewNavigationHelper.isHttpOrHttps("http://example.com/a"))
        assertEquals(false, WebViewNavigationHelper.isHttpOrHttps("javascript:alert(1)"))
        assertEquals(false, WebViewNavigationHelper.isHttpOrHttps("data:text/html,hi"))
        assertEquals(false, WebViewNavigationHelper.isHttpOrHttps("blob:https://example.com/id"))
        assertEquals(false, WebViewNavigationHelper.isHttpOrHttps("about:blank"))
    }
}
