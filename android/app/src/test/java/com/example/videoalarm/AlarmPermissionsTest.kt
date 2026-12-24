package com.example.videoalarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPermissionsTest {
    private val ready = AlarmPermissions(
        exactAlarms = true,
        notifications = true,
        channelEnabled = true,
        highImportance = true,
        fullScreen = true
    )

    @Test fun defaultIsNotificationsOnlyEvenWithAllSystemGrants() {
        assertTrue(ready.canSchedule)
        assertTrue(ready.canNotify)
        assertFalse(ready.lockScreenVideo)
        assertFalse(ready.canShowFullScreen)
        val enabled = ready.copy(lockScreenVideo = true)
        assertTrue(enabled.canShowFullScreen)
        assertFalse(enabled.copy(lockScreenVideo = false).canShowFullScreen)
    }

    @Test fun beforeAndroid14NeverCallsNewApiAndStillRequiresConsent() {
        for (sdk in 26..33) {
            val grant = fullScreenGrant(sdk) { error("No canUseFullScreenIntent() on API $sdk") }
            assertTrue(grant)
            assertFalse(ready.copy(fullScreen = grant).canShowFullScreen)
        }
    }

    @Test fun android14AndLaterObserveRevocationWithoutBlockingNotification() {
        for (sdk in 34..37) {
            val enabled = ready.copy(lockScreenVideo = true, fullScreen = fullScreenGrant(sdk) { true })
            assertTrue(enabled.canShowFullScreen)
            val revoked = enabled.copy(fullScreen = fullScreenGrant(sdk) { false })
            assertFalse(revoked.canShowFullScreen)
            assertTrue(revoked.canNotify)
            assertTrue(revoked.canSchedule)
        }
    }

    @Test fun lowImportanceAllowsNotificationsButNeverFullScreen() {
        val status = ready.copy(lockScreenVideo = true, highImportance = false)
        assertTrue(status.canSchedule)
        assertTrue(status.canNotify)
        assertFalse(status.canShowFullScreen)
    }

    @Test fun blockingEitherAppOrChannelDisablesDelivery() {
        val enabled = ready.copy(lockScreenVideo = true)
        for (blocked in listOf(enabled.copy(notifications = false), enabled.copy(channelEnabled = false))) {
            assertFalse(blocked.canNotify)
            assertFalse(blocked.canSchedule)
            assertFalse(blocked.canShowFullScreen)
        }
    }

    @Test fun missingExactAccessBlocksNewSchedules() {
        assertFalse(ready.copy(exactAlarms = false).canSchedule)
    }

    @Test fun reportSpecificReasonForFallback() {
        val full = ready.copy(lockScreenVideo = true)
        assertTrue("已向系统请求全屏" == full.deliveryReason())
        assertTrue("仅通知" in full.deliveryReason(false))
        assertTrue("未授权" in full.copy(fullScreen = false).deliveryReason())
        assertTrue("重要性不足" in full.copy(highImportance = false).deliveryReason())
        assertTrue("应用锁屏开关关闭" in ready.deliveryReason())
    }

    @Test fun pairRequiresAllIndividualGrants() {
        val ok = ready.copy(lockScreenVideo = true, clockGrant = true, linkHigh = true, linkSilent = true)
        assertTrue(ok.linkBlocker == null)
        listOf(ok.copy(exactAlarms = false), ok.copy(fullScreen = false), ok.copy(notifications = false),
            ok.copy(clockGrant = false), ok.copy(channelEnabled = false), ok.copy(highImportance = false),
            ok.copy(lockScreenVideo = false), ok.copy(newLinks = false), ok.copy(linkHigh = false)
        ).forEach { assertTrue(it.linkBlocker != null) }
    }

    @Test fun disablingNewLinksDoesNotRevokeNormalAlerts() {
        val off = ready.copy(lockScreenVideo = true, newLinks = false, clockGrant = true, linkHigh = true)
        assertTrue(off.canShowFullScreen)
        assertTrue(off.canSchedule)
        assertTrue(off.linkBlocker != null)
    }
}
