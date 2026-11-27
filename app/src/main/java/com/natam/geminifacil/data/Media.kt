package com.natam.geminifacil.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun Context.copyText(label: String, text: String) {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** Toca áudio PCM 16 bits mono (formato que o Gemini TTS devolve). */
object PcmPlayer {
    private var track: AudioTrack? = null

    fun play(pcm: ByteArray, rate: Int) {
        stop()
        if (pcm.isEmpty()) return
        val t = AudioTrack.Builder()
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
            .setBufferSizeInBytes(pcm.size)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        t.write(pcm, 0, pcm.size)
        t.play()
        track = t
    }

    fun stop() {
        val t = track ?: return
        try {
            t.stop()
        } catch (_: Exception) {
        }
        t.release()
        track = null
    }
}

object MediaSaver {

    private fun save(
        ctx: Context,
        collection: Uri,
        name: String,
        mime: String,
        relativePath: String,
        writer: (OutputStream) -> Unit
    ): Uri? {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                resolver.delete(uri, null, null)
                null
            } else {
                out.use { writer(it) }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri
            }
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            null
        }
    }

    fun saveImage(ctx: Context, bytes: ByteArray, mime: String): Uri? {
        val ext = if (mime.contains("jpeg") || mime.contains("jpg")) "jpg" else "png"
        return save(
            ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            "gemini_${System.currentTimeMillis()}.$ext", mime, "Pictures/GeminiFacil"
        ) { it.write(bytes) }
    }

    fun saveWav(ctx: Context, pcm: ByteArray, rate: Int): Uri? {
        return save(
            ctx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            "gemini_voz_${System.currentTimeMillis()}.wav", "audio/wav", "Music/GeminiFacil"
        ) { it.write(wavBytes(pcm, rate)) }
    }

    fun saveVideo(ctx: Context, file: File): Uri? {
        return save(
            ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            "gemini_video_${System.currentTimeMillis()}.mp4", "video/mp4", "Movies/GeminiFacil"
        ) { out -> file.inputStream().use { it.copyTo(out) } }
    }

    private fun wavBytes(pcm: ByteArray, rate: Int): ByteArray {
        val channels = 1
        val bits = 16
        val byteRate = rate * channels * bits / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(rate)
        header.putInt(byteRate)
        header.putShort((channels * bits / 8).toShort())
        header.putShort(bits.toShort())
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        val out = ByteArrayOutputStream(44 + pcm.size)
        out.write(header.array())
        out.write(pcm)
        return out.toByteArray()
    }
}
