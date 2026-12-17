package com.anooppatel.cardtracker.ui.addentry

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.ui.DeleteButton
import com.anooppatel.cardtracker.ui.DeleteDialog
import com.anooppatel.cardtracker.ui.FormField
import com.anooppatel.cardtracker.ui.JustAdded
import com.anooppatel.cardtracker.ui.addcard.amount
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import com.anooppatel.cardtracker.ui.theme.WarnSoft
import java.time.LocalDate

/** [onDone] gets what was added, or null when you close the form without saving. */
@Composable
fun AddEntryScreen(onDone: (JustAdded?) -> Unit, viewModel: AddEntryViewModel = hiltViewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel.saved) { viewModel.saved?.let(onDone) }
    AddEntryScreen(
        form = viewModel.form,
        cards = cards ?: return,
        errors = viewModel.errors,
        today = viewModel.today,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onClose = { onDone(null) },
        editing = viewModel.isEditing,
        onDelete = viewModel::delete,
    )
}

@Composable
fun AddEntryScreen(
    form: EntryForm,
    cards: List<CardOption>,
    errors: Map<EntryField, String>,
    today: LocalDate,
    onEdit: (EntryForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    editing: Boolean = false,
    onDelete: () -> Unit = {},
) {
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val card = form.card(cards)
    val day = form.dateOn(today)
    Scaffold { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Close") }
                Text(if (editing) "Edit entry" else "Add entry", style = MaterialTheme.typography.headlineSmall)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TypePicker(form.type) { onEdit(form.copy(type = it)) }
                FormField(
                    label = "Amount",
                    value = form.amount,
                    onChange = { onEdit(form.copy(amount = it.amount())) },
                    error = errors[EntryField.AMOUNT],
                    keyboard = KeyboardType.Decimal,
                    prefix = "₹ ",
                    textStyle = MaterialTheme.typography.headlineMedium,
                )
                if (cards.size > 1) CardPicker(cards, card?.id, errors[EntryField.CARD]) { onEdit(form.copy(cardId = it)) }
                DateButton(day, today, earliest = card?.earliestDate, error = errors[EntryField.DATE]) {
                    onEdit(form.copy(date = it.takeIf { picked -> picked != today }))
                }
                NoteField(form.note) { onEdit(form.copy(note = it)) }
                if (form.type == EntryType.SPEND) EmiSwitch(form.turnedIntoEmi) { onEdit(form.copy(turnedIntoEmi = it)) }
                if (card != null && errors[EntryField.DATE] == null) HintBox(billHint(form.type, day, card.config, form.isEmi))
                if (editing) {
                    DeleteButton("Delete entry", onClick = { confirmingDelete = true }, modifier = Modifier.fillMaxWidth())
                }
            }
            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Save") }
        }
    }
    if (confirmingDelete) {
        DeleteDialog(
            title = "Delete this entry?",
            message = "Your bills will be counted without it. You can't undo this.",
            onDelete = {
                confirmingDelete = false
                onDelete()
            },
            onKeep = { confirmingDelete = false },
        )
    }
}

@Composable
private fun TypePicker(selected: EntryType, onPick: (EntryType) -> Unit) {
    val types = entryTypes
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        types.forEachIndexed { index, type ->
            SegmentedButton(
                selected = type == selected,
                onClick = { onPick(type) },
                shape = SegmentedButtonDefaults.itemShape(index, types.size),
                icon = {}, // no tick: it would squeeze the words
                label = { Text(type.label, maxLines = 1) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardPicker(cards: List<CardOption>, selected: Long?, error: String?, onPick: (Long) -> Unit) {
    Column {
        Text("Card", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.forEach { card ->
                FilterChip(selected = card.id == selected, onClick = { onPick(card.id) }, label = { Text(card.label) })
            }
        }
        if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** Shows the day, and opens a calendar that only offers days the entry can be on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateButton(day: LocalDate, today: LocalDate, earliest: LocalDate?, error: String?, onPick: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Surface(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(dayLabel(day, today), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (error != null) {
            Text(
                text = error,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (!open) return

    // The calendar counts in milliseconds since 1970 in UTC; a LocalDate counts in days
    val selectable = remember(today, earliest) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val date = LocalDate.ofEpochDay(utcTimeMillis / MILLIS_PER_DAY)
                return !date.isAfter(today) && (earliest == null || !date.isBefore(earliest))
            }
        }
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = day.toEpochDay() * MILLIS_PER_DAY, selectableDates = selectable)
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) }
                open = false
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@Composable
private fun NoteField(note: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = note,
        onValueChange = { onChange(it.take(40)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Note (optional)") },
        placeholder = { Text("e.g. Swiggy") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

/** For a spend the bank split into monthly EMIs: then the spend itself isn't billed. */
@Composable
private fun EmiSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Turned into EMI", style = MaterialTheme.typography.bodyLarge)
            Text(
                "The bank split it into monthly payments",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

/** Says which bill the entry lands on before you save it. Amber, never red, when it may move. */
@Composable
private fun HintBox(hint: BillHint) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (hint.mayMove) WarnSoft else MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(hint.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            hint.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

private val previewCards = listOf(
    CardOption(1, "SBI •• 1111", "SBI Card", BillingConfig(8, 20), LocalDate.of(2026, 12, 9)),
    CardOption(2, "ICICI •• 2222", "ICICI Card", BillingConfig(16, 18), LocalDate.of(2026, 11, 17)),
)

@Preview(name = "Spend near the statement date", heightDp = 800)
@Composable
private fun AddEntryPreview() {
    DueNextBillTheme {
        AddEntryScreen(
            form = EntryForm(amount = "450", cardId = 1, date = LocalDate.of(2027, 1, 7), note = "Swiggy"),
            cards = previewCards,
            errors = emptyMap(),
            today = LocalDate.of(2027, 1, 7),
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}

@Preview(name = "Spend turned into EMI", heightDp = 800)
@Composable
private fun EmiSpendPreview() {
    DueNextBillTheme {
        AddEntryScreen(
            form = EntryForm(amount = "2549.39", cardId = 1, date = LocalDate.of(2026, 12, 10), note = "Phone", turnedIntoEmi = true),
            cards = previewCards,
            errors = emptyMap(),
            today = LocalDate.of(2026, 12, 13),
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}

@Preview(name = "Payment", heightDp = 800)
@Composable
private fun AddPaymentPreview() {
    DueNextBillTheme {
        AddEntryScreen(
            form = EntryForm(EntryType.PAYMENT, amount = "2957", cardId = 1),
            cards = previewCards,
            errors = emptyMap(),
            today = LocalDate.of(2026, 12, 13),
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}
