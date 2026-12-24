package com.example.videoalarm.di

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.qualifiers.ApplicationContext

@Module
@InstallIn(ViewModelComponent::class)
object PlayerModule {

    @Provides
    fun providesPlayer(@ApplicationContext context: Context) : Player {
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_ALARM)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // ExoPlayer's built-in focus manager supports media/game, not USAGE_ALARM.
        return ExoPlayer.Builder(context).setAudioAttributes(audio, false).build()
    }

}
