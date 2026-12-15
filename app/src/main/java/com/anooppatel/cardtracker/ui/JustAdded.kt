package com.anooppatel.cardtracker.ui

import java.io.Serializable

/** Handed back to Home after saving an entry, so Home can say what was added and offer Undo. */
data class JustAdded(val entryId: Long, val message: String) : Serializable
