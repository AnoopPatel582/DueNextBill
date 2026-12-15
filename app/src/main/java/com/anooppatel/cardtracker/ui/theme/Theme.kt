package com.anooppatel.cardtracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = BrandSoft,
    onPrimaryContainer = BrandDeep,
    secondaryContainer = BrandSoft,
    onSecondaryContainer = BrandDeep,
    background = Surface2,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = Surface2,
    onSurfaceVariant = Ink2,
    outline = Ink3,
    outlineVariant = Line,
    // Dialogs, menus and the calendar use these. Material's defaults are lavender, which isn't our palette.
    surfaceContainerLowest = Surface,
    surfaceContainerLow = Surface2,
    surfaceContainer = Surface2,
    surfaceContainerHigh = Surface,
    surfaceContainerHighest = Line,
    inversePrimary = BrandSoft, // the Undo button on the dark snackbar
    error = Warn, // form hints are amber: something to fix, not an alarm
    onError = Color.White,
)

/**
 * The app's look. Always the designed light palette: no wallpaper-based dynamic colour, so
 * paid / may-move / estimate colours always mean the same thing. A dark palette can come later.
 */
@Composable
fun DueNextBillTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        typography = Typography,
        content = content,
    )
}