package com.anooppatel.cardtracker.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anooppatel.cardtracker.ui.theme.BrandDeep
import com.anooppatel.cardtracker.ui.theme.BrandSoft
import com.anooppatel.cardtracker.ui.theme.Ink2
import com.anooppatel.cardtracker.ui.theme.WarnSoft
import java.util.Locale

/**
 * The extra step for phones known to stop apps that weren't opened by hand, or null for others.
 * Settings differ between versions, so it says what to search for rather than where to tap.
 */
fun autostartTip(manufacturer: String): String? =
    when (manufacturer.lowercase(Locale.ROOT)) {
        "vivo", "iqoo" -> "On iQOO and vivo phones, also turn on Autostart for DueNextBill: search Settings for \"Autostart\"."
        "xiaomi", "redmi", "poco" -> "On Xiaomi phones, also turn on Autostart for DueNextBill in App info."
        "oppo", "realme", "oneplus" -> "On this phone, also allow DueNextBill to auto-launch: search Settings for \"Auto launch\"."
        else -> null
    }

/** The phone's clock disagrees with the bank's network: every date the app works out could be off by it. */
@Composable
fun ClockWarningCard(onOpenDateSettings: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = WarnSoft) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Your phone's date or time looks wrong", style = MaterialTheme.typography.titleMedium)
            Text(
                "Bank SMS carry the network's time, and your phone's clock doesn't match it. Due dates and days left " +
                    "follow your phone's date, so they may be off. Turning on automatic date and time fixes it.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink2,
            )
            Button(onClick = onOpenDateSettings) { Text("Open date settings") }
        }
    }
}

/** Tips for phones that stop apps in the background. Shown once, after SMS access is allowed. */
@Composable
fun BatteryTipsCard(autostartTip: String?, onOpenAppInfo: () -> Unit, onDone: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = BrandSoft, contentColor = BrandDeep) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Keep bank SMS arriving", style = MaterialTheme.typography.titleMedium)
            Text(
                "Some phones stop apps in the background to save battery. Then new SMS are read only when you open " +
                    "the app: nothing is lost, but your bills update later.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("In App info, open Battery and allow background activity.", style = MaterialTheme.typography.bodyMedium)
            autostartTip?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onOpenAppInfo) { Text("Open App info") }
                TextButton(onClick = onDone) { Text("Done") }
            }
        }
    }
}
