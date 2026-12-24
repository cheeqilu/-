package com.example.videoalarm

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class VideoFilesTest {
    @Test fun freshCopiesNeverUseSourceName() {
        val dir = File("private")
        val names = List(100) { VideoFiles.newName() }
        assertEquals(names.size, names.distinct().size)
        names.forEach { assertEquals(dir, VideoFiles.resolve(dir, it).parentFile) }
    }

    @Test fun disallowAbsoluteAndRelativePaths() {
        val valid = VideoFiles.newName()
        for (name in listOf("", "../$valid", "/$valid", "file://$valid", "C:\$valid", "$valid.mp4")) {
            assertThrows(IllegalArgumentException::class.java) { VideoFiles.resolve(File("private"), name) }
        }
    }

    @Test fun copyAtLimitIsByteExactAcrossBuffers() {
        val bytes = ByteArray(130_000) { it.toByte() }
        val output = ByteArrayOutputStream()
        VideoFiles.copy(bytes.inputStream(), output, bytes.size.toLong())
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test fun rejectsEmptyAndOversize() {
        for (length in listOf(0, 6, 120_000)) {
            val output = ByteArrayOutputStream()
            assertThrows(IllegalArgumentException::class.java) {
                VideoFiles.copy(ByteArray(length).inputStream(), output, 5L)
            }
            assertTrue(output.size() <= 5)
        }
    }

    @Test fun cancellationStopsCopy() {
        val output = ByteArrayOutputStream()
        assertThrows(IllegalStateException::class.java) {
            VideoFiles.copy(byteArrayOf(1).inputStream(), output) { error("cancelled") }
        }
        assertEquals(0, output.size())
    }
}
