package com.anooppatel.cardtracker.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.ui.JustAdded
import com.anooppatel.cardtracker.ui.theme.BrandDeep
import com.anooppatel.cardtracker.ui.theme.BrandSoft
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import com.anooppatel.cardtracker.ui.theme.IciciRust
import com.anooppatel.cardtracker.ui.theme.Ink2
import com.anooppatel.cardtracker.ui.theme.Ok
import com.anooppatel.cardtracker.ui.theme.OkSoft
import com.anooppatel.cardtracker.ui.theme.SbiBlue
import com.anooppatel.cardtracker.ui.theme.Warn
import com.anooppatel.cardtracker.ui.theme.WarnSoft

/** Connects the screen to its ViewModel. The overload below only draws, so previews and tests can use it. */
@Composable
fun HomeScreen(
    onAddCard: () -> Unit,
    onAddEntry: () -> Unit,
    justAdded: JustAdded?,
    onJustAddedShown: () -> Unit,
    onAddStatement: (cardId: Long) -> Unit,
    onOpenCard: (cardId: Long) -> Unit,
    onOpenReview: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
    val device by viewModel.deviceChecks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.checkDevice()
        onPauseOrDispose {}
    }
    // Some phones lack one of these screens: then the button does nothing rather than crash
    fun open(intent: Intent) = runCatching { context.startActivity(intent) }
    val sms = rememberSmsAccess(onAllowed = viewModel::readSmsInbox)
    HomeScreen(
        state, onAddCard, onAddEntry, justAdded, viewModel::undo, onJustAddedShown, onAddStatement, onOpenCard,
        smsAccess = sms.access,
        onAllowSms = sms.onAllow,
        reviewCount = reviewCount,
        onOpenReview = onOpenReview,
        clockLooksWrong = device.clockLooksWrong,
        onOpenDateSettings = { open(Intent(Settings.ACTION_DATE_SETTINGS)) },
        showBatteryTips = sms.access == SmsAccess.ALLOWED && !device.batteryTipsSeen,
        autostartTip = autostartTip(Build.MANUFACTURER),
        onOpenAppInfo = { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
        onBatteryTipsDone = viewModel::batteryTipsDone,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState?,
    onAddCard: () -> Unit,
    onAddEntry: () -> Unit = {},
    justAdded: JustAdded? = null,
    onUndo: (entryId: Long) -> Unit = {},
    onJustAddedShown: () -> Unit = {},
    onAddStatement: (cardId: Long) -> Unit = {},
    onOpenCard: (cardId: Long) -> Unit = {},
    smsAccess: SmsAccess = SmsAccess.ALLOWED,
    onAllowSms: () -> Unit = {},
    reviewCount: Int = 0,
    onOpenReview: () -> Unit = {},
    clockLooksWrong: Boolean = false,
    onOpenDateSettings: () -> Unit = {},
    showBatteryTips: Boolean = false,
    autostartTip: String? = null,
    onOpenAppInfo: () -> Unit = {},
    onBatteryTipsDone: () -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    // Says what was just added, with a way to take it back. Shown once: then Home forgets it.
    LaunchedEffect(justAdded) {
        if (justAdded == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(justAdded.message, actionLabel = "Undo", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) onUndo(justAdded.entryId)
        onJustAddedShown()
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!state?.cards.isNullOrEmpty()) {
                // The plain version, with the text as normal content: the animated one hides "Add" from TalkBack
                ExtendedFloatingActionButton(
                    onClick = onAddEntry,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Add entry")
                }
            }
        },
    ) { innerPadding ->
        // The database opens in a blink, so a spinner would only flash. Stay blank until then.
        if (state == null) return@Scaffold
        if (state.cards.isEmpty()) {
            Welcome(onAddCard, Modifier.padding(innerPadding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            // Room at the bottom, so the Add button never hides the last card
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state.today) }
            if (clockLooksWrong) item { ClockWarningCard(onOpenDateSettings) }
            if (smsAccess != SmsAccess.ALLOWED) item { SmsAccessCard(smsAccess, onAllowSms) }
            if (showBatteryTips) item { BatteryTipsCard(autostartTip, onOpenAppInfo, onBatteryTipsDone) }
            if (reviewCount > 0) item { ReviewCard(reviewCount, onOpenReview) }
            state.banner?.let { banner -> item { SummaryBanner(banner) } }
            items(state.cards, key = { it.id }) { CardTileView(it, onOpenCard, onAddStatement) }
            item {
                TextButton(onClick = onAddCard, modifier = Modifier.fillMaxWidth()) { Text("Add another card") }
            }
        }
    }
}

@Composable
private fun Header(today: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Your cards", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        Text(today, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Says how many bank SMS the app wasn't sure about. Calm: nothing is wrong, they just need a look. */
@Composable
private fun ReviewCard(count: Int, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = TileShape,
        color = WarnSoft,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (count == 1) "1 bank SMS to check" else "$count bank SMS to check", style = MaterialTheme.typography.titleMedium)
                Text(
                    "The app wasn't sure about these, so it added nothing from them.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink2,
                )
            }
            Text("Open", style = MaterialTheme.typography.labelLarge, color = Warn)
        }
    }
}

@Composable
private fun SummaryBanner(banner: Banner) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = TileShape,
        color = MaterialTheme.colorScheme.primary,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(banner.label, style = MaterialTheme.typography.labelLarge)
            Text(banner.amount, style = MaterialTheme.typography.headlineMedium)
            Text(banner.detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CardTileView(tile: CardTile, onOpen: (cardId: Long) -> Unit, onAddStatement: (cardId: Long) -> Unit) {
    Surface(
        onClick = { onOpen(tile.id) },
        modifier = Modifier.fillMaxWidth(),
        shape = TileShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BankBadge(tile.bank)
                Column(Modifier.weight(1f)) {
                    Text(tile.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "•• ${tile.last4}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                tile.chip?.let { StatusChip(it) }
            }
            listOfNotNull(tile.lastBill, tile.nextBill).forEach {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Figure(it)
            }
            if (tile.notes.isNotEmpty()) Notes(tile.notes)
            tile.statementAction?.let { action ->
                OutlinedButton(onClick = { onAddStatement(tile.id) }, modifier = Modifier.fillMaxWidth()) { Text(action) }
            }
        }
    }
}

@Composable
private fun BankBadge(bank: String) {
    val color = when (bank) {
        "SBI" -> SbiBlue
        "ICICI" -> IciciRust
        else -> Ink2
    }
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(bank.take(5), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** A small rounded label. Its colours come from its tone, unless you pass others. */
@Composable
internal fun StatusChip(chip: Chip, background: Color = chip.tone.background, content: Color = chip.tone.content) {
    Surface(shape = RoundedCornerShape(50), color = background, contentColor = content) {
        Text(
            text = chip.text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun Figure(figure: BillFigure) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Labelled(figure.amountLabel, figure.amount, Modifier.weight(1f))
        Labelled(figure.dateLabel, figure.date, Modifier.weight(1f))
    }
}

@Composable
private fun Labelled(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Notes(notes: List<String>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private val Tone.background: Color
    get() = when (this) {
        Tone.GOOD -> OkSoft
        Tone.NEUTRAL -> BrandSoft
        Tone.ATTENTION -> WarnSoft
    }

private val Tone.content: Color
    get() = when (this) {
        Tone.GOOD -> Ok
        Tone.NEUTRAL -> BrandDeep
        Tone.ATTENTION -> Warn
    }

private val TileShape = RoundedCornerShape(20.dp)

// Sample states for Android Studio's preview pane. Nothing here ships in the running app's data.

@Preview(name = "Bills paid")
@Composable
private fun HomePaidPreview() {
    DueNextBillTheme {
        HomeScreen(
            HomeUiState(
                today = "Fri, 6 Nov",
                banner = Banner("Nothing due right now", "₹0", "Next due: SBI Card, 28 Nov · about ₹2,957 so far"),
                cards = listOf(
                    CardTile(
                        id = 1,
                        bank = "SBI",
                        name = "SBI Card",
                        last4 = "1111",
                        chip = Chip("Paid", Tone.GOOD),
                        lastBill = null,
                        nextBill = BillFigure("Next bill so far", "₹2,957.20", "Statement · Due", "8 Nov · 28 Nov"),
                        notes = listOf("Includes EMI ₹264.59.", "Closes on 8 Nov, in 2 days."),
                    ),
                    CardTile(
                        id = 2,
                        bank = "ICICI",
                        name = "ICICI Card",
                        last4 = "2222",
                        chip = Chip("Paid", Tone.GOOD),
                        lastBill = null,
                        nextBill = BillFigure("Next bill so far", "₹1,245.50", "Statement · Due", "16 Nov · 4 Dec"),
                        notes = emptyList(),
                    ),
                ),
            ),
            onAddCard = {},
        )
    }
}

@Preview(name = "Bill due")
@Composable
private fun HomeDuePreview() {
    DueNextBillTheme {
        HomeScreen(
            HomeUiState(
                today = "Sun, 25 Oct",
                banner = Banner("Left to pay", "₹3,595.00", "SBI Card, due 28 Oct · 3 days left"),
                cards = listOf(
                    CardTile(
                        id = 1,
                        bank = "SBI",
                        name = "SBI Card",
                        last4 = "1111",
                        chip = Chip("Due in 3 days", Tone.ATTENTION),
                        lastBill = BillFigure("Left to pay", "₹3,595.00", "8 Oct bill", "Due 28 Oct"),
                        nextBill = BillFigure("Next bill so far", "₹4,045.00", "Statement · Due", "8 Nov · 28 Nov"),
                        notes = listOf("Next bill includes ₹3,595.00 still unpaid."),
                    ),
                ),
            ),
            onAddCard = {},
        )
    }
}
