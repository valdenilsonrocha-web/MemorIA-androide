package com.memoria.mobile.ui.chart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MedicalInformation
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.memoria.mobile.data.remote.ChartProfessional
import com.memoria.mobile.ui.common.MemoriaSnackbar
import com.memoria.mobile.ui.common.SectionCard
import com.memoria.mobile.ui.common.errorToast
import com.memoria.mobile.ui.common.repoViewModel
import com.memoria.mobile.ui.home.InlinePageTitle

/**
 * "Médicos e Enfermeiros": o paciente gera o código que libera o seu prontuário de
 * medicamentos, vê quem tem acesso e quem consultou, e encerra o acesso quando quiser.
 */
@Composable
fun ChartAccessScreen() {
    val vm = repoViewModel { ChartAccessViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var toRevoke by remember { mutableStateOf<ChartProfessional?>(null) }

    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }
    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(errorToast(it)); vm.clearError() }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) { MemoriaSnackbar(it) } }) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            InlinePageTitle(
                "Médicos e Enfermeiros",
                subtitle = "Libere o seu prontuário de medicamentos para quem cuida de você.",
                topTrim = 16.dp,
            )
            NewCodeCard(state, vm)
            SectionCard("Quem tem acesso", icon = Icons.Filled.VerifiedUser) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        state.loading -> CenteredText("Carregando…")
                        state.professionals.isEmpty() -> CenteredText("Ninguém tem acesso ao seu prontuário.")
                    }
                    state.professionals.forEachIndexed { index, professional ->
                        if (index > 0) HorizontalDivider()
                        ProfessionalItem(professional, onRevoke = { toRevoke = professional })
                    }
                }
            }
            if (state.recent.isNotEmpty()) {
                SectionCard("Últimas consultas ao prontuário", icon = Icons.Filled.History) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.recent.take(20).forEach { access ->
                            Text(
                                "${chartDateTime(access.at)} · ${access.name} ${chartActionLabel(access.action)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }

    toRevoke?.let { professional ->
        AlertDialog(
            onDismissRequest = { toRevoke = null },
            title = { Text("Encerrar o acesso?") },
            text = { Text("${professional.name} não poderá mais ver o seu prontuário.") },
            confirmButton = {
                TextButton(onClick = { vm.revoke(professional); toRevoke = null }) { Text("Encerrar") }
            },
            dismissButton = { TextButton(onClick = { toRevoke = null }) { Text("Voltar") } },
        )
    }
}

@Composable
private fun NewCodeCard(state: ChartAccessUiState, vm: ChartAccessViewModel) {
    SectionCard("Liberar o prontuário", icon = Icons.Filled.MedicalInformation) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CenteredText(
                "O profissional verá seus medicamentos, o que você tomou e quando, sinais vitais, peso, " +
                    "cuidados, sono, humor, consultas, receitas e cuidadores. Você pode encerrar o acesso a qualquer momento.",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = state.consent, role = Role.Checkbox, onValueChange = vm::onConsent),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(checked = state.consent, onCheckedChange = null)
                Text("Autorizo a consulta dos meus dados de saúde.", Modifier.weight(1f))
            }
            Button(
                onClick = vm::generate,
                enabled = state.consent && !state.generating,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(if (state.generating) "Gerando…" else "Gerar código", fontSize = 18.sp, textAlign = TextAlign.Center)
            }
            state.code?.let { code ->
                Text(
                    code.code,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        // Letra por letra, para o leitor de ecrã não tentar ler uma palavra.
                        .semantics { contentDescription = "Código " + code.code.toList().joinToString(" ") },
                )
                CenteredText("Mostre este código na consulta. Ele vale até ${chartTime(code.expiresAt)} e serve para um profissional.")
                CenteredText("O profissional entra em ${state.portalUrl}")
            }
        }
    }
}

@Composable
private fun ProfessionalItem(professional: ChartProfessional, onRevoke: () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(professional.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
        CenteredText(chartCouncilLabel(professional))
        CenteredText("Acesso desde ${chartDateTime(professional.grantedAt)}")
        CenteredText(
            professional.lastAccessAt?.let { "Consultou em ${chartDateTime(it)}" } ?: "Ainda não consultou",
        )
        OutlinedButton(onClick = onRevoke, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Encerrar acesso", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun CenteredText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
