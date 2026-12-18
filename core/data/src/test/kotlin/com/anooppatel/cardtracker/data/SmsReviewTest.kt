package com.anooppatel.cardtracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anooppatel.cardtracker.engine.EntryType
import com.anooppatel.cardtracker.engine.LedgerEntry
import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.StatementAnchor
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Masked real bank SMS, as in SmsImporterTest.
@RunWith(RobolectricTestRunner::class)
class SmsReviewTest {

    private lateinit var db: AppDatabase
    private lateinit var importer: SmsImporter
    private lateinit var review: SmsReview
    private lateinit var repository: CardRepository
    private var sbiId = 0L
    private var iciciId = 0L

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun day(month: Int, dayOfMonth: Int) = LocalDate.of(2026, month, dayOfMonth)
    private fun at(month: Int, dayOfMonth: Int, hour: Int = 10): Instant = day(month, dayOfMonth).atTime(hour, 0).atZone(zone).toInstant()
    private fun rs(rupees: Long, paise: Int = 0) = Paise.ofRupees(rupees, paise)

    private fun sbiSpend(last4: String = "1111", date: String = "01/10/26") =
        "Rs.407.90 spent on your SBI Credit Card ending $last4 at PHPIndianRailwaysCat on $date. " +
            "Trxn. not done by you? Report at https://sbicard.com/Dispute"

    private val sbiEmi = "Dear SBI Credit Cardholder, Your EMI Booking amount of Rs.2549.39 at AMAZONPAYINDIAP has been " +
        "converted to 12 EMIs at 17 percent reducing rate of interest and Processing Fee of Rs.0 on 12/10/2026. TnC apply."

    private fun iciciStatement(due: String = "03-NOV-26") = "ICICI Bank Credit Card XX2222 Statement is sent to " +
        "us*********00@example.com. Total of Rs 3,644.95 or minimum of Rs 190.00 is due by $due."

    private suspend fun import(body: String, sentAt: Instant, sender: String = "VM-SBICRD-S") =
        importer.import(IncomingSms(sender, body, sentAt))

    private suspend fun items() = review.observeItems().first()

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(at(12, 18), zone)
        importer = SmsImporter(db, clock)
        review = SmsReview(db)
        repository = CardRepository(db, clock)
        sbiId = repository.addCard(
            CardEntity(bank = "SBI", last4 = "1111", nickname = "SBI", statementDay = 8, dueOffsetDays = 20),
            StatementAnchor(day(9, 8), rs(3595)),
        )
        iciciId = repository.addCard(
            CardEntity(bank = "ICICI", last4 = "2222", nickname = "ICICI", statementDay = 16, dueOffsetDays = 18),
            StatementAnchor(day(9, 16), rs(998, 22)),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `a statement SMS waits with its total, minimum and the statement it belongs to`() = runTest {
        import(iciciStatement(), at(10, 16), sender = "AX-ICICIT-S")

        val item = items().single()
        item.card?.id shouldBe iciciId
        item.bank shouldBe "ICICI"
        // Due 3 Nov, 18 days after the 16 Oct statement
        item.kind shouldBe ReviewKind.Statement(rs(3644, 95), rs(190), day(11, 3), statementDate = day(10, 16))
        review.observeCount().first() shouldBe 1
    }

    @Test
    fun `a statement already entered needs nothing`() = runTest {
        // The 16 Sep statement, due 4 Oct, is the total entered with the card
        import(iciciStatement(due = "04-OCT-26"), at(9, 16), sender = "AX-ICICIT-S") shouldBe ImportResult.OLD
        items().shouldBeEmpty()
    }

    @Test
    fun `an EMI SMS waits, and adding the EMI marks the spend it came from`() = runTest {
        val spend = repository.addEntry(sbiId, LedgerEntry(EntryType.SPEND, rs(2549, 39), day(10, 10)), "Amazon")
        import(sbiEmi, at(10, 12))
        val item = items().single()
        item.kind shouldBe ReviewKind.Emi(rs(2549, 39), "AMAZONPAYINDIAP", 12, BigDecimal("17"), Paise.ZERO)

        review.emiAdded(item.id)

        repository.entry(spend)!!.convertedToEmi shouldBe true
        items().shouldBeEmpty()
        db.smsDao().byId(item.id)!!.status shouldBe SmsStatus.DONE
    }

    @Test
    fun `adding the EMI without its spend in your entries just finishes the SMS`() = runTest {
        import(sbiEmi, at(10, 12))
        review.emiAdded(items().single().id)
        items().shouldBeEmpty()
    }

    @Test
    fun `an SMS about a card you haven't added says which card`() = runTest {
        import(sbiSpend(last4 = "9999"), at(10, 1))

        val item = items().single()
        item.card.shouldBeNull()
        item.kind shouldBe ReviewKind.NewCard("SBI", "9999")
    }

    @Test
    fun `after you add that card, its spends are saved and its SMS stop waiting`() = runTest {
        import(sbiSpend(last4 = "9999"), at(10, 1))
        val newId = repository.addCard(
            CardEntity(bank = "SBI", last4 = "9999", nickname = "SBI 2", statementDay = 20, dueOffsetDays = 20),
            StatementAnchor(day(9, 20), Paise.ZERO),
        )

        importer.reconsider()

        items().shouldBeEmpty()
        db.ledgerDao().entries(newId).single().amountPaise shouldBe 40_790
        db.smsDao().all().single().status shouldBe SmsStatus.SAVED
    }

    @Test
    fun `a spend the app couldn't place waits with what it read`() = runTest {
        // Dated after the SMS arrived, so the app doesn't trust it
        import(sbiSpend(date = "05/10/26"), at(10, 1))

        items().single().kind shouldBe ReviewKind.Entry(EntryType.SPEND, rs(407, 90), day(10, 5), "PHPIndianRailwaysCat")
    }

    @Test
    fun `new wording waits as unknown`() = runTest {
        import("Your SBI Credit Card ending 1111 now has 500 reward points.", at(10, 2))

        val item = items().single()
        item.kind shouldBe ReviewKind.Unknown
        item.bank shouldBe "SBI"
    }

    @Test
    fun `dismissing or finishing an SMS takes it off the list, and it isn't read again`() = runTest {
        import(sbiSpend(last4 = "9999"), at(10, 1))
        import("Your SBI Credit Card ending 1111 now has 500 reward points.", at(10, 2))
        val (unknown, newCard) = items()

        review.dismiss(unknown.id)
        review.done(newCard.id)

        items().shouldBeEmpty()
        review.item(unknown.id).shouldBeNull()
        import(sbiSpend(last4 = "9999"), at(10, 1)) shouldBe ImportResult.ALREADY_READ
        db.smsDao().all().map { it.status }.toSet() shouldBe setOf(SmsStatus.DISMISSED, SmsStatus.DONE)
    }
}
