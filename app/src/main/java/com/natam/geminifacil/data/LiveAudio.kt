package com.natam.geminifacil.data

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Capta o microfone a 16 kHz mono PCM 16 bits, com cancelamento de eco quando o aparelho tem. */
class LiveMic(private val onChunk: (ByteArray, Int) -> Unit) {
    @Volatile private var running = false
    private var rec: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min, 3200)
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            throw IllegalStateException("Não consegui abrir o microfone.")
        }
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(r.audioSessionId)?.also { it.enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(r.audioSessionId)?.also { it.enabled = true }
            }
        } catch (_: Exception) {
        }
        rec = r
        running = true
        r.startRecording()
        thread = Thread {
            val buf = ByteArray(1280)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) onChunk(buf, n) else if (n < 0) break
            }
        }.also { it.start() }
    }

    fun stop() {
        running = false
        try {
            rec?.stop()
        } catch (_: Exception) {
        }
        try {
            aec?.release()
            ns?.release()
        } catch (_: Exception) {
        }
        rec?.release()
        rec = null
        aec = null
        ns = null
        thread = null
    }
}

/** Toca em fluxo o áudio PCM 16 bits mono (24 kHz) devolvido pela Live API. */
class LivePlayer(rate: Int = 24000) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = true
    private val track: AudioTrack
    private val thread: Thread

    init {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(min, rate))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        thread = Thread {
            while (running) {
                val b = try {
                    queue.poll(200, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    null
                } ?: continue
                try {
                    track.write(b, 0, b.size)
                } catch (_: Exception) {
                }
            }
        }.also { it.start() }
    }

    fun write(pcm: ByteArray) {
        if (running) queue.offer(pcm)
    }

    /** Descarta o que ainda não foi tocado (quando o usuário interrompe o modelo). */
    fun flush() {
        queue.clear()
        try {
            track.pause()
            track.flush()
            track.play()
        } catch (_: Exception) {
        }
    }

    fun release() {
        running = false
        queue.clear()
        thread.interrupt()
        try {
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }
}
