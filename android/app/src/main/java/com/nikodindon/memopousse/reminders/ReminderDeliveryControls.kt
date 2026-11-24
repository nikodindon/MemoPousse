package com.nikodindon.memopousse.reminders

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import kotlinx.coroutines.launch

@Composable
fun ReminderDeliveryControls(runtime: ReminderRuntime) {
    val state by runtime.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch { runtime.reconcile(true) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.reminder_delivery_help))
        Text(stringResource(R.string.reminder_delivery_state, stringResource(when (state.permission) {
            com.nikodindon.memopousse.domain.reminders.ReminderPermission.GRANTED,
            com.nikodindon.memopousse.domain.reminders.ReminderPermission.NOT_REQUIRED -> R.string.reminder_permission_allowed
            com.nikodindon.memopousse.domain.reminders.ReminderPermission.DENIED -> R.string.reminder_permission_denied
            else -> R.string.reminder_permission_unknown
        })))
        if (state.error) Text(stringResource(R.string.reminder_delivery_error),color = MaterialTheme.colorScheme.error)
        if (state.enabled) {
            Button(runtime::revoke,Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.reminder_delivery_disable)) }
        } else {
            Button({ scope.launch { runtime.activate() } },Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(stringResource(R.string.reminder_delivery_enable)) }
        }
        // Dedicated action only. Activation never implicitly opens a permission dialog.
        if (Build.VERSION.SDK_INT >= 33) {
            OutlinedButton({ permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.reminder_delivery_permission)) }
        }
        OutlinedButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName)) }) {
            Text(stringResource(R.string.reminder_delivery_settings))
        }
        state.next?.let { Text(stringResource(R.string.reminder_delivery_next,it.atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString())) }
        OutlinedButton({ scope.launch { if (state.error) runtime.revoke() else runtime.reconcile() } }) { Text(stringResource(R.string.reminder_retry)) }
    }
}
