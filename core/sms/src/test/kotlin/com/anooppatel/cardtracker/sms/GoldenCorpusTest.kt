package com.anooppatel.cardtracker.sms

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

// One test per real message in GoldenCorpus.kt, named after it.
class GoldenCorpusTest {

    @TestFactory
    fun `every real SMS is read as expected`(): List<DynamicTest> = GOLDEN_CORPUS.map { sms ->
        DynamicTest.dynamicTest(sms.name) {
            parseSms(sms.sender, sms.body, sms.receivedOn) shouldBe sms.expected
        }
    }

    @TestFactory
    fun `each parsed SMS still reads the same with a different header prefix and no suffix`(): List<DynamicTest> =
        GOLDEN_CORPUS.filter { it.expected is SmsResult.Parsed }.map { sms ->
            DynamicTest.dynamicTest(sms.name) {
                val bare = sms.sender.split('-').first { it.length == 6 } // "VM-SBICRD-S" -> "SBICRD"
                parseSms("JD-$bare", sms.body, sms.receivedOn) shouldBe sms.expected
                parseSms(bare, sms.body, sms.receivedOn) shouldBe sms.expected
            }
        }
}
