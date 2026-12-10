package com.outflow.data

import java.time.LocalDate

internal object SubscriptionValidation {
    fun validName(value: String) = value.isNotBlank() && value.length <= 2000
    fun validMoney(value: Double) = value.isFinite() && value >= 0 && value <= 1_000_000_000_000.0
    fun validCurrency(value: String) = value.isNotBlank() && value.length <= 64
    fun date(value: String) { require(LocalDate.parse(value).year in 1..9999) { "Invalid date" } }
    fun requireValid(s: Subscription) {
        require(validName(s.name)) { "Invalid name" }
        require(validMoney(s.price)) { "Invalid price" }
        require(validCurrency(s.currency)) { "Invalid currency" }
        require(s.reminderMinutes >= 0 && s.reminderHour in 0..23 && s.reminderMinute in 0..59) { "Invalid reminder" }
        require(s.billingDay == null || s.billingDay in 1..31) { "Invalid billing day" }
        require(s.colorHex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) { "Invalid colour" }
        date(s.renewalDate)
        s.trialEndsOn?.let(::date)
    }
}
