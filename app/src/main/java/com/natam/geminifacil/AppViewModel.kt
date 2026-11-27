package com.natam.geminifacil

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.natam.geminifacil.data.AudioResult
import com.natam.geminifacil.data.Category
import com.natam.geminifacil.data.ChatMsg
import com.natam.geminifacil.data.GenImage
import com.natam.geminifacil.data.LiveClient
import com.natam.geminifacil.data.LiveMic
import com.natam.geminifacil.data.LivePlayer
import com.natam.geminifacil.data.GeminiApi
import com.natam.geminifacil.data.GeminiException
import com.natam.geminifacil.data.GeminiModel
import com.natam.geminifacil.data.MediaSaver
import com.natam.geminifacil.data.PcmPlayer
import com.natam.geminifacil.data.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed interface Screen {
    data object Key : Screen
    data object Categories : Screen
    data class ModelList(val category: Category) : Screen
}

/** Estado de uso de um modelo (conversa, imagens geradas, áudio etc.). */
class ModelSession {
    val messages = mutableStateListOf<ChatMsg>()
    val images = mutableStateListOf<GenImage>()
    var lastPrompt by mutableStateOf("")
    var outputText by mutableStateOf("")
    var audio by mutableStateOf<AudioResult?>(null)
    var videoUri by mutableStateOf<Uri?>(null)
    var embedding by mutableStateOf<List<Double>?>(null)
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf("")
    var job: Job? = null
}

class LiveLine(val fromUser: Boolean) {
    var text by mutableStateOf("")
    var closed = false
}

class LiveState {
    val lines = mutableStateListOf<LiveLine>()
    var active by mutableStateOf(false)
    var connected by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var status by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
}

class AppViewModel(
    private val store: SecureKeyStore,
    private val appContext: Context
) : ViewModel() {

    var screen by mutableStateOf<Screen>(Screen.Categories)
        private set
    var models by mutableStateOf<List<GeminiModel>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    val selectedIds = mutableStateMapOf<Category, String>()

    private var apiKey: String? = null
    private val sessions = HashMap<String, ModelSession>()

    init {
        val saved = store.getKey()
        apiKey = saved
        if (saved.isNullOrBlank()) {
            screen = Screen.Key
        } else {
            loadModels()
        }
    }

    private fun api(): GeminiApi? = apiKey?.let { GeminiApi(it) }

    fun session(id: String): ModelSession = sessions.getOrPut(id) { ModelSession() }

    // ---------- Chave e lista de modelos ----------

    fun validateAndSave(rawKey: String) {
        val key = rawKey.trim()
        if (key.isEmpty()) {
            message = "Cole a chave da API primeiro."
            return
        }
        loading = true
        message = null
        viewModelScope.launch {
            try {
                val list = GeminiApi(key).listModels()
                store.saveKey(key)
                apiKey = key
                models = list
                screen = Screen.Categories
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiException) {
                message = e.message
            } catch (e: Exception) {
                message = "Erro inesperado: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    fun loadModels() {
        val a = api() ?: return
        loading = true
        message = null
        viewModelScope.launch {
            try {
                models = a.listModels()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiException) {
                message = e.message
            } catch (e: Exception) {
                message = "Erro inesperado: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    fun forgetKey() {
        stopLive()
        PcmPlayer.stop()
        sessions.values.forEach { it.job?.cancel() }
        sessions.clear()
        store.clear()
        apiKey = null
        models = emptyList()
        message = null
        screen = Screen.Key
    }

    // ---------- Navegação ----------

    fun openCategory(c: Category) {
        screen = Screen.ModelList(c)
    }

    fun selectModel(category: Category, id: String) {
        selectedIds[category] = id
    }

    fun back() {
        if (screen is Screen.ModelList) screen = Screen.Categories
    }

    // ---------- Execução ----------

    private fun run(s: ModelSession, block: suspend () -> Unit) {
        s.job?.cancel()
        s.busy = true
        s.error = null
        s.notice = ""
        s.job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiException) {
                s.error = e.message
            } catch (e: Exception) {
                s.error = "Erro inesperado: ${e.message}"
            } finally {
                s.busy = false
                s.status = ""
            }
        }
    }

    fun cancel(s: ModelSession) {
        s.job?.cancel()
        s.busy = false
        s.status = ""
        s.notice = "Cancelado."
    }

    fun sendChat(model: GeminiModel, text: String, system: String, search: Boolean) {
        val a = api() ?: return
        val s = session(model.id)
        s.messages.add(ChatMsg(true, text))
        val history = s.messages.toList()
        run(s) {
            s.status = "Pensando…"
            val reply = a.chat(model.id, history, system, search)
            s.messages.add(ChatMsg(false, reply))
        }
    }

    fun newChat(model: GeminiModel) {
        val s = session(model.id)
        s.job?.cancel()
        s.messages.clear()
        s.busy = false
        s.error = null
        s.notice = "Nova conversa iniciada."
    }

    fun generateImages(model: GeminiModel, prompt: String, count: Int) {
        val a = api() ?: return
        val s = session(model.id)
        run(s) {
            s.status = "Gerando imagem…"
            val r = a.images(model, prompt, count)
            s.images.clear()
            s.images.addAll(r.images)
            s.outputText = r.text
            s.lastPrompt = prompt
            s.notice = if (r.images.size == 1) "Imagem gerada." else "${r.images.size} imagens geradas."
        }
    }

    fun saveImage(s: ModelSession, img: GenImage) {
        val uri = MediaSaver.saveImage(appContext, img.bytes, img.mime)
        s.notice = if (uri != null) "Imagem salva na galeria, pasta Pictures/GeminiFacil."
        else "Não consegui salvar a imagem."
    }

    fun generateSpeech(model: GeminiModel, text: String, voice: String) {
        val a = api() ?: return
        val s = session(model.id)
        run(s) {
            s.status = "Gerando voz…"
            val audio = a.speech(model.id, text, voice)
            s.audio = audio
            s.notice = "Voz gerada. Tocando."
            PcmPlayer.play(audio.pcm, audio.rate)
        }
    }

    fun playAudio(s: ModelSession) {
        val audio = s.audio ?: return
        PcmPlayer.play(audio.pcm, audio.rate)
    }

    fun stopAudio() {
        PcmPlayer.stop()
    }

    fun saveAudio(s: ModelSession) {
        val audio = s.audio ?: return
        val uri = MediaSaver.saveWav(appContext, audio.pcm, audio.rate)
        s.notice = if (uri != null) "Áudio salvo em Music/GeminiFacil." else "Não consegui salvar o áudio."
    }

    fun embed(model: GeminiModel, text: String) {
        val a = api() ?: return
        val s = session(model.id)
        run(s) {
            s.status = "Gerando embedding…"
            val r = a.embed(model.id, text)
            s.embedding = r.values
            s.notice = "Embedding gerado com ${r.values.size} dimensões."
        }
    }

    fun generateVideo(model: GeminiModel, prompt: String) {
        val a = api() ?: return
        val s = session(model.id)
        s.videoUri = null
        run(s) {
            s.status = "Enviando o pedido de vídeo…"
            val op = a.startVideo(model.id, prompt)
            s.status = "Gerando o vídeo. Isso pode levar alguns minutos."
            val started = System.currentTimeMillis()
            var lastAnnounce = 0L
            var url: String? = null
            while (url == null) {
                delay(10_000)
                val secs = (System.currentTimeMillis() - started) / 1000
                if (secs > 900) throw GeminiException("Tempo esgotado esperando o vídeo (15 minutos).")
                url = a.pollVideo(op)
                if (url == null && secs / 30 != lastAnnounce) {
                    lastAnnounce = secs / 30
                    s.status = "Ainda gerando o vídeo… ${secs / 60} min ${secs % 60} s"
                }
            }
            s.status = "Baixando o vídeo…"
            val file = File(appContext.cacheDir, "video_${System.currentTimeMillis()}.mp4")
            try {
                a.download(url!!, file)
                val uri = MediaSaver.saveVideo(appContext, file)
                s.videoUri = uri
                s.notice = if (uri != null) "Vídeo pronto e salvo em Movies/GeminiFacil."
                else "O vídeo foi baixado, mas não consegui salvar na galeria."
            } finally {
                file.delete()
            }
        }
    }

    // ---------- Conversa ao vivo ----------

    val live = LiveState()
    private var liveClient: LiveClient? = null
    private var liveMic: LiveMic? = null
    private var livePlayer: LivePlayer? = null

    private fun addLiveText(fromUser: Boolean, text: String) {
        val last = live.lines.lastOrNull()
        if (last != null && last.fromUser == fromUser && !last.closed) {
            last.text += text
        } else {
            val l = LiveLine(fromUser)
            l.text = text
            live.lines.add(l)
        }
    }

    private fun cleanupLive() {
        try {
            liveMic?.stop()
        } catch (_: Exception) {
        }
        liveMic = null
        try {
            livePlayer?.release()
        } catch (_: Exception) {
        }
        livePlayer = null
        liveClient = null
        live.active = false
        live.connected = false
    }

    fun startLive(model: GeminiModel, system: String, voice: String) {
        val key = apiKey ?: return
        if (live.active) return
        live.lines.clear()
        live.error = null
        live.muted = false
        live.active = true
        live.connected = false
        live.status = "Conectando…"
        livePlayer = LivePlayer()
        lateinit var client: LiveClient
        client = LiveClient(key, object : LiveClient.Listener {
            private fun main(block: () -> Unit) {
                viewModelScope.launch(Dispatchers.Main) {
                    if (liveClient === client) block()
                }
            }

            override fun onReady() = main {
                try {
                    val mic = LiveMic { buf, len ->
                        if (!live.muted) client.sendAudio(buf, len)
                    }
                    mic.start()
                    liveMic = mic
                    live.connected = true
                    live.status = "Conectado. Pode falar."
                } catch (e: Exception) {
                    val msg = e.message ?: "Falha ao abrir o microfone."
                    client.close()
                    cleanupLive()
                    live.status = ""
                    live.error = msg
                }
            }

            override fun onAudio(pcm: ByteArray) {
                if (liveClient === client) livePlayer?.write(pcm)
            }

            override fun onInputText(text: String) = main { addLiveText(true, text) }

            override fun onOutputText(text: String) = main { addLiveText(false, text) }

            override fun onInterrupted() {
                if (liveClient === client) livePlayer?.flush()
            }

            override fun onTurnComplete() = main {
                live.lines.lastOrNull()?.closed = true
            }

            override fun onGoAway() = main {
                live.status = "O servidor vai encerrar esta sessão em instantes. Inicie outra conversa depois."
            }

            override fun onClosed(msg: String?) = main {
                cleanupLive()
                if (msg == null) {
                    live.status = "Conversa encerrada."
                } else {
                    live.status = ""
                    live.error = msg
                }
            }
        })
        liveClient = client
        client.connect(model.id, system, voice)
    }

    fun stopLive() {
        val c = liveClient
        if (c == null) {
            cleanupLive()
            return
        }
        liveClient = null
        c.close()
        cleanupLive()
        live.status = "Conversa encerrada."
    }

    fun toggleLiveMute() {
        val c = liveClient ?: return
        live.muted = !live.muted
        if (live.muted) {
            c.sendAudioStreamEnd()
            live.status = "Microfone silenciado."
        } else {
            live.status = "Microfone ativo."
        }
    }

    fun sendLiveText(text: String) {
        val c = liveClient ?: return
        if (!live.connected) return
        val l = LiveLine(true)
        l.text = text
        l.closed = true
        live.lines.add(l)
        c.sendText(text)
    }

    override fun onCleared() {
        stopLive()
        PcmPlayer.stop()
        super.onCleared()
    }

    companion object {
        fun factory(store: SecureKeyStore, appContext: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AppViewModel(store, appContext) as T
            }
    }
}
