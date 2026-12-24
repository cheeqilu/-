package com.example.videoalarm

import android.content.ContentResolver
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException

val daysList_en
= listOf(R.string.Sunday_en,R.string.Monday_en,R.string.Tuesday_en,R.string.Wednesday_en,R.string.Thursday_en,R.string.Friday_en,R.string.Saturday_en)

val daysList_en2
= listOf(R.string.Sunday_en2,R.string.Monday_en2,R.string.Tuesday_en2,R.string.Wednesday_en2,R.string.Thursday_en2,R.string.Friday_en2,R.string.Saturday_en2)


// Private to this installation. Never treat a provider's display name as a path.
fun localVideo(context: Context, name: String): File =
    VideoFiles.resolve(context.noBackupFilesDir, name)

suspend fun importVideo(context: Context, uri: Uri, file: File): Boolean {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val resolver = context.contentResolver
    require(resolver.getType(uri)?.startsWith("video/") == true)
    val job = currentCoroutineContext()
    val stream = resolver.openInputStream(uri) ?: throw IOException("Cannot read selection")
    stream.use { input ->
        file.outputStream().buffered().use { out ->
            VideoFiles.copy(input, out) { job.ensureActive() }
        }
    }
    val metadata = MediaMetadataRetriever()
    try {
        metadata.setDataSource(file.path)
        require(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
        require((metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 0)
        return metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
    } finally {
        metadata.release()
    }
}
