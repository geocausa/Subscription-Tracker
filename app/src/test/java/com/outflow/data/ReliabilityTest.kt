package com.outflow.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReliabilityTest {
    private val sample = Subscription(id = 1, name = "Test", icon = "*", colorHex = "#123456",
        price = 1.0, period = BillingPeriod.MONTHLY, renewalDate = "2027-01-31",
        reminderMinutes = 0, billingDay = 31)
    private val header = "name,icon,colorHex,price,period,renewalDate,currency,reminderMinutes,reminderHour,reminderMinute,useVibration,useSound,category,isTrial,trialEndsOn,isPaidByOthers,presetId,billingDay,notes"

    @Test fun invalidCsvValuesRejected() {
        val row = CsvManager.toCsvRow(sample)
        for ((index, value) in listOf(3 to "-1", 3 to "Infinity", 3 to "NaN",
            7 to "-1", 8 to "99", 9 to "60", 6 to "\"\"", 2 to "\"bad\"")) {
            val bad = row.split(",").toMutableList().apply { set(index, value) }.joinToString(",")
            assertThrows(IllegalArgumentException::class.java) { CsvManager.parseCsvRow(bad) }
        }
    }

    @Test fun headerVersionsAndBom() {
        CsvManager.validateHeader(header)
        CsvManager.validateHeader("\uFEFF" + header)
        CsvManager.validateHeader(header.substringBeforeLast(','))
        CsvManager.validateHeader(header.split(',').take(12).joinToString(","))
        assertThrows(IllegalArgumentException::class.java) { CsvManager.validateHeader("random,columns") }
    }

    @Test fun allStringFieldsRoundTrip() {
        val item = sample.copy(id=0, currency="test, currency", category="Other, \"custom\"",
            notes="multi\nline")
        assertEquals(item, CsvManager.parseCsvRow(CsvManager.toCsvRow(item)))
    }

    @Test fun multiCurrencyHistoryNeverMixed() {
        val history = listOf(
            RenewalHistory(1,1,"2026-12-10",0.1,"£",BillingPeriod.MONTHLY),
            RenewalHistory(2,1,"2026-12-10",0.2,"£",BillingPeriod.MONTHLY),
            RenewalHistory(3,1,"2026-12-10",5.0,"€",BillingPeriod.MONTHLY))
        assertEquals(mapOf("£" to 0.3,"€" to 5.0), history.totalsByCurrency())
    }

    @Test fun monthlyAnchorAndAnnualLeapAnchor() {
        val today = LocalDate.of(2026,12,10)
        val feb = sample.nextRenewalAfter("2027-01-31",today)
        assertEquals("2027-02-28",feb)
        assertEquals("2027-03-31",sample.nextRenewalAfter(feb,today))
        val yearly = sample.copy(period=BillingPeriod.YEARLY,billingDay=29)
        var d="2028-02-29"
        repeat(4){ d=yearly.nextRenewalAfter(d,today) }
        assertEquals("2032-02-29",d)
        assertEquals("2027-01-31",sample.nextRenewalAfter("1900-01-31",today.plusDays(21)))
    }
    @Test fun malformedQuotingAndRowWidthRejected() {
        val row = CsvManager.toCsvRow(sample)
        assertThrows(IllegalArgumentException::class.java) { CsvManager.parseCsvRow(row.replaceFirst("\"Test\"", "\"Test\"tail")) }
        assertThrows(IllegalArgumentException::class.java) { CsvManager.parseCsvRow(row.substringBeforeLast(','),19) }
    }

    @Test fun allCurrenciesHaveIndependentRecurringTotals() {
        val records = listOf(sample.copy(currency="£",price=0.1),sample.copy(currency="£",price=0.2),
            sample.copy(currency="€",price=12.0,period=BillingPeriod.YEARLY))
        val totals = recurringTotals(records).associateBy { it.currency }
        assertEquals(2,totals.size)
        assertEquals(0.3,totals.getValue("£").monthly,0.0)
        assertEquals(3.6,totals.getValue("£").yearly,0.0)
        assertEquals(1.0,totals.getValue("€").monthly,0.0)
        assertEquals(12.0,totals.getValue("€").yearly,0.0)
        assertTrue(recurringTotals(listOf(sample.copy(price=Double.POSITIVE_INFINITY))).single().monthly.isNaN())
    }
}
