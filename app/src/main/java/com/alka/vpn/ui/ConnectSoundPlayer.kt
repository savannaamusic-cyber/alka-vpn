package com.alka.vpn.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.alka.vpn.R
import com.alka.vpn.settings.ConnectSound

object ConnectSoundPlayer {
    private var player: MediaPlayer? = null

    fun play(context: Context, sound: ConnectSound) {
        val resId = when (sound) {
            ConnectSound.FOX -> R.raw.sound_fox
            ConnectSound.WOLF -> R.raw.sound_wolf
            ConnectSound.CHIME -> R.raw.sound_chime
            ConnectSound.BELL -> R.raw.sound_bell
            ConnectSound.POP -> R.raw.sound_pop
            ConnectSound.BIRD -> R.raw.sound_bird
            ConnectSound.SUCCESS -> R.raw.sound_success
            ConnectSound.WHISTLE -> R.raw.sound_whistle
            ConnectSound.DRUM -> R.raw.sound_drum
        }
        runCatching {
            player?.release()
            player = MediaPlayer.create(
                context.applicationContext,
                resId,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                0
            )?.apply {
                setOnCompletionListener { it.release() }
                start()
            }
        }
    }
}
