package com.anooppatel.cardtracker.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.ui.DeleteButton
import com.anooppatel.cardtracker.ui.DeleteDialog
import com.anooppatel.cardtracker.ui.emi.EmiRow
import com.anooppatel.cardtracker.ui.home.Chip
import com.anooppatel.cardtracker.ui.home.StatusChip
import com.anooppatel.cardtracker.ui.home.Tone
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import com.anooppatel.cardtracker.ui.theme.Info
import com.anooppatel.cardtracker.ui.theme.InfoSoft
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.anooppatel.cardtracker.data.MAX_NICKNAME_LENGTH

@Composable
fun CardDetailScreen(
    onBack: () -> Unit,
    onAddStatement: (cardId: Long) -> Unit,
    onEditEntry: (entryId: Long) -> Unit,
    onAddEmi: (cardId: Long) -> Unit,
    onEditEmi: (emiId: Long) -> Unit,
    viewModel: CardDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel.deleted) { if (viewModel.deleted) onBack() }
    val shown = state ?: return
    CardDetailScreen(shown, onBack, { onAddStatement(shown.id) }, onEditEntry, { onAddEmi(shown.id) }, onEditEmi, viewModel::rename, viewModel::deleteCard)
}

@Composable
fun CardDetailScreen(
    state: CardDetailUiState,
    onBack: () -> Unit,
    onAddStatement: () -> Unit,
    onEditEntry: (entryId: Long) -> Unit,
    onAddEmi: () -> Unit,
    onEditEmi: (emiId: Long) -> Unit,
    onRename: (nickname: String) -> Unit,
    onDeleteCard: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                if (renaming) {
                    RenameField(
                        current = state.nickname,
                        bank = state.bank,
                        onSave = {
                            renaming = false
                            onRename(it)
                        },
                        onCancel = { renaming = false },
                    )
                    return@item
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back") }
                    Column(Modifier.weight(1f)) {
                        Text(state.name, style = MaterialTheme.typography.headlineSmall)
                        Text("•• ${state.last4}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { renaming = true }) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = "Rename card")
                    }
                }
            }
            state.nextBill?.let { item { BreakdownCard(it) } }
            state.lastBill?.let { item { LastBillCard(it, state.statementAction, onAddStatement) } }
            item { EntriesCard(state.entriesTitle, state.entries, onEditEntry) }
            item { EmisCard(state.emis, onAddEmi, onEditEmi) }
            item {
                DeleteButton("Delete card", onClick = { confirming = true }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    BackHandler(enabled = renaming) { renaming = false } // Back while renaming cancels it
    if (confirming) {
        DeleteDialog(
            title = "Delete ${state.name}?",
            message = state.deleteWarning,
            onDelete = {
                confirming = false
                onDeleteCard()
            },
            onKeep = { confirming = false },
        )
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

@Composable
private fun BreakdownCard(bill: Breakdown) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next bill so far", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                StatusChip(Chip("Estimate", Tone.NEUTRAL), background = InfoSoft, content = Info)
            }
            Column {
                Text(bill.amount, style = MaterialTheme.typography.headlineMedium)
                Text(bill.dates, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            bill.lines.forEach { LineRow(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LineRow(bill.total, bold = true)
            bill.note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LineRow(line: Line, bold: Boolean = false) {
    val weight = if (bold) FontWeight.SemiBold else null
    Row {
        Text(line.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
        Text(line.amount, style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
    }
}

@Composable
private fun LastBillCard(bill: LastBill, action: String?, onAddStatement: () -> Unit) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(bill.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(bill.amount, style = MaterialTheme.typography.titleMedium)
                }
                bill.chip?.let { StatusChip(it) }
            }
            Text(bill.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action?.let { OutlinedButton(onClick = onAddStatement, modifier = Modifier.fillMaxWidth()) { Text(it) } }
        }
    }
}

@Composable
private fun EntriesCard(title: String, entries: List<EntryRow>, onEditEntry: (Long) -> Unit) {
    Panel {
        Column(Modifier.padding(vertical = 12.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (entries.isEmpty()) "Nothing added yet." else "Tap one to change or delete it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entries.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditEntry(entry.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.bodyLarge)
                        Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(entry.amount, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun EmisCard(emis: List<EmiRow>, onAddEmi: () -> Unit, onEditEmi: (Long) -> Unit) {
    Panel {
        Column(Modifier.padding(vertical = 12.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("EMIs", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (emis.isEmpty()) "If the bank turned a spend into monthly EMIs, add it here." else "Tap one to change or delete it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            emis.forEach { emi ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditEmi(emi.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(emi.title, style = MaterialTheme.typography.bodyLarge)
                        Text(emi.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(emi.status, style = MaterialTheme.typography.bodyMedium)
                }
            }
            OutlinedButton(onClick = onAddEmi, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("Add EMI")
            }
        }
    }
}


/** Changes the name the app shows for the card, in place of the header. The name starts selected, so typing replaces it. */
@Composable
private fun RenameField(current: String, bank: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(current, selection = TextRange(0, current.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() } // opens the keyboard straight away
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = if (it.text.length <= MAX_NICKNAME_LENGTH) it else it.copy(text = it.text.take(MAX_NICKNAME_LENGTH)) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            label = { Text("Card name") },
            supportingText = { Text("Leave it empty to show $bank") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave(name.text) }),
            shape = RoundedCornerShape(12.dp),
        )
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
            Button(onClick = { onSave(name.text) }) { Text("Save") }
        }
    }
}

@Preview(name = "Card detail", heightDp = 1000)
@Composable
private fun CardDetailPreview() {
    DueNextBillTheme {
        CardDetailScreen(
            state = CardDetailUiState(
                id = 1,
                name = "SBI Card",
                nickname = "SBI Card",
                bank = "SBI",
                last4 = "1111",
                nextBill = Breakdown(
                    amount = "₹750.00",
                    dates = "Statement 8 Jan · Due 28 Jan",
                    lines = listOf(
                        Line("From last bill", "₹2,957.00"),
                        Line("Paid", "− ₹2,957.00"),
                        Line("Spends and fees", "₹750.00"),
                        Line("Refunds", "₹0.00"),
                    ),
                    total = Line("Total so far", "₹750.00"),
                    note = "₹300.00 of it may move to the bill after this one.",
                ),
                lastBill = LastBill("8 Dec bill", "₹2,957.00", "Paid in full", Chip("Paid", Tone.GOOD)),
                statementAction = "Change the 8 Dec statement total",
                entriesTitle = "Since your 8 Dec statement",
                entries = listOf(
                    EntryRow(3, "Swiggy", "7 Jan", "₹300.00"),
                    EntryRow(2, "Payment", "20 Dec", "− ₹2,957.00"),
                    EntryRow(1, "Spend", "13 Dec", "₹450.00"),
                ),
                emis = listOf(EmiRow(1, "Phone", "₹238.52 a month · 8 Nov 2026 to 8 Oct 2027", "10 bills left")),
                deleteWarning = "This removes SBI Card, its statement totals and the 3 entries you added. You can't undo this.",
            ),
            onBack = {},
            onAddStatement = {},
            onEditEntry = {},
            onAddEmi = {},
            onEditEmi = {},
            onRename = {},
            onDeleteCard = {},
        )
    }
}