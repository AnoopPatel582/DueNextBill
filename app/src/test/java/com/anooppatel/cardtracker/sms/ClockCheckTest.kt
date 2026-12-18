package com.anooppatel.cardtracker.sms

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Duration

class ClockCheckTest {

    private val minute = Duration.ofMinutes(1).toMillis()
    private val hour = Duration.ofHours(1).toMillis()
    private val day = Duration.ofDays(1).toMillis()

    // A bank SMS sent at network time 1,000,000,000,000 arrived when the phone had been on for 5,000 ms
    private val reading = NetworkTime(sentAt = 1_000_000_000_000, elapsedAt = 5_000, bootCount = 3)

    @Test
    fun `the network's time moves on with the time since switching on, whatever the phone's date says`() {
        // 10 minutes later, the phone shows the same time as the network
        clockSkew(reading, elapsedNow = 5_000 + 10 * minute, bootCount = 3, phoneNow = reading.sentAt + 10 * minute) shouldBe 0
        // The phone's date is a day behind
        clockSkew(reading, elapsedNow = 5_000 + 10 * minute, bootCount = 3, phoneNow = reading.sentAt + 10 * minute - day) shouldBe -day
    }

    @Test
    fun `a reading from before the phone restarted can't be used`() {
        clockSkew(reading, elapsedNow = 9_000, bootCount = 4, phoneNow = reading.sentAt).shouldBeNull()
        clockSkew(reading, elapsedNow = 1_000, bootCount = 3, phoneNow = reading.sentAt).shouldBeNull()
    }

    @Test
    fun `behind the network by over an hour is wrong, a few minutes isn't`() {
        clockLooksWrong(-2 * hour, automaticTime = true) shouldBe true
        clockLooksWrong(-5 * minute, automaticTime = true) shouldBe false
    }

    @Test
    fun `ahead counts only past a day, and only with automatic time off`() {
        // An SMS that waited while the phone was off looks old: with automatic time on, the phone is right
        clockLooksWrong(3 * day, automaticTime = true) shouldBe false
        clockLooksWrong(3 * day, automaticTime = false) shouldBe true
        clockLooksWrong(2 * hour, automaticTime = false) shouldBe false
    }

    @Test
    fun `without a reading there is nothing to say`() {
        clockLooksWrong(null, automaticTime = false) shouldBe false
    }
}
