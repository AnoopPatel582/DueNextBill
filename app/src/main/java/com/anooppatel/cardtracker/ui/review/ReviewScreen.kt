package com.anooppatel.cardtracker.ui.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.data.SmsReview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** The route to the list of bank SMS the app wasn't sure about. */
@Serializable
data object ReviewSms

@HiltViewModel
class ReviewViewModel @Inject constructor(private val review: SmsReview) : ViewModel() {

    /** Null while loading. */
    val rows: StateFlow<List<ReviewRow>?> = review.observeItems()
        .map { items -> items.map(::reviewRow) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    fun dismiss(id: Long) {
        viewModelScope.launch { review.dismiss(id) }
    }
}

@Composable
fun ReviewScreen(onBack: () -> Unit, onAction: (smsId: Long, ReviewAction) -> Unit, viewModel: ReviewViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    ReviewScreen(rows, onBack, onAction, viewModel::dismiss)
}

@Composable
fun ReviewScreen(
    rows: List<ReviewRow>?,
    onBack: () -> Unit,
    onAction: (smsId: Long, ReviewAction) -> Unit = { _, _ -> },
    onDismiss: (smsId: Long) -> Unit = {},
) {
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back") }
                    Text("Bank SMS to check", style = MaterialTheme.typography.headlineSmall)
                }
            }
            if (rows == null) return@LazyColumn
            if (rows.isEmpty()) {
                item {
                    Text(
                        "Nothing to check. The app adds the SMS it's sure about by itself.",
                        modifier = Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                return@LazyColumn
            }
            item {
                Text(
                    "The app wasn't sure about these, so it added nothing from them.",
                    modifier = Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(rows, key = { it.id }) { row -> ReviewCard(row, onAction, onDismiss) }
        }
    }
}

@Composable
private fun ReviewCard(row: ReviewRow, onAction: (Long, ReviewAction) -> Unit, onDismiss: (Long) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(row.from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(row.title, style = MaterialTheme.typography.titleMedium)
            Text(row.detail, style = MaterialTheme.typography.bodyMedium)
            // The bank's own words, so you can judge for yourself
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    row.sms,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onAction(row.id, row.action) }) { Text(row.action.label) }
                TextButton(onClick = { onDismiss(row.id) }) { Text("Dismiss") }
            }
        }
    }
}
