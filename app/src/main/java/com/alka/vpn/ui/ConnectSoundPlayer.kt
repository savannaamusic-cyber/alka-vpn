package com.alka.vpn.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.alka.vpn.settings.ConnectSound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object ConnectSoundPlayer {
    private var track: AudioTrack? = null

    fun play(context: Context, sound: ConnectSound) {
        val notes = when (sound) {
            ConnectSound.FOX -> listOf(880.0 to 0.12, 1174.0 to 0.12, 1568.0 to 0.22)
            ConnectSound.WOLF -> listOf(392.0 to 0.35, 523.0 to 0.45, 659.0 to 0.6)
            ConnectSound.CHIME -> listOf(1318.0 to 0.5)
            ConnectSound.BELL -> listOf(1046.0 to 0.7)
            ConnectSound.POP -> listOf(660.0 to 0.09)
            ConnectSound.BIRD -> listOf(2093.0 to 0.09, 2637.0 to 0.09, 2093.0 to 0.14)
            ConnectSound.SUCCESS -> listOf(523.0 to 0.12, 659.0 to 0.12, 784.0 to 0.25)
            ConnectSound.WHISTLE -> listOf(1568.0 to 0.18, 2093.0 to 0.28)
            ConnectSound.DRUM -> listOf(98.0 to 0.18, 98.0 to 0.25)
        }
        playNotes(notes, sound)
    }

    fun playDisconnect() {
        playNotes(listOf(987.0 to 0.14, 659.0 to 0.22), null)
    }

    private fun playNotes(notes: List<Pair<Double, Double>>, sound: ConnectSound?) {
        runCatching {
            val rate = 44100
            val total = notes.sumOf { (it.second * rate).toInt() }
            val samples = ShortArray(total)
            var offset = 0
            for ((freq, seconds) in notes) {
                val count = (seconds * rate).toInt()
                for (i in 0 until count) {
                    val t = i.toDouble() / rate
                    val glide = if (sound == ConnectSound.WOLF || sound == ConnectSound.FOX) {
                        1.0 + 0.25 * sin(PI * i / count)
                    } else 1.0
                    val envelope = exp(-3.0 * i / count)
                    val value = sin(2 * PI * freq * glide * t) * envelope
                    samples[offset + i] = (value * 26000).toInt().toShort()
                }
                offset += count
            }
            track?.release()
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
                .apply {
                    write(samples, 0, samples.size)
                    play()
                }
        }
    }
}
