package com.memoria.mobile.ui.plans

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.memoria.mobile.BuildConfig
import com.memoria.mobile.R
import com.memoria.mobile.ui.common.PageTitle
import com.memoria.mobile.ui.common.systemViewModel
import com.memoria.mobile.ui.theme.Amber
import com.memoria.mobile.ui.theme.GreenOk
import com.memoria.mobile.ui.theme.TextPrimary

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private val ACTIVE_STATUSES = setOf("active", "authorized", "trialing", "pending", "paused")

/** Every button on this page: full width, centred label and a 56dp target, as on the other elderly-first screens. */
private val ButtonModifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)

@Composable
fun PlansScreen(onBack: () -> Unit) {
    val vm = systemViewModel { repo, app, _ -> PlayBillingViewModel(repo, app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.activity() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var confirmLegacyCancel by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val colors = MaterialTheme.colorScheme
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) vm.restore() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.message, state.error) {
        (state.error ?: state.message)?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }
    if (confirmLegacyCancel) {
        AlertDialog(onDismissRequest = { confirmLegacyCancel = false },
            title = { Text("Cancelar assinatura anterior?") },
            text = { Text("Isso cancela a assinatura contratada anteriormente fora da Google Play.") },
            confirmButton = { TextButton(onClick = { confirmLegacyCancel = false; vm.cancelLegacySubscription() }) { Text("Confirmar cancelamento") } },
            dismissButton = { TextButton(onClick = { confirmLegacyCancel = false }) { Text("Manter assinatura") } })
    }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                // `.main-content { padding: var(--spacing-md) }` = 20px, como nas outras telas.
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PageTitle("Planos", iconRes = R.drawable.ic_premium)
            CenteredText("MemorIA Premium", style = MaterialTheme.typography.headlineSmall, color = colors.primary)
            CenteredText("Desbloqueie os recursos Premium com uma assinatura pela Google Play.", color = colors.onSurfaceVariant)

            BenefitsCard()

            if (state.loading) {
                CircularProgressIndicator()
                CenteredText("Carregando planos…", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }

            val status = state.user?.subscriptionStatus
            val active = status in ACTIVE_STATUSES
            if (!active) {
                if (!state.loading && state.plans.isEmpty()) {
                    CenteredText("Os planos não puderam ser carregados agora.", color = colors.onSurfaceVariant)
                }
                state.plans.forEach { plan ->
                    PlanCard(plan, isSelected = plan.basePlanId == state.selected, enabled = !state.working) { vm.select(plan.basePlanId) }
                }
                if (state.plans.isNotEmpty()) {
                    Button(onClick = { activity?.let(vm::buy) },
                        enabled = !state.working && state.backendReady && state.user?.id != null && activity != null,
                        modifier = ButtonModifier) {
                        if (state.working) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        ButtonLabel(if (state.working) "Aguarde…" else "Assinar com Google Play")
                    }
                    // Diz por que o botão está desativado, logo abaixo dele.
                    val buyHint = when {
                        state.loading || state.working -> null
                        state.user?.id == null -> "Não foi possível carregar sua conta MemorIA. Toque em “Atualizar planos”."
                        !state.backendReady -> "As assinaturas pela Google Play estão temporariamente indisponíveis. Tente novamente mais tarde."
                        else -> null
                    }
                    if (buyHint != null) CenteredText(buyHint, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                }
            } else {
                StatusCard(
                    text = when {
                        status == "pending" -> "Pagamento pendente. O Premium será ativado após a confirmação."
                        status == "paused" -> "Sua assinatura Premium está pausada."
                        state.user?.subscriptionProvider == "googleplay" -> "Premium ativo pela Google Play."
                        else -> "Você já possui uma assinatura Premium."
                    },
                    ok = status != "pending" && status != "paused",
                )
                if (state.user?.subscriptionProvider != "googleplay") {
                    OutlinedButton(onClick = { confirmLegacyCancel = true }, enabled = !state.working, modifier = ButtonModifier,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                        border = BorderStroke(1.dp, if (state.working) colors.error.copy(alpha = 0.38f) else colors.error)) {
                        ButtonLabel("Cancelar assinatura anterior")
                    }
                }
            }

            CenteredText("O pagamento é processado pela Google Play. Você pode gerenciar e cancelar a renovação na sua conta Google Play.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            OutlinedButton(onClick = vm::restore, enabled = !state.working, modifier = ButtonModifier) { ButtonLabel("Restaurar compras") }
            OutlinedButton(onClick = { openPlaySubscriptions(context) }, modifier = ButtonModifier) { ButtonLabel("Gerenciar assinatura na Google Play") }
            // Só aparece quando há algo a recarregar; ao voltar para a tela, `restore()` já atualiza a assinatura.
            if (!state.loading && (state.plans.isEmpty() || !state.backendReady || state.user == null)) {
                OutlinedButton(onClick = vm::connect, modifier = ButtonModifier) { ButtonLabel("Atualizar planos") }
            }
            TextButton(onClick = onBack, modifier = ButtonModifier) { ButtonLabel("Voltar") }
        }
    }
}

/** The Premium list inside one white card, each benefit centred: badge, title, description. */
@Composable
private fun BenefitsCard() {
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(2.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CenteredText("O que o Premium inclui", style = MaterialTheme.typography.titleLarge, color = colors.primary)
            PREMIUM_FEATURES.forEachIndexed { i, benefit ->
                HorizontalDivider(color = colors.outlineVariant)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Image(painterResource(benefit.iconRes), contentDescription = null, modifier = Modifier.size(80.dp))
                    if (benefit.isNew) NewBadge()
                    CenteredText("${i + 1}. ${benefit.title}", style = MaterialTheme.typography.titleSmall)
                    CenteredText(benefit.description, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun NewBadge() {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
        Text("NOVO", Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary)
    }
}

/**
 * One plan to pick. The selected one gets a radio mark, a thick primary border and the
 * light tint, instead of the old " ✓" after the name, and TalkBack reads it as selected.
 */
@Composable
private fun PlanCard(plan: PlayPlan, isSelected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container = if (isSelected) colors.primaryContainer else colors.surface
    Card(onClick = onSelect, enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics { selected = isSelected },
        shape = MaterialTheme.shapes.large,
        // Same colours while disabled: `restore()` runs on every resume and would make the cards blink.
        colors = CardDefaults.cardColors(containerColor = container, contentColor = TextPrimary,
            disabledContainerColor = container, disabledContentColor = TextPrimary),
        border = BorderStroke(if (isSelected) 3.dp else 2.dp, if (isSelected) colors.primary else colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = isSelected, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(if (plan.basePlanId == BuildConfig.PLAY_ANNUAL_BASE_PLAN) "Plano Anual" else "Plano Mensal",
                    style = MaterialTheme.typography.titleMedium)
            }
            CenteredText(plan.price, style = MaterialTheme.typography.headlineSmall, color = colors.primary)
            // The billed price stays the big number (Google Play rule for yearly plans);
            // the per-month value goes right under it, highlighted.
            plan.monthlyEquivalent?.let { perMonth ->
                Surface(shape = RoundedCornerShape(50), color = GreenOk.copy(alpha = 0.15f)) {
                    Text("Equivale a $perMonth por mês", Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = TextPrimary, textAlign = TextAlign.Center)
                }
            }
            CenteredText(plan.terms, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** Green when Premium is on; amber while the payment is pending or the plan is paused. */
@Composable
private fun StatusCard(text: String, ok: Boolean) {
    val tint = if (ok) GreenOk else Amber
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.12f)),
        border = BorderStroke(2.dp, tint)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Info, contentDescription = null, tint = tint,
                modifier = Modifier.size(36.dp))
            CenteredText(text, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }
    }
}

@Composable
private fun CenteredText(text: String, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    Text(text, Modifier.fillMaxWidth(), style = style, color = color, textAlign = TextAlign.Center)
}

/** A button's label, centred also when it wraps to two lines (e.g. "Gerenciar assinatura na Google Play"). */
@Composable
private fun ButtonLabel(text: String) {
    Text(text, textAlign = TextAlign.Center)
}

private fun openPlaySubscriptions(context: Context) {
    val uri = Uri.parse("https://play.google.com/store/account/subscriptions").buildUpon()
        .appendQueryParameter("sku", BuildConfig.PLAY_PRODUCT_ID).appendQueryParameter("package", context.packageName).build()
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}
