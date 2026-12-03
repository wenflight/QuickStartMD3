package com.quickstart.md3

import com.quickstart.md3.data.AppRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkUriNormalizerTest {

    @Test
    fun preservesExplicitSchemes() {
        val dingtalk = "dingtalk://dingtalkclient/page/link?url=https://attend.dingtalk.com/attend/index.html"
        assertEquals(dingtalk, AppRepository.normalizeBookmarkUri(dingtalk))
        assertEquals("https://example.com", AppRepository.normalizeBookmarkUri("https://example.com"))
        assertEquals("http://localhost:8080/test", AppRepository.normalizeBookmarkUri("http://localhost:8080/test"))
        assertEquals("alipays://platformapi/startapp?appId=10000007", AppRepository.normalizeBookmarkUri("alipays://platformapi/startapp?appId=10000007"))
        assertEquals("weixin://scanqrcode", AppRepository.normalizeBookmarkUri("weixin://scanqrcode"))
        assertEquals("mailto:test@example.com", AppRepository.normalizeBookmarkUri("mailto:test@example.com"))
        assertEquals("tel:10086", AppRepository.normalizeBookmarkUri("tel:10086"))
    }

    @Test
    fun prependsHttpsForPlainHostsAndTrimsWhitespace() {
        assertEquals("https://www.baidu.com", AppRepository.normalizeBookmarkUri("  www.baidu.com  "))
        assertEquals("https://github.com/wenflight", AppRepository.normalizeBookmarkUri("github.com/wenflight"))
        assertEquals("https://example.com:8080/path", AppRepository.normalizeBookmarkUri("example.com:8080/path"))
        assertEquals("", AppRepository.normalizeBookmarkUri("   "))
    }
}
