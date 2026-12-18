package com.anooppatel.cardtracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// The SMS here are real bank messages with the card numbers, references and email masked (see :core:sms GoldenCorpus).
@RunWith(RobolectricTestRunner::class)
class SmsImporterTest {

    private lateinit var db: AppDatabase
    private lateinit var importer: SmsImporter
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var iciciId = 0L

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun day(month: Int, dayOfMonth: Int) = LocalDate.of(2026, month, dayOfMonth)
    private fun at(month: Int, dayOfMonth: Int, hour: Int = 10, minute: Int = 0): Instant =
        day(month, dayOfMonth).atTime(hour, minute).atZone(zone).toInstant()

    private fun sbiSpend(amount: String = "407.90", last4: String = "1111", date: String = "01/10/26") =
        "Rs.$amount spent on your SBI Credit Card ending $last4 at PHPIndianRailwaysCat on $date. " +
            "Trxn. not done by you? Report at https://sbicard.com/Dispute"

    private val sbiPaymentProcessed = "Dear SBI Cardholder, payment of Rs. 3595.00 for your SBI Credit Card has been " +
        "successfully processed. ref no : ESBI00TEST0001."
    private val sbiPaymentPayNet = "We have received payment of Rs.3,595.00 via PayNet & the same has been credited to " +
        "your SBI Credit Card. Your available limit is Rs.99,899.68."
    private val sbiEmi = "Dear SBI Credit Cardholder, Your EMI Booking amount of Rs.2549.39 at AMAZONPAYINDIAP has been " +
        "converted to 12 EMIs at 17 percent reducing rate of interest and Processing Fee of Rs.0 on 12/10/2026. TnC apply."
    private val iciciStatement = "ICICI Bank Credit Card XX2222 Statement is sent to us*********00@example.com. Total of " +
        "Rs 3,644.95 or minimum of Rs 190.00 is due by 03-NOV-26."

    private suspend fun import(body: String, sentAt: Instant, sender: String = "VM-SBICRD-S") =
        importer.import(IncomingSms(sender, body, sentAt))

    private suspend fun entries(cardId: Long = sbiId) = db.ledgerDao().entries(cardId)
    private suspend fun messages() = db.smsDao().all()

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(at(12, 18), zone)
        importer = SmsImporter(db, clock)
        repository = CardRepository(db, clock)
        // Both cards start from a September statement, so the October SMS below are after it
        sbiId = repository.addCard(
            CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI", statementDay = 8, dueOffsetDays = 20),
            StatementAnchor(day(9, 8), Paise.ofRupees(3595)),
        )
        iciciId = repository.addCard(
            CardEntity(bank = "ICICI", last4 = "2222", nickname = "ICICI", statementDay = 16, dueOffsetDays = 18),
            StatementAnchor(day(9, 16), Paise.ofRupees(998, 22)),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `a spend becomes an entry on its card, linked to the SMS`() = runTest {
        import(sbiSpend(), at(10, 1)) shouldBe ImportResult.SAVED

        val entry = entries().single()
        entry.type shouldBe EntryType.SPEND
        entry.amountPaise shouldBe 40_790
        entry.date shouldBe day(10, 1)
        entry.description shouldBe "PHPIndianRailwaysCat"
        val sms = messages().single()
        sms.status shouldBe SmsStatus.SAVED
        sms.cardId shouldBe sbiId
        sms.entryId shouldBe entry.id
        sms.receivedOn shouldBe day(10, 1)
    }

    @Test
    fun `an SMS read twice, live and then from the inbox, is saved once`() = runTest {
        import(sbiSpend(), at(10, 1)) shouldBe ImportResult.SAVED
        import(sbiSpend(), at(10, 1)) shouldBe ImportResult.ALREADY_READ
        // A long SMS in parts can carry a slightly different time in the inbox
        import(sbiSpend(), at(10, 1, minute = 1)) shouldBe ImportResult.ALREADY_READ

        entries() shouldHaveSize 1
        messages() shouldHaveSize 1
    }

    @Test
    fun `two SMS for the same amount on the same day are two spends`() = runTest {
        import(sbiSpend(), at(10, 1, hour = 9)) shouldBe ImportResult.SAVED
        import(sbiSpend(), at(10, 1, hour = 18)) shouldBe ImportResult.SAVED

        entries() shouldHaveSize 2
    }

    @Test
    fun `SBI's two SMS for one payment save one payment`() = runTest {
        import(sbiPaymentProcessed, at(10, 10, hour = 11)) shouldBe ImportResult.SAVED
        import(sbiPaymentPayNet, at(10, 10, hour = 13)) shouldBe ImportResult.MATCHED

        val payment = entries().single()
        payment.type shouldBe EntryType.PAYMENT
        payment.amountPaise shouldBe 359_500
        messages().map { it.entryId } shouldBe listOf(payment.id, payment.id)
    }

    @Test
    fun `a spend you typed in yourself is matched, not counted twice`() = runTest {
        // Typed in a day late, with the day you typed it
        val typed = repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, Paise.ofRupees(407, 90), day(10, 2)), "Train")

        import(sbiSpend(), at(10, 1)) shouldBe ImportResult.MATCHED

        entries().single().id shouldBe typed
        entries().single().description shouldBe "Train" // your words stay
        messages().single().entryId shouldBe typed
    }

    @Test
    fun `a payment without the card number goes to your only SBI card`() = runTest {
        import(sbiPaymentProcessed, at(10, 10)) shouldBe ImportResult.SAVED
        entries(sbiId) shouldHaveSize 1
    }

    @Test
    fun `with two SBI cards, a payment without the card number waits for you`() = runTest {
        repository.addCard(
            CardEntity(bank = "SBI", last4 = "3333", nickname = "SBI 2", statementDay = 20, dueOffsetDays = 20),
            StatementAnchor(day(9, 20), Paise.ZERO),
        )

        import(sbiPaymentProcessed, at(10, 10)) shouldBe ImportResult.REVIEW

        entries(sbiId).shouldBeEmpty()
        messages().single().cardId.shouldBeNull()
    }

    @Test
    fun `a spend on a card you haven't added waits for you`() = runTest {
        import(sbiSpend(last4 = "9999"), at(10, 1)) shouldBe ImportResult.REVIEW

        entries().shouldBeEmpty()
        messages().single().status shouldBe SmsStatus.REVIEW
    }

    @Test
    fun `a statement or an EMI waits for you, already linked to its card`() = runTest {
        import(iciciStatement, at(10, 16), sender = "AX-ICICIT-S") shouldBe ImportResult.REVIEW
        import(sbiEmi, at(10, 12)) shouldBe ImportResult.REVIEW

        messages().map { it.cardId } shouldBe listOf(sbiId, iciciId) // oldest first: the EMI SMS came first
        entries(sbiId).shouldBeEmpty()
        entries(iciciId).shouldBeEmpty()
    }

    @Test
    fun `new wording waits for you, while OTPs, offers and account alerts are never kept`() = runTest {
        import("Your SBI Credit Card ending 1111 now has 500 reward points.", at(10, 2)) shouldBe ImportResult.REVIEW
        import("123456 is the OTP for your SBI Credit Card ending 1111. Do not share it.", at(10, 3)) shouldBe ImportResult.IGNORED
        import(sbiSpend(), at(10, 4), sender = "VM-SBICRD-P") shouldBe ImportResult.IGNORED
        import(sbiSpend(), at(10, 5), sender = "+919876543210") shouldBe ImportResult.IGNORED
        import("Your ICICI Bank Acct XX000 is debited with INR 500.00.", at(10, 6), sender = "AX-ICICIT-S") shouldBe
            ImportResult.IGNORED

        messages().map { it.status } shouldBe listOf(SmsStatus.REVIEW)
    }

    @Test
    fun `a spend already in the last statement total isn't added again`() = runTest {
        import(sbiSpend(date = "08/09/26"), at(9, 8)) shouldBe ImportResult.OLD

        entries().shouldBeEmpty()
        messages().single().cardId shouldBe sbiId
    }

    @Test
    fun `a spend dated after the SMS arrived waits for you`() = runTest {
        import(sbiSpend(date = "05/10/26"), at(10, 1)) shouldBe ImportResult.REVIEW
        entries().shouldBeEmpty()
    }

    @Test
    fun `an entry you deleted doesn't come back when the inbox is read again`() = runTest {
        import(sbiSpend(), at(10, 1))
        repository.deleteEntry(entries().single().id)

        import(sbiSpend(), at(10, 1)) shouldBe ImportResult.ALREADY_READ

        entries().shouldBeEmpty()
        messages().single().entryId.shouldBeNull()
    }

    @Test
    fun `after 180 days the text of an SMS is forgotten, unless it still waits for you`() = runTest {
        import(sbiSpend(date = "15/06/26"), at(6, 15)) // 186 days before "today", 18 Dec
        import("Your SBI Credit Card ending 1111 now has 500 reward points.", at(6, 16)) // waits for you
        import(sbiSpend(date = "01/10/26"), at(10, 1))

        importer.forgetOldText() shouldBe 1

        messages().map { it.body.isEmpty() } shouldBe listOf(true, false, false)
        // Still recognised, so reading the inbox again doesn't add it twice
        import(sbiSpend(date = "15/06/26"), at(6, 15)) shouldBe ImportResult.ALREADY_READ
        importer.forgetOldText() shouldBe 0
    }

    @Test
    fun `reading the inbox starts from the newest SMS already read`() = runTest {
        importer.latestSentAt().shouldBeNull()
        import(sbiSpend(), at(10, 1))
        import(sbiPaymentProcessed, at(10, 10))

        importer.latestSentAt() shouldBe at(10, 10)
    }
}
