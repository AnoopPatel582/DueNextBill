package com.anooppatel.cardtracker.ui

import com.anooppatel.cardtracker.engine.Paise

/** An amount as you would type it in a form: "2957" or "3644.95", without ₹ or commas. */
fun Paise.typed(): String {
    val rupees = value / 100
    val paise = value % 100
    return if (paise == 0L) "$rupees" else "$rupees." + "$paise".padStart(2, '0')
}
