package com.outflow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvNotesTest {
    private fun subscription(notes: String? = null) = Subscription(
        name = "Custom service",
        icon = "⭐",
        colorHex = "#4F7BE8",
        price = 5.99,
        period = BillingPeriod.MONTHLY,
        renewalDate = "2027-01-10",
        reminderMinutes = 0,
        billingDay = 10,
        notes = notes
    )

    @Test fun notesRoundTrip() {
        val note = "Promo, ends \"soon\".\nReview before renewal.\r\n£5.99 → £9.99"
        val original = subscription(note)
        val records = CsvRecords.read(("header\r\n" + CsvManager.toCsvRow(original) +
            "\r\n" + CsvManager.toCsvRow(subscription()) + "\r\n").reader()).toList()
        assertEquals(3, records.size)
        assertEquals(original, CsvManager.parseCsvRow(records[1]))
        assertNull(CsvManager.parseCsvRow(records[2]).notes)
    }

    @Test fun oldBackupWithoutNotes() {
        val row = CsvManager.toCsvRow(subscription()).substringBeforeLast(',')
        assertNull(CsvManager.parseCsvRow(row).notes)
        assertEquals(10, CsvManager.parseCsvRow(row).billingDay)
    }

    @Test fun blankNotesAreOptional() {
        assertNull(CsvManager.parseCsvRow(CsvManager.toCsvRow(subscription(" \n "))).notes)
    }

    @Test fun unterminatedQuoteIsNotSilentlyAccepted() {
        val row = CsvManager.toCsvRow(subscription()).dropLast(1)
        val records = CsvRecords.read(row.reader()).toList()
        assertEquals(1, records.size)
        assertThrows(IllegalArgumentException::class.java) { CsvManager.parseCsvRow(records.single()) }
    }

    @Test fun recordSeparatorsAndEscapedQuotes() {
        assertEquals(
            listOf("a,b", "\"x\"\"y\",z", "c,d", "e,f"),
            CsvRecords.read("a,b\r\n\"x\"\"y\",z\rc,d\ne,f".reader()).toList()
        )
    }
}
