package com.anooppatel.cardtracker.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.anooppatel.cardtracker.R
import com.anooppatel.cardtracker.ui.theme.Danger
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import com.anooppatel.cardtracker.ui.theme.Warn

/** A button that deletes something for good: white text on red, the one place the app uses red. */
@Composable
fun DeleteButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
    ) { Text(text) }
}

/** Asks before deleting. Nothing is deleted unless you tap Delete; tapping outside or Keep closes it. */
@Composable
fun DeleteDialog(title: String, message: String, onDelete: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        icon = { Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = Warn) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = { Text(message) },
        confirmButton = { DeleteButton("Delete", onDelete) },
        dismissButton = { OutlinedButton(onClick = onKeep) { Text("Keep") } },
    )
}

@Preview(name = "Delete button")
@Composable
private fun DeleteButtonPreview() {
    DueNextBillTheme { DeleteButton("Delete card", {}, Modifier.fillMaxWidth()) }
}

@Preview(name = "Delete dialog")
@Composable
private fun DeleteDialogPreview() {
    DueNextBillTheme {
        DeleteDialog(
            title = "Delete SBI Card?",
            message = "This removes SBI Card, its statement totals and the 3 entries you added. You can't undo this.",
            onDelete = {},
            onKeep = {},
        )
    }
}