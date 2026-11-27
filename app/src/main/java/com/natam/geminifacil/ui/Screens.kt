package com.natam.geminifacil.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.natam.geminifacil.AppViewModel
import com.natam.geminifacil.ModelSession
import com.natam.geminifacil.Screen
import com.natam.geminifacil.data.Category
import com.natam.geminifacil.data.GeminiModel

// ---------- Peças comuns ----------

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) { Text("Voltar") }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        actions()
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun StatusArea(vm: AppViewModel, s: ModelSession) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.busy) {
            Text(
                s.status.ifBlank { "Trabalhando…" },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            OutlinedButton(onClick = { vm.cancel(s) }) { Text("Cancelar") }
        }
        val err = s.error
        if (err != null) {
            Text(
                "Erro: $err",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            )
        }
        if (s.notice.isNotBlank()) {
            Text(s.notice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

// ---------- Raiz ----------

@Composable
fun AppRoot(vm: AppViewModel) {
    val screen = vm.screen
    BackHandler(enabled = screen is Screen.ModelList) { vm.back() }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            when (screen) {
                Screen.Key -> KeyScreen(vm)
                Screen.Categories -> CategoriesScreen(vm)
                is Screen.ModelList -> CategoryScreen(vm, screen.category)
            }
        }
    }
}

// ---------- Chave ----------

@Composable
fun KeyScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Heading("Gemini Fácil")
        Text(
            "Cole abaixo a chave da API do Gemini. Você só faz isso uma vez: " +
                "a chave fica guardada com criptografia no seu aparelho e nunca é mostrada de novo."
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Chave da API do Gemini") },
            singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        ToggleRow("Mostrar a chave enquanto digito", show) { show = it }
        Button(
            onClick = { vm.validateAndSave(key) },
            enabled = !vm.loading && key.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Salvar e continuar") }
        if (vm.loading) {
            Text(
                "Verificando a chave e carregando os modelos…",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        val msg = vm.message
        if (msg != null) {
            Text(
                msg,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            )
        }
        Text("Ainda não tem uma chave? Ela é gratuita e se cria na página do Google AI Studio (só para gerar a chave).")
        OutlinedButton(
            onClick = {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                } catch (_: Exception) {
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Abrir a página para criar a chave") }
    }
}

// ---------- Categorias ----------

@Composable
fun CategoriesScreen(vm: AppViewModel) {
    var confirmForget by remember { mutableStateOf(false) }
    val grouped = vm.models.groupBy { it.category }

    Column(modifier = Modifier.fillMaxSize()) {
        Heading("Gemini Fácil: categorias de modelos", Modifier.padding(16.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (vm.loading) {
                item {
                    Text(
                        "Carregando modelos…",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            val msg = vm.message
            if (msg != null) {
                item {
                    Text(
                        msg,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                    )
                }
            }
            if (!vm.loading && vm.models.isEmpty() && msg == null) {
                item { Text("Nenhum modelo encontrado. Toque em atualizar a lista.") }
            }
            items(Category.entries.filter { (grouped[it]?.size ?: 0) > 0 }) { cat ->
                val n = grouped[cat]?.size ?: 0
                Card(onClick = { vm.openCategory(cat) }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${cat.titulo}: ${if (n == 1) "1 modelo" else "$n modelos"}",
                            fontWeight = FontWeight.Bold
                        )
                        Text(cat.descricao, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(
                        onClick = { vm.loadModels() },
                        enabled = !vm.loading,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Atualizar a lista de modelos") }
                    OutlinedButton(
                        onClick = { confirmForget = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Apagar a chave salva e trocar de chave") }
                }
            }
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Apagar a chave?") },
            text = { Text("A chave salva será apagada deste aparelho e você precisará colar uma chave de novo.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    vm.forgetKey()
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancelar") } }
        )
    }
}

// ---------- Categoria: escolha do modelo em pop-up + uso ----------

private fun detailsText(m: GeminiModel): String {
    val sb = StringBuilder()
    sb.append("Nome: ").append(m.displayName).append("\n")
    sb.append("Identificador: ").append(m.id).append("\n")
    if (m.version.isNotBlank()) sb.append("Versão: ").append(m.version).append("\n")
    sb.append("Categoria: ").append(m.category.titulo).append("\n")
    if (m.inputTokenLimit > 0) sb.append("Limite de entrada: ").append(m.inputTokenLimit).append(" tokens\n")
    if (m.outputTokenLimit > 0) sb.append("Limite de saída: ").append(m.outputTokenLimit).append(" tokens\n")
    if (m.methods.isNotEmpty()) sb.append("Funções da API: ").append(m.methods.joinToString(", ")).append("\n")
    if (m.description.isNotBlank()) sb.append("\n").append(m.description)
    return sb.toString()
}

@Composable
fun CategoryScreen(vm: AppViewModel, category: Category) {
    val all = vm.models.filter { it.category == category }
    val model = all.firstOrNull { it.id == vm.selectedIds[category] } ?: all.firstOrNull()
    var expanded by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopBar(category.titulo, onBack = { vm.back() })
        if (model == null) {
            Text("Nenhum modelo nesta categoria.", modifier = Modifier.padding(16.dp))
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Modelo escolhido: ${model.displayName}. Toque para trocar (${all.size} modelos)")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    all.forEach { m ->
                        DropdownMenuItem(
                            text = { Text(m.displayName) },
                            onClick = {
                                vm.selectModel(category, m.id)
                                expanded = false
                            }
                        )
                    }
                }
                TextButton(onClick = { showDetails = true }) { Text("Detalhes do modelo") }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                key(model.id) { ModelBody(vm, model) }
            }
        }
    }

    if (showDetails && model != null) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Detalhes do modelo") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(detailsText(model)) } },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("Fechar") } }
        )
    }
}

@Composable
private fun ModelBody(vm: AppViewModel, model: GeminiModel) {
    val s = vm.session(model.id)
    when (model.category) {
        Category.TEXTO -> ChatSection(vm, model, s)
        Category.IMAGEM -> ImageSection(vm, model, s)
        Category.VOZ -> TtsSection(vm, model, s)
        Category.VIDEO -> VideoSection(vm, model, s)
        Category.EMBEDDING -> EmbedSection(vm, model, s)
        Category.AO_VIVO -> LiveSection(vm, model)
        Category.OUTROS -> InfoSection(
            "Este app ainda não sabe usar este tipo de modelo. " +
                "Toque em Detalhes do modelo para ver o que ele oferece."
        )
    }
}
