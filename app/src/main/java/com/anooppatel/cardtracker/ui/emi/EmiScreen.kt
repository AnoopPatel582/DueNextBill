package com.anooppatel.cardtracker.ui.emi

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.engine.BillingConfig
import com.anooppatel.cardtracker.engine.nextStatement
import com.anooppatel.cardtracker.engine.previousStatement
import com.anooppatel.cardtracker.ui.DeleteButton
import com.anooppatel.cardtracker.ui.DeleteDialog
import com.anooppatel.cardtracker.ui.FormField
import com.anooppatel.cardtracker.ui.addcard.amount
import com.anooppatel.cardtracker.ui.addcard.digits
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import java.time.LocalDate

/** [onDone] is called once the EMI is saved or deleted, or when you close the form. */
@Composable
fun EmiScreen(onDone: () -> Unit, viewModel: EmiViewModel = hiltViewModel()) {
    val overview by viewModel.card.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel.done) { if (viewModel.done) onDone() }
    val card = overview?.card ?: return
    EmiScreen(
        form = viewModel.form,
        cardLabel = "${card.nickname.ifBlank { card.bank }} •• ${card.last4}",
        config = card.billingConfig(),
        anchorDate = overview?.anchorDate,
        errors = viewModel.errors,
        today = viewModel.today,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onClose = onDone,
        editing = viewModel.isEditing,
        onDelete = viewModel::delete,
    )
}

@Composable
fun EmiScreen(
    form: EmiForm,
    cardLabel: String,
    config: BillingConfig,
    anchorDate: LocalDate?,
    errors: Map<EmiField, String>,
    today: LocalDate,
    onEdit: (EmiForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    editing: Boolean = false,
    onDelete: () -> Unit = {},
) {
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val firstBill = form.firstBillOn(config, today)
    val plan = form.planOrNull(config, today)
    Scaffold { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Close") }
                Column {
                    Text(if (editing) "Edit EMI" else "Add EMI", style = MaterialTheme.typography.headlineSmall)
                    Text(cardLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FormField(
                    label = "Monthly amount",
                    value = form.monthly,
                    onChange = { onEdit(form.copy(monthly = it.amount())) },
                    error = errors[EmiField.MONTHLY],
                    help = "The EMI line on your statement, GST included",
                    keyboard = KeyboardType.Decimal,
                    prefix = "₹ ",
                )
                FormField(
                    label = "Months",
                    value = form.months,
                    onChange = { onEdit(form.copy(months = it.digits(3))) },
                    error = errors[EmiField.MONTHS],
                    help = "How many EMIs in all, like 12",
                )
                FirstBillPicker(firstBill, onPick = { onEdit(form.copy(firstBill = it)) }, config = config)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = form.differentFirst,
                            role = Role.Checkbox,
                            onValueChange = { onEdit(form.copy(differentFirst = it)) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = form.differentFirst, onCheckedChange = null)
                    Text("The first EMI was a different amount", Modifier.padding(start = 8.dp))
                }
                if (form.differentFirst) {
                    FormField(
                        label = "First EMI amount",
                        value = form.firstMonth,
                        onChange = { onEdit(form.copy(firstMonth = it.amount())) },
                        error = errors[EmiField.FIRST_MONTH],
                        help = "Banks often add a few days' interest to the first one",
                        keyboard = KeyboardType.Decimal,
                        prefix = "₹ ",
                    )
                }
                FormField(
                    label = "Name (optional)",
                    value = form.name,
                    onChange = { onEdit(form.copy(name = it.take(30))) },
                    error = null,
                    help = "For you to recognise it, like Phone",
                    keyboard = KeyboardType.Text,
                    last = true,
                )
                if (plan != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(emiHint(plan, config, anchorDate), Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (editing) {
                    DeleteButton("Delete EMI", onClick = { confirmingDelete = true }, modifier = Modifier.fillMaxWidth())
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
            title = "Delete this EMI?",
            message = "Your bills will be counted without it. You can't undo this.",
            onDelete = {
                confirmingDelete = false
                onDelete()
            },
            onKeep = { confirmingDelete = false },
        )
    }
}

/** The statement the first EMI was on, moved one statement at a time. */
@Composable
private fun FirstBillPicker(day: LocalDate, onPick: (LocalDate) -> Unit, config: BillingConfig) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Text("First EMI was on the bill of", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(day.format(DAY_YEAR), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { onPick(previousStatement(day, config)) }) {
                    Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Earlier statement")
                }
                IconButton(onClick = { onPick(nextStatement(day, config)) }) {
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Later statement")
                }
            }
        }
    }
}

@Preview(name = "Add EMI", heightDp = 900)
@Composable
private fun EmiPreview() {
    DueNextBillTheme {
        EmiScreen(
            form = EmiForm("Phone", "238.52", "12", LocalDate.of(2026, 11, 8), differentFirst = true, firstMonth = "264.59"),
            cardLabel = "SBI Card •• 1111",
            config = BillingConfig(8, 20),
            anchorDate = LocalDate.of(2026, 12, 8),
            errors = emptyMap(),
            today = LocalDate.of(2026, 12, 20),
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}