package com.example.videoalarm.trial

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class WakeProfileTest {
    private val base = WakeProfile()
    private val standard = TrialState.new(-6, 0, 0, 0).copy(locked = true, allowVideo = true,
        stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH, playDelay = 1300)
    private val linked = TrialState.new(-7, 0, 0, 0, clockAt = 120000, quietClock = true).copy(
        locked = true, allowVideo = true, stage = TrialStage.AUTO_PLAY, feedback = Feedback.BOTH,
        clockResult = ClockResult.WOKE_QUIET, playDelay = 900)
    private fun WakeProfile.record(state: TrialState) = update(state, true, true, state.dueElapsed + 30000)
    private val one = base.record(linked)
    private val two = one.record(linked.copy(token = -8))

    @Test fun delayBoundarySeparatesStandardFromLinkAdvice() {
        assertEquals(WakeResult.STANDARD_OK, base.record(standard.copy(playDelay = 10000)).result)
        assertEquals(WakeResult.TRY_LINK, base.record(standard.copy(playDelay = 10001)).result)
        assertEquals(WakeResult.TRY_LINK, base.record(standard.copy(feedback = Feedback.AFTER_WAKE)).result)
        assertEquals(WakeResult.TRY_LINK, base.record(standard.copy(stage = TrialStage.WAITING,
            locked = false, playDelay = -1, feedback = Feedback.NO_ALERT)).result)
    }
    @Test fun manualUnlockAfterDelayedDeliveryCanRecommendButNeverEnable() {
        val late = standard.copy(stage = TrialStage.UNLOCKED_PLAY, feedback = Feedback.AFTER_WAKE, locked = false)
        val verdict = base.record(late)
        assertEquals(WakeResult.TRY_LINK, verdict.result)
        assertFalse(verdict.choose(true, true).enabled)
    }
    @Test fun exclusionsCannotActivateLink() {
        for (other in listOf(linked.copy(source = 3), linked.copy(foreground = true),
                linked.copy(clockAt = 115000), linked.copy(quietClock = false), linked.copy(feedback = Feedback.NONE))) {
            assertEquals(base, base.record(other))
        }
        assertEquals(base, base.update(linked, false, true, 121000))
        assertEquals(base, base.update(linked, true, true, 119999))
        assertEquals(base, base.update(linked, true, true, 2000000))
    }
    @Test fun doNotBlameSchedulerForMissingPermissionsOrBrokenVideo() {
        for (other in listOf(standard.copy(stage = TrialStage.BLOCKED), standard.copy(allowVideo = false),
            standard.copy(stage = TrialStage.FAILED), standard.copy(feedback = Feedback.VIDEO_ONLY),
            standard.copy(stage = TrialStage.UNLOCKED_PLAY))) {
            assertEquals(WakeResult.CHECK_SETTINGS, base.record(other).result)
        }
        assertEquals(WakeResult.CHECK_SETTINGS, one.update(linked.copy(token = -9), true, false, 130000).result)
    }
    @Test fun twoDifferentPassesThenExplicitChoice() {
        assertFalse(one.canEnable)
        assertFalse(one.choose(true, true).enabled)
        assertEquals(one, one.record(linked))
        assertTrue(two.canEnable)
        assertFalse(two.enabled)
        assertFalse(two.choose(true, false).enabled)
        val on = two.choose(true, true)
        assertTrue(on.enabled)
        assertFalse(on.choose(false, true).enabled)
        assertFalse(on.record(standard).enabled)
    }
    @Test fun incompleteSecondRoundResetsStreak() {
        for (bad in listOf(linked.copy(clockResult = ClockResult.WOKE), linked.copy(locked = false),
                linked.copy(playDelay = 11000), linked.copy(stage = TrialStage.MANUAL_PLAY),
                linked.copy(feedback = Feedback.AFTER_WAKE), linked.copy(feedback = Feedback.SOUND_ONLY))) {
            val failed = one.record(bad.copy(token = -9))
            assertEquals(WakeResult.LINK_FAIL, failed.result)
            assertFalse(failed.enabled)
            assertEquals(0, failed.passes)
        }
    }
    @Test fun neverSuggestWrongDateDuplicateOrUnconfirmedLink() {
        val on = two.choose(true, true)
        fun ask(mode: WakeProfile = on, valid: Boolean = true, pending: Boolean = false, time: Long = 60000L) =
            offerLink(mode, valid, pending, time, 0L, ZoneOffset.UTC)
        assertTrue(ask())
        assertFalse(ask(two))
        assertFalse(ask(valid = false))
        assertFalse(ask(pending = true))
        assertFalse(ask(time = 86460000L))
        assertFalse(ask(time = 0L))
    }
    @Test fun fiveMinuteTestUsesSameAlarmRulesWithoutForegroundService() {
        val slow = TrialState.new(-10, 0, 0, 0, longTest = true)
        assertEquals(300, slow.remaining(0))
        assertFalse(slow.canStartTimer(-10, 0))
        assertFalse(slow.due(-10, 30000, 30000))
        assertTrue(slow.due(-10, 300000, 300000))
        assertThrows(IllegalArgumentException::class.java) { TrialState.new(-4, 0, 0, 0, foreground = true, longTest = true) }
        assertThrows(IllegalArgumentException::class.java) { TrialState.new(-4, 0, 0, 0, clockAt = 120000, longTest = true) }
    }
}
