package com.example.videoalarm.alarmSystem

import org.junit.Assert.*
import org.junit.Test

class WakeDeliveryTest {
    @Test fun onlyConfirmedModel() {
        assertTrue(WakeDelivery.affected("V2453A"))
        assertFalse(WakeDelivery.affected("V2453"))
        assertFalse(WakeDelivery.affected("Pixel 8"))
    }
    @Test fun monotonicClockUsesOnlyTimeRemaining() {
        assertEquals(44000L, WakeDelivery.deadline(1_000_000, 12000, 1_030_000))
        assertEquals(44000L, WakeDelivery.deadline(1_010_000, 22000, 1_030_000))
    }
    @Test fun repeatedDeliverySameOccurrenceIsNotNew() {
        assertTrue(WakeDelivery.fresh(0, 17000))
        assertFalse(WakeDelivery.fresh(17000, 17000))
        assertTrue(WakeDelivery.fresh(17000, 17000 + 86400000))
    }
}
