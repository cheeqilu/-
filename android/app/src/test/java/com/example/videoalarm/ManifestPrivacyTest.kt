package com.example.videoalarm

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

/** Checks source declarations only. Also inspect the merged release APK before distribution. */
class ManifestPrivacyTest {
    private val androidNamespace = "http://schemas.android.com/apk/res/android"
    private val doc = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(
        generateSequence(File("").absoluteFile) { it.parentFile }
            .flatMap { sequenceOf(File(it, "src/main/AndroidManifest.xml"), File(it, "app/src/main/AndroidManifest.xml")) }
            .first { it.isFile }
    )

    private fun all(tag: String): List<Element> {
        val nodes = doc.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun Element.attr(name: String) = getAttributeNS(androidNamespace, name)

    @Test fun onlyLauncherExposed() {
        val components = listOf("activity", "activity-alias", "service", "receiver", "provider").flatMap(::all)
        assertEquals(listOf(".MainActivity"), components.filter { it.attr("exported") != "false" }.map { it.attr("name") })
        assertTrue(components.any { it.attr("name") == ".alarmSystem.AlarmRestoreReceiver" })
        assertTrue(components.any { it.attr("name") == ".alarmSystem.AlarmReceiver" })
    }

    @Test fun privatePlaybackRequiresRuntimeOptIn() {
        val playback = all("activity").single { it.attr("name") == ".FullScreenActivity" }
        assertNotEquals("true", playback.attr("showWhenLocked"))
        assertNotEquals("true", playback.attr("turnScreenOn"))
        assertEquals("true", playback.attr("excludeFromRecents"))
        assertEquals("false", all("application").single().attr("allowBackup"))
    }

    @Test fun onlyPrivateAlarmWindowCanWakeTheScreen() {
        val locked = all("activity").filter { it.attr("showWhenLocked") == "true" || it.attr("turnScreenOn") == "true" }.single()
        assertEquals(".LockScreenAlarmActivity", locked.attr("name"))
        for (key in listOf("showWhenLocked", "turnScreenOn", "excludeFromRecents")) assertEquals("true", locked.attr(key))
        assertEquals("false", locked.attr("exported"))
    }

    @Test fun countdownIsAPrivateShortService() {
        val timer = all("service").single { it.attr("name") == ".trial.TrialTimerService" }
        assertEquals("false", timer.attr("exported"))
        assertEquals("shortService", timer.attr("foregroundServiceType"))
    }

    @Test fun permissionAllowlistForOfflineBuild() {
        val grants = all("uses-permission").filter {
            it.getAttributeNS("http://schemas.android.com/tools", "node") != "remove"
        }.map { it.attr("name") }.toSet()
        assertEquals(
            setOf("POST_NOTIFICATIONS", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT",
                "RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "FOREGROUND_SERVICE").map { "android.permission.$it" }.toSet() + "com.android.alarm.permission.SET_ALARM",
            grants
        )
    }
}
