package com.quickstart.md3

import com.quickstart.md3.data.AppShortcutItem
import com.quickstart.md3.shizuku.ShizukuManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutDumpParserTest {

    @Test
    fun parsesWeChatAlipayAndUnionPayPersistableBundlesAccurately() {
        val dump = """
            ShortcutInfo {id=launch_type_scan_qrcode, flags=0x85 [DynIc-rStr]
              packageName=com.tencent.mm
              activity=ComponentInfo{com.tencent.mm/com.tencent.mm.ui.LauncherUI}
              shortLabel=扫一扫, resId=0[null]
              longLabel=扫一扫, resId=0[null]
              intents=[Intent { act=com.tencent.mm.ui.ShortCutDispatchAction }/PersistableBundle[{LauncherUI.Shortcut.LaunchType=launch_type_scan_qrcode}]]
            }
            ShortcutInfo {id=1001, flags=0x89 [DynIc-fStr]
              packageName=com.eg.android.AlipayGphone
              activity=ComponentInfo{com.eg.android.AlipayGphone/com.eg.android.AlipayGphone.AlipayLogin}
              shortLabel=扫一扫, resId=0[null]
              longLabel=扫一扫, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW cmp=com.eg.android.AlipayGphone/com.alipay.android.phone.wallet.shortcuts.bridge.ShortcutsLauncherActivity }/PersistableBundle[{KEY_APP_ID=10000007, KEY_SCHEME=alipays://platformapi/startapp?appId=10000007&sourceId=scan3dtouch}]]
            }
            ShortcutInfo {id=id0, flags=0x85 [DynIc-rStr]
              packageName=com.unionpay
              activity=ComponentInfo{com.unionpay/com.unionpay.activity.UPActivityMain}
              shortLabel=扫一扫, resId=0[null]
              longLabel=扫一扫, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW flg=0x4000000 cmp=com.unionpay/.activity.UPActivity3DTouch }/PersistableBundle[{shortcur_extra={"chName":"扫一扫","dest":"/upwallet/scan","shortcutId":"scanCode","type":"native"}}]]
            }
        """.trimIndent()

        val parsed = ShizukuManager.parseShortcutDump(dump, "com.unionpay", "测试")
        assertEquals(3, parsed.size)

        val wx = parsed[0]
        assertEquals("launch_type_scan_qrcode", wx.extras["LauncherUI.Shortcut.LaunchType"])
        assertEquals("com.tencent.mm.ui.ShortCutDispatchAction", wx.action)

        val zfb = parsed[1]
        assertEquals("10000007", zfb.extras["KEY_APP_ID"])
        assertEquals("alipays://platformapi/startapp?appId=10000007&sourceId=scan3dtouch", zfb.extras["KEY_SCHEME"])

        val ysf = parsed[2]
        assertEquals(
            """{"chName":"扫一扫","dest":"/upwallet/scan","shortcutId":"scanCode","type":"native"}""",
            ysf.extras["shortcur_extra"]
        )
    }

    @Test
    fun extractsUnionPayAlipayAndNormalSchemeUris() {
        val unionPayDump = """
            ShortcutInfo {id=id3, flags=0x85 [DynIc-rStr]
              packageName=com.unionpay
              activity=ComponentInfo{com.unionpay/com.unionpay.activity.UPActivityMain}
              shortLabel=更多设置, resId=0[null]
              longLabel=更多设置, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW flg=0x4000000 cmp=com.unionpay/.activity.UPActivity3DTouch }/PersistableBundle[{shortcur_extra={"chName":"更多设置","dest":"rnshortcutsetting","icon":0,"select":"0","type":"rn"}}]]
            }
            ShortcutInfo {id=id2, flags=0x85 [DynIc-rStr]
              packageName=com.unionpay
              activity=ComponentInfo{com.unionpay/com.unionpay.activity.UPActivityMain}
              shortLabel=出行, resId=0[null]
              longLabel=出行, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW flg=0x4000000 cmp=com.unionpay/.activity.UPActivity3DTouch }/PersistableBundle[{shortcur_extra={"chName":"出行","dest":"rnhtmlridingcode","icon":0,"select":"0","type":"rn"}}]]
            }
            ShortcutInfo {id=id1, flags=0x85 [DynIc-rStr]
              packageName=com.unionpay
              activity=ComponentInfo{com.unionpay/com.unionpay.activity.UPActivityMain}
              shortLabel=收付款, resId=0[null]
              longLabel=收付款, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW flg=0x4000000 cmp=com.unionpay/.activity.UPActivity3DTouch }/PersistableBundle[{shortcur_extra={"chName":"收付款","dest":"/up_payment/qrCode","icon":0,"select":"0","type":"native"}}]]
            }
            ShortcutInfo {id=id0, flags=0x85 [DynIc-rStr]
              packageName=com.unionpay
              activity=ComponentInfo{com.unionpay/com.unionpay.activity.UPActivityMain}
              shortLabel=扫一扫, resId=0[null]
              longLabel=扫一扫, resId=0[null]
              intents=[Intent { act=android.intent.action.VIEW flg=0x4000000 cmp=com.unionpay/.activity.UPActivity3DTouch }/PersistableBundle[{shortcur_extra={"chName":"扫一扫","dest":"/upwallet/scan","icon":0,"select":"0","type":"native"}}]]
            }
        """.trimIndent()

        val unionPayItems = ShizukuManager.parseShortcutDump(unionPayDump, "com.unionpay", "云闪付")
            .associateBy { it.id }
        assertEquals(4, unionPayItems.size)
        assertEquals("upwallet://native/scanCode", ShizukuManager.extractSchemeUri(unionPayItems.getValue("id0")))
        assertEquals("upwallet://pay", ShizukuManager.extractSchemeUri(unionPayItems.getValue("id1")))
        assertEquals("upwallet://rn/rnhtmlridingcode", ShizukuManager.extractSchemeUri(unionPayItems.getValue("id2")))
        assertEquals("upwallet://rn/rnshortcutsetting", ShizukuManager.extractSchemeUri(unionPayItems.getValue("id3")))

        val escapedUnionPay = AppShortcutItem(
            id = "id0",
            packageName = "com.unionpay",
            appLabel = "云闪付",
            shortLabel = "扫一扫",
            extras = mapOf("shortcur_extra" to """{"dest":"\/upwallet\/scan","type":"native"}""")
        )
        assertEquals("upwallet://native/scanCode", ShizukuManager.extractSchemeUri(escapedUnionPay))

        val alipay = AppShortcutItem(
            id = "1001",
            packageName = "com.eg.android.AlipayGphone",
            appLabel = "支付宝",
            shortLabel = "扫一扫",
            extras = mapOf(
                "KEY_APP_ID" to "10000007",
                "KEY_SCHEME" to "alipays://platformapi/startapp?appId=10000007&sourceId=scan3dtouch"
            )
        )
        assertEquals(
            "alipays://platformapi/startapp?appId=10000007&sourceId=scan3dtouch",
            ShizukuManager.extractSchemeUri(alipay)
        )

        val wechat = AppShortcutItem(
            id = "launch_type_scan_qrcode",
            packageName = "com.tencent.mm",
            appLabel = "微信",
            shortLabel = "扫一扫",
            action = "com.tencent.mm.ui.ShortCutDispatchAction",
            extras = mapOf("LauncherUI.Shortcut.LaunchType" to "launch_type_scan_qrcode")
        )
        assertNull(ShizukuManager.extractSchemeUri(wechat))
    }
}
