package com.natam.geminifacil.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.natam.geminifacil.AppViewModel
import com.natam.geminifacil.ModelSession
import com.natam.geminifacil.data.GeminiModel
import com.natam.geminifacil.data.VOZES
import com.natam.geminifacil.data.copyText
import java.util.Locale

// ---------- Texto / conversa ----------

@Composable
fun ChatSection(vm: AppViewModel, model: GeminiModel, s: ModelSession) {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var showOpts by remember { mutableStateOf(false) }
    var system by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(s.messages.size) {
        if (s.messages.isNotEmpty()) listState.animateScrollToItem(s.messages.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (s.messages.isEmpty()) {
                item { Text("Escreva uma mensagem abaixo para conversar com ${model.displayName}.") }
            }
            itemsIndexed(s.messages) { i, m ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (m.fromUser) "Você:" else "Gemini:", fontWeight = FontWeight.Bold)
                    val live = if (!m.fromUser && i == s.messages.lastIndex) {
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    } else {
                        Modifier
                    }
                    Text(m.text, modifier = live)
                    if (!m.fromUser) {
                        TextButton(onClick = {
                            ctx.copyText("Resposta do Gemini", m.text)
                            s.notice = "Resposta copiada."
                        }) { Text("Copiar resposta") }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusArea(vm, s)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showOpts = !showOpts }) {
                    Text(if (showOpts) "Fechar opções" else "Opções")
                }
                OutlinedButton(onClick = { vm.newChat(model) }) { Text("Nova conversa") }
            }
            if (showOpts) {
                OutlinedTextField(
                    value = system,
                    onValueChange = { system = it },
                    label = { Text("Instruções para o modelo (opcional)") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                ToggleRow("Pesquisar no Google para embasar a resposta", search) { search = it }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Mensagem") },
                    maxLines = 6,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val t = input.trim()
                        input = ""
                        vm.sendChat(model, t, system.trim(), search)
                    },
                    enabled = input.isNotBlank() && !s.busy
                ) { Text("Enviar") }
            }
        }
    }
}

// ---------- Imagens ----------

@Composable
fun ImageSection(vm: AppViewModel, model: GeminiModel, s: ModelSession) {
    var prompt by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("1") }
    val isImagen = "predict" in model.methods

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Descreva a imagem que você quer gerar.")
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Descrição da imagem") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        if (isImagen) {
            OutlinedTextField(
                value = count,
                onValueChange = { count = it.filter { c -> c.isDigit() }.take(1) },
                label = { Text("Quantidade de imagens (1 a 4)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Button(
            onClick = { vm.generateImages(model, prompt.trim(), (count.toIntOrNull() ?: 1).coerceIn(1, 4)) },
            enabled = prompt.isNotBlank() && !s.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Gerar imagem") }
        StatusArea(vm, s)
        if (s.outputText.isNotBlank()) Text(s.outputText)
        s.images.forEachIndexed { i, img ->
            val bmp = remember(img) {
                BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size)?.asImageBitmap()
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Imagem gerada ${i + 1}. Descrição pedida: ${s.lastPrompt}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedButton(
                onClick = { vm.saveImage(s, img) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Salvar imagem ${i + 1} na galeria") }
        }
    }
}

// ---------- Voz ----------

@Composable
fun TtsSection(vm: AppViewModel, model: GeminiModel, s: ModelSession) {
    var text by remember { mutableStateOf("") }
    var voice by remember { mutableStateOf("Kore") }
    var expanded by remember { mutableStateOf(false) }
    val voiceDesc = VOZES.firstOrNull { it.first == voice }?.second.orEmpty()

    DisposableEffect(Unit) {
        onDispose { vm.stopAudio() }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Escreva o texto que a voz vai falar. Dica: dá para pedir o jeito de falar, por exemplo \"Diga com alegria: bom dia!\".")
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Texto para falar") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Voz escolhida: $voice ($voiceDesc). Toque para trocar")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VOZES.forEach { (name, desc) ->
                DropdownMenuItem(
                    text = { Text("$name ($desc)") },
                    onClick = {
                        voice = name
                        expanded = false
                    }
                )
            }
        }
        Button(
            onClick = { vm.generateSpeech(model, text.trim(), voice) },
            enabled = text.isNotBlank() && !s.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Gerar e ouvir") }
        StatusArea(vm, s)
        if (s.audio != null) {
            OutlinedButton(onClick = { vm.playAudio(s) }, modifier = Modifier.fillMaxWidth()) { Text("Ouvir de novo") }
            OutlinedButton(onClick = { vm.stopAudio() }, modifier = Modifier.fillMaxWidth()) { Text("Parar áudio") }
            OutlinedButton(onClick = { vm.saveAudio(s) }, modifier = Modifier.fillMaxWidth()) {
                Text("Salvar como arquivo WAV")
            }
        }
    }
}

// ---------- Vídeo ----------

@Composable
fun VideoSection(vm: AppViewModel, model: GeminiModel, s: ModelSession) {
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Descreva o vídeo que você quer gerar. A geração costuma levar de 1 a 6 minutos. " +
                "Mantenha o app aberto enquanto espera. Esses modelos geralmente exigem uma conta com cobrança ativada no Google."
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Descrição do vídeo") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { vm.generateVideo(model, prompt.trim()) },
            enabled = prompt.isNotBlank() && !s.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Gerar vídeo") }
        StatusArea(vm, s)
        val uri = s.videoUri
        if (uri != null) {
            OutlinedButton(
                onClick = {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(intent, "Abrir vídeo"))
                    } catch (_: ActivityNotFoundException) {
                        s.notice = "Não encontrei um app para abrir o vídeo. Ele está na galeria, pasta Movies/GeminiFacil."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Abrir o vídeo") }
        }
    }
}

// ---------- Embeddings ----------

@Composable
fun EmbedSection(vm: AppViewModel, model: GeminiModel, s: ModelSession) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Escreva um texto para transformar em vetor numérico (embedding).")
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Texto") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { vm.embed(model, text.trim()) },
            enabled = text.isNotBlank() && !s.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Gerar embedding") }
        StatusArea(vm, s)
        val values = s.embedding
        if (values != null) {
            val primeiros = values.take(8).joinToString(", ") { String.format(Locale.US, "%.4f", it) }
            Text("Dimensões: ${values.size}. Primeiros valores: $primeiros")
            OutlinedButton(
                onClick = {
                    ctx.copyText("Embedding", values.joinToString(", "))
                    s.notice = "Vetor completo copiado."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copiar o vetor completo") }
        }
    }
}

// ---------- Aviso ----------

@Composable
fun InfoSection(text: String) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(text)
    }
}

// ---------- Conversa ao vivo ----------

@Composable
fun LiveSection(vm: AppViewModel, model: GeminiModel) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val live = vm.live
    var system by remember { mutableStateOf("Converse em português do Brasil, de forma natural e objetiva.") }
    var voice by remember { mutableStateOf("Kore") }
    var expanded by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val voiceDesc = VOZES.firstOrNull { it.first == voice }?.second.orEmpty()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startLive(model, system.trim(), voice)
        else live.error = "Sem permissão para usar o microfone. Libere nas configurações do aparelho para conversar ao vivo."
    }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            vm.stopLive()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!live.active) {
            Text(
                "Conversa por voz em tempo real: você fala e o modelo responde falando. " +
                    "Use fones de ouvido para o microfone não captar a voz do modelo nem a do leitor de tela."
            )
            OutlinedTextField(
                value = system,
                onValueChange = { system = it },
                label = { Text("Instruções para o modelo (opcional)") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Voz do modelo: $voice ($voiceDesc). Toque para trocar")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                VOZES.forEach { (name, desc) ->
                    DropdownMenuItem(
                        text = { Text("$name ($desc)") },
                        onClick = {
                            voice = name
                            expanded = false
                        }
                    )
                }
            }
            Button(
                onClick = {
                    live.error = null
                    val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) vm.startLive(model, system.trim(), voice)
                    else launcher.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Iniciar conversa ao vivo") }
        } else {
            Button(onClick = { vm.stopLive() }, modifier = Modifier.fillMaxWidth()) {
                Text("Encerrar conversa")
            }
            if (live.connected) {
                OutlinedButton(onClick = { vm.toggleLiveMute() }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (live.muted) "Ativar o microfone" else "Silenciar o microfone")
                }
            }
        }

        if (live.status.isNotBlank()) {
            Text(live.status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        val err = live.error
        if (err != null) {
            Text(
                "Erro: $err",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            )
        }

        if (live.connected) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Digitar uma mensagem (opcional)") },
                    maxLines = 4,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val t = text.trim()
                        text = ""
                        vm.sendLiveText(t)
                    },
                    enabled = text.isNotBlank()
                ) { Text("Enviar") }
            }
        }

        if (live.lines.isNotEmpty()) {
            Text("Transcrição da conversa", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics {
                heading()
            })
            live.lines.forEach { l ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (l.fromUser) "Você:" else "Gemini:", fontWeight = FontWeight.Bold)
                    Text(l.text)
                }
            }
        }
    }
}
