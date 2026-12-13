package com.anooppatel.cardtracker.ui.addcard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.engine.Cycle
import com.anooppatel.cardtracker.ui.DAY
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import java.time.LocalDate

/** [onDone] is called when the card is saved, and when you close the form. */
@Composable
fun AddCardScreen(onDone: () -> Unit, viewModel: AddCardViewModel = hiltViewModel()) {
    LaunchedEffect(viewModel.saved) { if (viewModel.saved) onDone() }
    AddCardScreen(
        form = viewModel.form,
        errors = viewModel.errors,
        today = viewModel.today,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onClose = onDone,
    )
}

@Composable
fun AddCardScreen(
    form: AddCardForm,
    errors: Map<Field, String>,
    today: LocalDate,
    onEdit: (AddCardForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    Scaffold { innerPadding ->
        // imePadding keeps Save above the keyboard
        Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Close") }
                Text("Add card", style = MaterialTheme.typography.headlineSmall)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BankPicker(form, errors[Field.BANK], onEdit)
                FormField(
                    label = "Last 4 digits of the card",
                    value = form.last4,
                    onChange = { onEdit(form.copy(last4 = it.digits(4))) },
                    error = errors[Field.LAST4],
                    help = "Never the full number",
                )
                FormField(
                    label = "Statement day of the month",
                    value = form.statementDay,
                    onChange = { onEdit(form.copy(statementDay = it.digits(2))) },
                    error = errors[Field.STATEMENT_DAY],
                    help = "The date on your bank's statement, like 8",
                )
                FormField(
                    label = "Days from statement to due date",
                    value = form.dueDays,
                    onChange = { onEdit(form.copy(dueDays = it.digits(2))) },
                    error = errors[Field.DUE_DAYS],
                    help = "Statement on 8 Nov, due on 28 Nov: 20 days",
                )
                val bill = form.lastBill(today)
                if (bill != null) DateCheck(bill)
                FormField(
                    label = if (bill == null) "Total amount due" else "Total amount due, ${bill.statementDate.format(DAY)} bill",
                    value = form.total,
                    onChange = { onEdit(form.copy(total = it.amount())) },
                    error = errors[Field.TOTAL],
                    help = "The full total, even if you've paid it. Enter 0 if there was no bill.",
                    keyboard = KeyboardType.Decimal,
                    prefix = "₹ ",
                    last = true,
                )
            }
            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Save card") }
        }
    }
}

@Composable
private fun BankPicker(form: AddCardForm, error: String?, onEdit: (AddCardForm) -> Unit) {
    Column {
        Text("Bank", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BankChoice.entries.forEach { bank ->
                FilterChip(
                    selected = form.bank == bank,
                    // Fills in what is usual for the bank. You can still change it.
                    onClick = { onEdit(form.copy(bank = bank, dueDays = bank.usualDueDays?.toString().orEmpty())) },
                    label = { Text(bank.label) },
                )
            }
        }
        if (form.bank == BankChoice.OTHER) {
            FormField(
                label = "Bank name",
                value = form.otherBank,
                onChange = { onEdit(form.copy(otherBank = it.take(20))) },
                error = error,
                keyboard = KeyboardType.Text,
            )
        } else if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    error: String?,
    help: String? = null,
    keyboard: KeyboardType = KeyboardType.Number,
    prefix: String? = null,
    last: Boolean = false,
) {
    val below = error ?: help
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        prefix = prefix?.let { { Text(it) } },
        supportingText = below?.let { { Text(it) } },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            keyboardType = keyboard,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            errorContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

/** Repeats the dates in words: a wrong statement day is easy to spot here, and hard to spot later. */
@Composable
private fun DateCheck(bill: Cycle) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            text = "Your last bill: statement ${bill.statementDate.format(DAY)}, due ${bill.dueDate.format(DAY)}. " +
                "If your bank says something else, change the two fields above.",
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Preview(name = "Filled in", heightDp = 800)
@Composable
private fun AddCardPreview() {
    DueNextBillTheme {
        AddCardScreen(
            form = AddCardForm(BankChoice.SBI, last4 = "1111", statementDay = "8", dueDays = "20", total = "2957"),
            errors = emptyMap(),
            today = LocalDate.of(2026, 11, 13),
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}

@Preview(name = "Saved too early", heightDp = 800)
@Composable
private fun AddCardErrorsPreview() {
    DueNextBillTheme {
        AddCardScreen(AddCardForm(), AddCardForm().errors(), LocalDate.of(2026, 11, 13), {}, {}, {})
    }
}
