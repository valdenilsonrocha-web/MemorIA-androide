package com.memoria.mobile.ui.common

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.memoria.mobile.reminders.MemoriaNotifications
import com.memoria.mobile.ui.theme.GreenOk

/**
 * What a medication reminder needs from Android, in the order the user grants it.
 * [title] is the name Android itself uses, so it matches the screen that opens;
 * [how] says which switch to turn on there, with the names other brands use.
 */
private enum class ReminderPermission(val title: String, val why: String, val how: String, val button: String) {
    NOTIFICATIONS(
        title = "Notificações",
        why = "Para o lembrete aparecer na hora do remédio.",
        how = "Toque em “Permitir” quando o Android perguntar. Se ele não perguntar, ative “Mostrar notificações” na tela que abrir.",
        button = "Permitir notificações",
    ),
    FULL_SCREEN(
        title = "Notificações em tela cheia",
        why = "Para o alerta grande “Hora do Medicamento!” aparecer mesmo com o celular bloqueado.",
        how = "Na tela que abrir, ative “Permitir notificações em tela cheia”.",
        button = "Abrir: tela cheia",
    ),
    OVERLAY(
        title = "Sobrepor a outros apps",
        why = "Para o alerta abrir por cima do que estiver na tela, mesmo com você usando outro app, como o WhatsApp.",
        how = "Na tela que abrir, ative a chave do MemorIA. Conforme a marca do celular, ela se chama “Sobrepor a outros apps”, “Exibir sobre outros apps” ou “Aparecer por cima”.",
        button = "Abrir: sobrepor a outros apps",
    ),
}

private data class PermissionStatus(val permission: ReminderPermission, val granted: Boolean)

/** Every permission this phone's Android version has, granted or not. */
private fun reminderPermissions(context: Context): List<PermissionStatus> = buildList {
    add(PermissionStatus(ReminderPermission.NOTIFICATIONS, MemoriaNotifications.canPost(context)))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val nm = context.getSystemService(NotificationManager::class.java)
        add(PermissionStatus(ReminderPermission.FULL_SCREEN, nm == null || nm.canUseFullScreenIntent()))
    }
    add(PermissionStatus(ReminderPermission.OVERLAY, Settings.canDrawOverlays(context)))
}

private fun settingsIntent(context: Context, permission: ReminderPermission): Intent = when (permission) {
    ReminderPermission.NOTIFICATIONS ->
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    ReminderPermission.FULL_SCREEN ->
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
    ReminderPermission.OVERLAY ->
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
}

/**
 * Lists what Android still needs for EVERY medication reminder to work and open big,
 * one permission at a time: what it is for, which switch to turn on, and a button
 * that opens exactly that screen. Without notifications there is no reminder at all;
 * without full screen and "Sobrepor a outros apps" it shrinks to a small notification.
 *
 * Re-checked every time the app comes back to the front, so each item turns green
 * once granted and the dialog goes away when nothing is missing. "Agora não" hides
 * it for the rest of this session only.
 */
@Composable
fun BigAlertPermissionDialog() {
    val context = LocalContext.current
    var statuses by remember { mutableStateOf<List<PermissionStatus>>(emptyList()) }
    var dismissed by rememberSaveable { mutableStateOf(false) }
    // Android asks for notifications in its own dialog only while the user has not
    // refused it twice; after one try here, the button opens the settings screen.
    var notificationAsked by rememberSaveable { mutableStateOf(false) }

    val openSettings: (ReminderPermission) -> Unit = { permission ->
        runCatching {
            context.startActivity(settingsIntent(context, permission).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        statuses = reminderPermissions(context)
    }

    LifecycleResumeEffect(Unit) {
        statuses = reminderPermissions(context)
        onPauseOrDispose { }
    }

    val next = statuses.firstOrNull { !it.granted }?.permission
    if (dismissed || next == null) return
    val missing = statuses.count { !it.granted }

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text("Permissões para os lembretes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    if (missing == 1) "Falta 1 permissão para o lembrete do remédio funcionar bem."
                    else "Faltam $missing permissões para o lembrete do remédio funcionar bem. Faça uma de cada vez.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                statuses.forEachIndexed { i, status -> PermissionItem(i + 1, status, isNext = status.permission == next) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (next == ReminderPermission.NOTIFICATIONS && !notificationAsked &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    notificationAsked = true
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openSettings(next)
                }
            }) { Text(next.button, textAlign = TextAlign.Center) }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) { Text("Agora não") }
        },
    )
}

/** One line of the list: done (green check) or still to do, with why and how for the next one. */
@Composable
private fun PermissionItem(number: Int, status: PermissionStatus, isNext: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (status.granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (status.granted) "Permitida" else "Falta permitir",
            tint = if (status.granted) GreenOk else colors.primary,
            modifier = Modifier.padding(top = 2.dp).size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "$number. ${status.permission.title}" + if (status.granted) " — pronto" else "",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (status.granted) colors.onSurfaceVariant else colors.onSurface,
            )
            if (!status.granted) {
                Text(status.permission.why, style = MaterialTheme.typography.bodyMedium)
                if (isNext) {
                    Text(
                        status.permission.how,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
        }
    }
}
