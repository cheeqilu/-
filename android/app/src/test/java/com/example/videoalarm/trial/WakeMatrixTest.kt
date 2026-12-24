package com.example.videoalarm.trial

import com.example.videoalarm.DeviceGuide
import com.example.videoalarm.AlarmPermissions
import com.example.videoalarm.fullScreenGrant
import com.example.videoalarm.alarmSystem.WakeDelivery
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Synthetic build fields. No claim that the combination runs on physical hardware. */
@RunWith(Parameterized::class)
class WakeMatrixTest(private val sdk: Int, private val brand: String, private val model: String,
                     private val expected: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "api{0}-{1}-{2}")
        fun cases(): List<Array<Any>> = (26..37).flatMap { sdk ->
            listOf(
                Triple("Xiaomi","Phone","小米"), Triple("Redmi","Redmi 13C","Redmi"),
                Triple("POCO","Phone","POCO"), Triple("OPPO","Phone","OPPO"),
                Triple("OnePlus","Phone","一加"), Triple("realme","Phone","realme"),
                Triple("vivo","Phone","vivo"), Triple("iQOO","V2453A","iQOO"),
                Triple("iQOO","Phone","iQOO"), Triple("Huawei","Phone","华为"),
                Triple("HONOR","Phone","荣耀"), Triple("Samsung","Galaxy Z Fold5","三星"),
                Triple("Google","Pixel 8","Google Pixel"), Triple("unknown","unknown","其他品牌")
            ).map { (brand, model, name) -> arrayOf<Any>(sdk, brand, model, name) }
        }
    }
    @Test fun routeByObservedResultsNotByBrand() {
        val guide = DeviceGuide.detect(brand, brand, model, sdk)
        assertEquals(expected, guide.brand)
        assertEquals(sdk >= 34, guide.versionHint.contains("全屏提醒"))
        assertEquals(model == "V2453A", WakeDelivery.affected(model))
        var queried = false
        val full = fullScreenGrant(sdk) { queried = true; false }
        assertEquals(sdk >= 34, queried)
        val access = AlarmPermissions(true, true, true, true, full, true, true, true, true, true)
        assertEquals(sdk < 34, access.linkBlocker == null)
        val regular = TrialState.new(-2, 0, 0, 0).copy(locked = true, allowVideo = true,
            playDelay = 500, stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH)
        val pass = WakeProfile().update(regular, true, true, 45000)
        assertEquals(WakeResult.STANDARD_OK, pass.result)
        assertFalse(pass.enabled)
        val fail = pass.update(regular.copy(token = -3, feedback = Feedback.AFTER_WAKE), true, true, 60000)
        assertEquals(WakeResult.TRY_LINK, fail.result)
        assertFalse(fail.enabled)
        val trial = TrialState.new(-4, 0, 0, 0, clockAt = 120000, quietClock = true)
            .copy(locked = true, allowVideo = true, playDelay = 500, stage = TrialStage.AUTO_PLAY,
                feedback = Feedback.BOTH, clockResult = ClockResult.WOKE_QUIET)
        val ready = fail.update(trial, true, true, 140000)
            .update(trial.copy(token = -5), true, true, 145000)
        assertTrue(ready.canEnable)
        assertEquals(sdk < 34, ready.choose(true, access.linkBlocker == null).enabled)
        assertTrue(ready.choose(true, access.copy(fullScreen = true).linkBlocker == null).enabled)
    }
}
