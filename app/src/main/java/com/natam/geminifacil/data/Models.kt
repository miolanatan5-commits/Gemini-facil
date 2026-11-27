package com.natam.geminifacil.data

enum class Category(val titulo: String, val descricao: String) {
    TEXTO("Texto e conversa", "Modelos para conversar, escrever, programar, analisar e pesquisar."),
    IMAGEM("Geração de imagens", "Modelos que criam imagens a partir de uma descrição."),
    VOZ("Voz (texto para fala)", "Modelos que transformam texto em voz, com várias vozes à escolha."),
    VIDEO("Geração de vídeo", "Modelos que criam vídeos a partir de uma descrição. Podem levar vários minutos."),
    EMBEDDING("Embeddings", "Modelos que transformam texto em vetores numéricos, usados em busca e comparação."),
    AO_VIVO("Áudio ao vivo (Live)", "Conversa por voz em tempo real: você fala no microfone e o modelo responde falando."),
    OUTROS("Outros", "Modelos que não se encaixam nas outras categorias.")
}

data class GeminiModel(
    val id: String,
    val displayName: String,
    val description: String,
    val inputTokenLimit: Int,
    val outputTokenLimit: Int,
    val methods: List<String>,
    val version: String,
    val category: Category
)

class ChatMsg(val fromUser: Boolean, val text: String)

class GenImage(val bytes: ByteArray, val mime: String)

class ImageResult(val text: String, val images: List<GenImage>)

class AudioResult(val pcm: ByteArray, val rate: Int)

class EmbeddingResult(val values: List<Double>)

fun classify(id: String, methods: List<String>): Category {
    val n = id.lowercase()
    return when {
        "bidiGenerateContent" in methods || "live" in n || "native-audio" in n -> Category.AO_VIVO
        "embedContent" in methods || "embedText" in methods || "embedding" in n -> Category.EMBEDDING
        n.startsWith("veo") -> Category.VIDEO
        "tts" in n -> Category.VOZ
        n.startsWith("imagen") || ("image" in n && "generateContent" in methods) -> Category.IMAGEM
        "generateContent" in methods -> Category.TEXTO
        else -> Category.OUTROS
    }
}

val VOZES: List<Pair<String, String>> = listOf(
    "Kore" to "Firme", "Puck" to "Animada", "Zephyr" to "Brilhante", "Charon" to "Informativa",
    "Fenrir" to "Empolgada", "Leda" to "Jovem", "Orus" to "Firme", "Aoede" to "Leve",
    "Callirrhoe" to "Tranquila", "Autonoe" to "Brilhante", "Enceladus" to "Soprosa", "Iapetus" to "Clara",
    "Umbriel" to "Descontraída", "Algieba" to "Suave", "Despina" to "Suave", "Erinome" to "Clara",
    "Algenib" to "Grave", "Rasalgethi" to "Informativa", "Laomedeia" to "Animada", "Achernar" to "Suave",
    "Alnilam" to "Firme", "Schedar" to "Uniforme", "Gacrux" to "Madura", "Pulcherrima" to "Direta",
    "Achird" to "Amigável", "Zubenelgenubi" to "Casual", "Vindemiatrix" to "Gentil", "Sadachbia" to "Vivaz",
    "Sadaltager" to "Conhecedora", "Sulafat" to "Calorosa"
)
