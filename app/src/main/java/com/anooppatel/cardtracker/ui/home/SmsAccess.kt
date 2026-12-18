package com.anooppatel.cardtracker.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.anooppatel.cardtracker.sms.SMS_PERMISSIONS
import com.anooppatel.cardtracker.sms.hasSmsAccess
import com.anooppatel.cardtracker.ui.theme.BrandDeep
import com.anooppatel.cardtracker.ui.theme.BrandSoft

/** Whether the app may read SMS. */
enum class SmsAccess {
    ALLOWED,

    /** Not yet: tapping the button shows Android's question. */
    ASK,

    /** You said no and Android won't ask again: only Settings can turn it on. */
    BLOCKED,
}

/** The SMS access to show, and what the card's button does about it. */
class SmsAccessState(val access: SmsAccess, val onAllow: () -> Unit)

/**
 * Keeps track of SMS access. It checks again every time the app comes to the front, so turning it on
 * in Settings and coming back hides the card. [onAllowed] runs when you say yes to Android's question:
 * the app doesn't always come back to the front after it, so that can't be relied on.
 */
@Composable
fun rememberSmsAccess(onAllowed: () -> Unit): SmsAccessState {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var access by remember { mutableStateOf(if (context.hasSmsAccess()) SmsAccess.ALLOWED else SmsAccess.ASK) }
    LifecycleResumeEffect(Unit) {
        if (context.hasSmsAccess()) access = SmsAccess.ALLOWED else if (access == SmsAccess.ALLOWED) access = SmsAccess.ASK
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        access = when {
            answers.isEmpty() -> SmsAccess.ASK // the question was closed without an answer
            answers.values.all { it } -> SmsAccess.ALLOWED.also { onAllowed() }
            // Android says whether it would ask again. If it won't, the button must lead to Settings instead.
            activity != null && SMS_PERMISSIONS.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) } ->
                SmsAccess.ASK
            else -> SmsAccess.BLOCKED
        }
    }
    return SmsAccessState(access) {
        if (access == SmsAccess.BLOCKED) {
            val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            context.startActivity(settings)
        } else {
            ask.launch(SMS_PERMISSIONS)
        }
    }
}

/** Asks for SMS access, saying what it's for and what it isn't. */
@Composable
fun SmsAccessCard(access: SmsAccess, onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = BrandSoft, contentColor = BrandDeep) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add spends from bank SMS", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (access == SmsAccess.BLOCKED) {
                    "SMS access is off for DueNextBill. To turn it on, open Settings, then Permissions, then SMS."
                } else {
                    "DueNextBill can add the spends, payments and refunds from your SBI Card and ICICI SMS by itself. " +
                        "It reads only those banks' SMS, and nothing leaves your phone."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onAllow) { Text(if (access == SmsAccess.BLOCKED) "Open settings" else "Allow SMS access") }
        }
    }
}
