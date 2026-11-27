package com.natam.geminifacil.data

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Conexão WebSocket com a Live API do Gemini (conversa por voz em tempo real). */
class LiveClient(private val apiKey: String, private val listener: Listener) {

    interface Listener {
        fun onReady()
        fun onAudio(pcm: ByteArray)
        fun onInputText(text: String)
        fun onOutputText(text: String)
        fun onInterrupted()
        fun onTurnComplete()
        fun onGoAway()
        /** msg == null quando foi encerrada normalmente. */
        fun onClosed(msg: String?)
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var ws: WebSocket? = null
    @Volatile private var finished = false

    fun connect(model: String, system: String, voice: String) {
        val gen = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put(
                "speechConfig",
                JSONObject().put(
                    "voiceConfig",
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
                )
            )
        val setup = JSONObject()
            .put("model", "models/$model")
            .put("generationConfig", gen)
            .put("inputAudioTranscription", JSONObject())
            .put("outputAudioTranscription", JSONObject())
        if (system.isNotBlank()) {
            setup.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
            )
        }
        val setupMsg = JSONObject().put("setup", setup).toString()

        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=" +
            URLEncoder.encode(apiKey, "UTF-8")

        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(setupMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handle(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handle(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                try {
                    webSocket.close(code, null)
                } catch (_: Exception) {
                }
                if (code == 1000 || code == 1005) finish(null)
                else finish("Conexão encerrada pelo servidor (código $code). ${reason.trim()}".trim())
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code == 1000 || code == 1005) finish(null)
                else finish("Conexão encerrada (código $code). ${reason.trim()}".trim())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val extra = if (response != null) " (HTTP ${response.code})" else ""
                finish("Falha na conexão$extra: ${t.message ?: "sem detalhes"}")
            }
        })
    }

    private fun finish(msg: String?) {
        if (finished) return
        finished = true
        listener.onClosed(msg)
    }

    private fun handle(raw: String) {
        if (finished) return
        val o = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        if (o.has("setupComplete")) listener.onReady()
        if (o.has("goAway")) listener.onGoAway()
        val sc = o.optJSONObject("serverContent") ?: return
        val parts = sc.optJSONObject("modelTurn")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val inline = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
                val data = inline.optString("data")
                if (data.isNotEmpty()) listener.onAudio(Base64.decode(data, Base64.DEFAULT))
            }
        }
        sc.optJSONObject("inputTranscription")?.optString("text")?.let {
            if (it.isNotEmpty()) listener.onInputText(it)
        }
        sc.optJSONObject("outputTranscription")?.optString("text")?.let {
            if (it.isNotEmpty()) listener.onOutputText(it)
        }
        if (sc.optBoolean("interrupted", false)) listener.onInterrupted()
        if (sc.optBoolean("turnComplete", false)) listener.onTurnComplete()
    }

    fun sendAudio(buf: ByteArray, len: Int) {
        val b64 = Base64.encodeToString(buf, 0, len, Base64.NO_WRAP)
        val msg = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject().put("data", b64).put("mimeType", "audio/pcm;rate=16000")
            )
        )
        ws?.send(msg.toString())
    }

    fun sendAudioStreamEnd() {
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("audioStreamEnd", true)).toString())
    }

    fun sendText(text: String) {
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("text", text)).toString())
    }

    fun close() {
        finished = true
        try {
            ws?.close(1000, "fim")
        } catch (_: Exception) {
        }
        ws = null
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
