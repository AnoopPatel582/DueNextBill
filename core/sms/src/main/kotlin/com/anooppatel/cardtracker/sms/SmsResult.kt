package com.anooppatel.cardtracker.sms

/** What [parseSms] made of one message. */
sealed interface SmsResult {

    /** A card event the app can use. */
    data class Parsed(val event: CardEvent) : SmsResult

    /**
     * From a card sender we know and about a card, but in words no template matches yet: a new kind of
     * message, or the bank changed its wording. The app should ask you about it, not guess.
     */
    data class Unrecognised(val bank: Bank) : SmsResult

    /** Not a card event. The message should be dropped and never stored. */
    data class Ignored(val reason: IgnoreReason) : SmsResult
}

enum class IgnoreReason {
    /** Not from a bank sender we know. A message from a phone number can't pose as one. */
    UNKNOWN_SENDER,

    /** A one-time password. Never kept, whoever sent it. */
    OTP,

    /** A bank's promotional header (ending in -P): offers, never transactions. */
    PROMOTION,

    /** About a bank account, not a card, like SBI net banking paying the card bill. The card's own SMS covers it. */
    NOT_A_CARD,

    /** Far longer than any bank alert. Not read, so an odd message can't slow the parser down. */
    TOO_LONG,
}
