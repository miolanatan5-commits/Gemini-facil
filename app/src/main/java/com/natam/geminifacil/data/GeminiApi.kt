package com.natam.geminifacil.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class GeminiException(message: String, val code: Int = 0) : Exception(message)

private val sharedClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
}

class GeminiApi(private val apiKey: String) {

    private val base = "https://generativelanguage.googleapis.com/v1beta"
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    // ---------- HTTP ----------

    private fun parseError(body: String, code: Int): String {
        val msg = try {
            JSONObject(body).optJSONObject("error")?.optString("message")
        } catch (e: Exception) {
            null
        }
        val texto = if (msg.isNullOrBlank()) body.take(300) else msg
        val dica = when {
            texto.contains("API key", ignoreCase = true) -> " Verifique se a chave da API está correta."
            code == 401 || code == 403 -> " Sem permissão: confira a chave e se o seu plano libera este modelo."
            code == 429 -> " Limite de uso atingido. Tente de novo daqui a pouco."
            else -> ""
        }
        return "Erro $code: $texto$dica"
    }

    private suspend fun execute(req: Request): String = withContext(Dispatchers.IO) {
        try {
            sharedClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw GeminiException(parseError(body, resp.code), resp.code)
                body
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: IOException) {
            throw GeminiException("Falha de conexão ou tempo esgotado: ${e.message ?: "sem detalhes"}")
        }
    }

    private suspend fun get(pathOrUrl: String): String {
        val url = if (pathOrUrl.startsWith("http")) pathOrUrl else "$base/$pathOrUrl"
        return execute(Request.Builder().url(url).header("x-goog-api-key", apiKey).get().build())
    }

    private suspend fun post(path: String, body: JSONObject): String {
        return execute(
            Request.Builder()
                .url("$base/$path")
                .header("x-goog-api-key", apiKey)
                .post(body.toString().toRequestBody(jsonType))
                .build()
        )
    }

    private fun textPart(text: String): JSONObject = JSONObject().put("text", text)

    // ---------- Lista de modelos ----------

    suspend fun listModels(): List<GeminiModel> {
        val out = mutableListOf<GeminiModel>()
        var token: String? = null
        var pages = 0
        do {
            var path = "models?pageSize=1000"
            if (token != null) path += "&pageToken=" + URLEncoder.encode(token, "UTF-8")
            val root = JSONObject(get(path))
            val arr = root.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("name").removePrefix("models/")
                    if (id.isEmpty()) continue
                    val methodsArr = o.optJSONArray("supportedGenerationMethods")
                    val methods = mutableListOf<String>()
                    if (methodsArr != null) {
                        for (j in 0 until methodsArr.length()) methods.add(methodsArr.getString(j))
                    }
                    out.add(
                        GeminiModel(
                            id = id,
                            displayName = o.optString("displayName").ifBlank { id },
                            description = o.optString("description"),
                            inputTokenLimit = o.optInt("inputTokenLimit", 0),
                            outputTokenLimit = o.optInt("outputTokenLimit", 0),
                            methods = methods,
                            version = o.optString("version"),
                            category = classify(id, methods)
                        )
                    )
                }
            }
            token = root.optString("nextPageToken").ifBlank { null }
            pages++
        } while (token != null && pages < 10)
        return out.sortedWith(compareBy({ it.category.ordinal }, { it.displayName.lowercase() }))
    }

    // ---------- Texto / conversa ----------

    suspend fun chat(model: String, history: List<ChatMsg>, system: String, search: Boolean): String {
        val contents = JSONArray()
        for (m in history) {
            contents.put(
                JSONObject()
                    .put("role", if (m.fromUser) "user" else "model")
                    .put("parts", JSONArray().put(textPart(m.text)))
            )
        }
        val body = JSONObject().put("contents", contents)
        if (system.isNotBlank()) {
            body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(textPart(system))))
        }
        if (search) {
            body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        return extractText(post("models/$model:generateContent", body))
    }

    private fun firstCandidate(root: JSONObject): JSONObject {
        val cands = root.optJSONArray("candidates")
        if (cands == null || cands.length() == 0) {
            val reason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            throw GeminiException(
                if (reason.isNotEmpty()) "O pedido foi bloqueado pelo modelo (motivo: $reason)."
                else "O modelo não devolveu nenhuma resposta."
            )
        }
        return cands.getJSONObject(0)
    }

    private fun extractText(json: String): String {
        val cand = firstCandidate(JSONObject(json))
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.optBoolean("thought", false)) continue
                if (p.has("text")) sb.append(p.getString("text"))
            }
        }
        if (sb.isBlank()) {
            throw GeminiException("Resposta vazia (motivo: ${cand.optString("finishReason", "desconhecido")}).")
        }
        val chunks = cand.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        if (chunks != null && chunks.length() > 0) {
            sb.append("\n\nFontes:")
            for (i in 0 until chunks.length()) {
                val web = chunks.getJSONObject(i).optJSONObject("web") ?: continue
                sb.append("\n- ").append(web.optString("title")).append(" (").append(web.optString("uri")).append(")")
            }
        }
        return sb.toString()
    }

    // ---------- Imagens ----------

    suspend fun images(model: GeminiModel, prompt: String, count: Int): ImageResult {
        return if ("predict" in model.methods) imagen(model.id, prompt, count) else geminiImage(model.id, prompt)
    }

    private suspend fun imagen(model: String, prompt: String, count: Int): ImageResult {
        val body = JSONObject()
            .put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
            .put("parameters", JSONObject().put("sampleCount", count))
        val root = JSONObject(post("models/$model:predict", body))
        val preds = root.optJSONArray("predictions")
        val list = mutableListOf<GenImage>()
        if (preds != null) {
            for (i in 0 until preds.length()) {
                val p = preds.getJSONObject(i)
                val data = p.optString("bytesBase64Encoded")
                if (data.isNotEmpty()) {
                    list.add(GenImage(Base64.decode(data, Base64.DEFAULT), p.optString("mimeType", "image/png")))
                }
            }
        }
        if (list.isEmpty()) {
            throw GeminiException("Nenhuma imagem foi gerada (pode ter sido bloqueada pelos filtros de segurança).")
        }
        return ImageResult("", list)
    }

    private suspend fun geminiImage(model: String, prompt: String): ImageResult {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(textPart(prompt)))))
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            )
        val root = JSONObject(post("models/$model:generateContent", body))
        val cand = firstCandidate(root)
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        val text = StringBuilder()
        val list = mutableListOf<GenImage>()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("text")) text.append(p.getString("text"))
                val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                if (inline != null) {
                    val data = inline.optString("data")
                    if (data.isNotEmpty()) {
                        val mime = inline.optString("mimeType").ifBlank { inline.optString("mime_type", "image/png") }
                        list.add(GenImage(Base64.decode(data, Base64.DEFAULT), mime))
                    }
                }
            }
        }
        if (list.isEmpty()) {
            throw GeminiException(
                "O modelo não devolveu imagem. " +
                    if (text.isNotBlank()) "Ele respondeu: $text" else "Tente descrever de outro jeito."
            )
        }
        return ImageResult(text.toString(), list)
    }

    // ---------- Voz ----------

    suspend fun speech(model: String, text: String, voice: String): AudioResult {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(textPart(text)))))
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
                        )
                    )
            )
        val root = JSONObject(post("models/$model:generateContent", body))
        val cand = firstCandidate(root)
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val inline = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
                val data = inline.optString("data")
                if (data.isEmpty()) continue
                val mime = inline.optString("mimeType")
                val rate = Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toIntOrNull() ?: 24000
                return AudioResult(Base64.decode(data, Base64.DEFAULT), rate)
            }
        }
        throw GeminiException("O modelo não devolveu áudio (motivo: ${cand.optString("finishReason", "desconhecido")}).")
    }

    // ---------- Embeddings ----------

    suspend fun embed(model: String, text: String): EmbeddingResult {
        val body = JSONObject()
            .put("content", JSONObject().put("parts", JSONArray().put(textPart(text))))
        val root = JSONObject(post("models/$model:embedContent", body))
        val arr = root.optJSONObject("embedding")?.optJSONArray("values")
            ?: throw GeminiException("O modelo não devolveu o vetor.")
        val values = ArrayList<Double>(arr.length())
        for (i in 0 until arr.length()) values.add(arr.getDouble(i))
        return EmbeddingResult(values)
    }

    // ---------- Vídeo ----------

    /** Inicia a geração e devolve o nome da operação para acompanhar. */
    suspend fun startVideo(model: String, prompt: String): String {
        val body = JSONObject()
            .put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
        val root = JSONObject(post("models/$model:predictLongRunning", body))
        val name = root.optString("name")
        if (name.isEmpty()) throw GeminiException("A API não devolveu o identificador do vídeo.")
        return name
    }

    /** Devolve o endereço do vídeo se já estiver pronto, ou null se ainda estiver gerando. */
    suspend fun pollVideo(operation: String): String? {
        val root = JSONObject(get(operation))
        if (!root.optBoolean("done", false)) return null
        val err = root.optJSONObject("error")
        if (err != null) throw GeminiException("Falha ao gerar o vídeo: ${err.optString("message")}")
        val resp = root.optJSONObject("response")
        val gen = resp?.optJSONObject("generateVideoResponse")
        val samples = gen?.optJSONArray("generatedSamples")
        val uri = samples?.optJSONObject(0)?.optJSONObject("video")?.optString("uri").orEmpty()
        if (uri.isEmpty()) {
            val filtered = gen?.optJSONArray("raiMediaFilteredReasons")
            val motivo = if (filtered != null && filtered.length() > 0) filtered.optString(0) else "sem detalhes"
            throw GeminiException("Nenhum vídeo foi gerado (pode ter sido bloqueado pelos filtros): $motivo")
        }
        return uri
    }

    suspend fun download(url: String, dest: File) {
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).header("x-goog-api-key", apiKey).get().build()
            try {
                sharedClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw GeminiException("Falha ao baixar o vídeo (código ${resp.code}).", resp.code)
                    }
                    val b = resp.body ?: throw GeminiException("O download do vídeo veio vazio.")
                    b.byteStream().use { input ->
                        dest.outputStream().use { out -> input.copyTo(out) }
                    }
                }
            } catch (e: GeminiException) {
                throw e
            } catch (e: IOException) {
                throw GeminiException("Falha ao baixar o vídeo: ${e.message ?: "sem detalhes"}")
            }
        }
    }
}
