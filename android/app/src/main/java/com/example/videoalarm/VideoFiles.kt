package com.example.videoalarm

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

object VideoFiles {
    const val LIMIT = 256L * 1024 * 1024
    private val safeName = Regex("[a-f0-9]{32}[.]video")

    fun newName() = UUID.randomUUID().toString().replace("-", "") + ".video"

    fun resolve(directory: File, name: String): File {
        require(safeName.matches(name))
        return File(directory, name)
    }

    fun copy(input: InputStream, output: OutputStream, limit: Long = LIMIT, checkActive: () -> Unit = {}) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            checkActive()
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0)
            total += n
            require(total <= limit) { "Video exceeds import limit" }
            output.write(buffer, 0, n)
        }
        require(total > 0) { "Empty video" }
    }
}
