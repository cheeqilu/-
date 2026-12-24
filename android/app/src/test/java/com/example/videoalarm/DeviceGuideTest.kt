package com.example.videoalarm

import org.junit.Assert.*
import org.junit.Test

class DeviceGuideTest {
    @Test fun mapsEachApiLevelToItsVersionAndRelevantPermissions() {
        val expected = listOf("8.0", "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16", "17")
        for ((index, version) in expected.withIndex()) {
            val sdk = 26 + index
            val guide = DeviceGuide.detect("Google", "Google", "Pixel 8", sdk)
            assertEquals("Android $version", guide.androidVersion)
            assertEquals(sdk >= 34, guide.versionHint.contains("全屏提醒"))
            assertEquals(sdk == 33, guide.versionHint.contains("通知权限和精确闹钟权限"))
            assertEquals(sdk == 31 || sdk == 32, guide.versionHint.contains("闹钟和提醒"))
            assertEquals(sdk < 31, guide.versionHint.contains("无需单独申请"))
        }
        for (sdk in listOf(25, 38)) {
            assertEquals("Android API $sdk", DeviceGuide.detect("", "", "", sdk).androidVersion)
        }
    }

    @Test fun specificBrandWinsOverParentAndCasingDoesNotMatter() {
        val pairs = listOf(
            Triple(" Redmi ", "Xiaomi", "Redmi"), Triple("poco", "XIAOMI", "POCO"),
            Triple("OnePlus", "OPPO", "一加"), Triple("realme", "OPPO", "realme"),
            Triple("iQOO", "vivo", "iQOO"), Triple("honor", "Huawei", "荣耀"),
            Triple("Unknown", "samsung", "三星"), Triple(null, "华为", "华为"),
            Triple("vivo", "", "vivo"), Triple("OPPO", null, "OPPO"),
            Triple("XIAOMI", "", "小米")
        )
        for ((brand, maker, expected) in pairs) {
            val guide = DeviceGuide.detect(brand, maker, "1234", 35)
            assertEquals(expected, guide.brand)
            assertTrue(guide.steps.size in 2..3)
            assertTrue(guide.disclaimer.contains("路径仅供参考"))
        }
    }

    @Test fun distinguishesKnownSubbrandsAndFoldablesFromModelText() {
        fun guide(brand: String, model: String) = DeviceGuide.detect(brand, brand, model, 35)
        assertTrue(guide("Xiaomi", "Redmi 13C").steps.any { "后台自启动" in it })
        assertEquals("POCO", guide("Xiaomi", "POCO X5").brand)
        assertEquals("iQOO", guide("vivo", "iQOO 12").brand)
        assertEquals("一加", guide("OPPO", "OnePlus 12").brand)
        assertEquals("荣耀", guide("Huawei", "HONOR 20").brand)
        assertEquals("Google Pixel 8", guide("Google", "Pixel 8").deviceLabel)
        assertEquals("Google", guide("Google", "Nexus").brand)
        assertTrue(guide("Samsung", "Galaxy Z Fold5").steps.any { "折叠屏" in it })
        assertFalse(guide("Samsung", "Galaxy S21").steps.any { "折叠屏" in it })
    }

    @Test fun unknownDevicesGetGenericHelpWithoutGuessingFromPartialMatches() {
        val missing = DeviceGuide.detect(null, " UNKNOWN ", "", 29)
        assertEquals("其他品牌", missing.deviceLabel)
        val other = DeviceGuide.detect("NotSamsung", "unknown", "SM-F123", 34)
        assertEquals(missing.steps, other.steps)
        assertFalse(other.steps.any { "深度休眠" in it })
        val cleaned = DeviceGuide.detect("ACME", "", "Phone\u202E\n  1", 34)
        assertEquals("Phone 1", cleaned.model)
        assertEquals("ACME · Phone 1", cleaned.deviceLabel)
    }

    @Test fun v2453aShowsLockSpecificChecks() {
        val model = DeviceGuide.detect("vivo", "vivo", "V2453A", 35)
        assertTrue(model.deviceLabel.contains("iQOO Z10 Turbo Pro"))
        assertTrue(model.steps.any { "后台弹出界面" in it })
    }
}
