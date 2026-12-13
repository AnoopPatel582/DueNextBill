package com.anooppatel.cardtracker.ui

import java.time.format.DateTimeFormatter
import java.util.Locale

/** "8 Nov": how dates look everywhere in the app. */
internal val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
