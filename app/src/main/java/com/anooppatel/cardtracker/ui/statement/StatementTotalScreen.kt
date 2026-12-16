package com.anooppatel.cardtracker.ui.statement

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.ui.FormField
import com.anooppatel.cardtracker.ui.addcard.amount
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import com.anooppatel.cardtracker.ui.theme.Ok
import com.anooppatel.cardtracker.ui.theme.OkSoft
import java.time.LocalDate

/** [onDone] runs after saving, and when you close the screen without saving. */
@Composable
fun StatementTotalScreen(onDone: () -> Unit, viewModel: StatementTotalViewModel = hiltViewModel()) {
    val ledger by viewModel.ledger.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel.saved) { if (viewModel.saved) onDone() }
    StatementTotalScreen(
        state = statementUiState(ledger ?: return, viewModel.form, viewModel.today),
        form = viewModel.form,
        error = viewModel.error,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onClose = onDone,
    )
}

@Composable
fun StatementTotalScreen(
    state: StatementUiState,
    form: StatementForm,
    error: String?,
    onEdit: (StatementForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Close") }
                Text("Statement total", style = MaterialTheme.typography.headlineSmall)
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = buildAnnotatedString {
                        append("Copy the ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Total Amount Due") }
                        append(" from your bank's statement or SMS. We count everything after it.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Info("Card", state.card)
                when (state.dates.size) {
                    0 -> Info("Statement date", "None yet: your phone's date is before your last statement")
                    1 -> Info("Statement date", state.dates.single().label)
                    else -> DateChoices(state.dates, state.date) { onEdit(form.copy(date = it, billedLater = null)) }
                }
                FormField(
                    label = "Total amount due",
                    value = form.total,
                    onChange = { onEdit(form.copy(total = it.amount())) },
                    error = error,
                    keyboard = KeyboardType.Decimal,
                    prefix = "₹ ",
                    last = true,
                    textStyle = MaterialTheme.typography.headlineMedium,
                )
                state.comparison?.let { ComparisonBox(it) }
                Text(
                    "If the numbers differ, the bank's total is what counts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.spends.isNotEmpty()) {
                    LateSpends(state.spends, state.nextStatement) { id ->
                        val ticked = state.spends.filter { it.ticked }.map { it.id }.toSet()
                        onEdit(form.copy(billedLater = if (id in ticked) ticked - id else ticked + id))
                    }
                }
            }
            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Save statement") }
        }
    }
}

@Composable
private fun Info(label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun DateChoices(dates: List<DateChoice>, selected: LocalDate?, onPick: (LocalDate) -> Unit) {
    Column {
        Text("Statement date", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dates.forEach { FilterChip(selected = it.date == selected, onClick = { onPick(it.date) }, label = { Text(it.label) }) }
        }
    }
}

@Composable
private fun ComparisonBox(comparison: Comparison) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (comparison.matches) OkSoft else MaterialTheme.colorScheme.surface,
        border = if (comparison.matches) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                comparison.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (comparison.matches) Ok else MaterialTheme.colorScheme.onSurface,
            )
            Text(comparison.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Spends from just before the statement. A ticked one isn't on it: it's counted on the next bill. */
@Composable
private fun LateSpends(spends: List<NearSpend>, nextStatement: String, onToggle: (Long) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Not on this statement?", style = MaterialTheme.typography.titleSmall)
                Text(
                    "These spends were close to the statement date. Tick any the statement doesn't list, " +
                            "and we'll count them on the $nextStatement bill.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            spends.forEach { spend ->
                Row(
                    // The whole row is one checkbox, so it's easy to tap and TalkBack reads it as one
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = spend.ticked, role = Role.Checkbox, onValueChange = { onToggle(spend.id) })
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = spend.ticked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Column {
                        Text(spend.text, style = MaterialTheme.typography.bodyLarge)
                        Text(spend.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// Sample states for Android Studio's preview pane.

@Preview(name = "Matches")
@Composable
private fun StatementMatchesPreview() {
    DueNextBillTheme {
        StatementTotalScreen(
            state = StatementUiState(
                card = "SBI •• 1111",
                dates = listOf(DateChoice(LocalDate.of(2026, 11, 8), "8 Nov")),
                date = LocalDate.of(2026, 11, 8),
                comparison = Comparison("Matches our estimate exactly.", "We predicted ₹2,957.20 for this bill.", true),
                spends = emptyList(),
                nextStatement = "8 Dec",
            ),
            form = StatementForm(total = "2957.20"),
            error = null,
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}

@Preview(name = "A spend billed later")
@Composable
private fun StatementLatePreview() {
    DueNextBillTheme {
        StatementTotalScreen(
            state = StatementUiState(
                card = "SBI •• 1111",
                dates = listOf(DateChoice(LocalDate.of(2026, 12, 8), "8 Dec"), DateChoice(LocalDate.of(2027, 1, 8), "Today, 8 Jan")),
                date = LocalDate.of(2026, 12, 8),
                comparison = Comparison(
                    "₹450.00 less than our estimate.",
                    "We predicted ₹3,407.00 for this bill. Usually that's a refund you haven't added, or a spend the bank will bill next time.",
                    false,
                ),
                spends = listOf(NearSpend(1, "₹450.00 · Swiggy", "7 Dec", ticked = false)),
                nextStatement = "8 Jan",
            ),
            form = StatementForm(total = "2957"),
            error = null,
            onEdit = {},
            onSave = {},
            onClose = {},
        )
    }
}