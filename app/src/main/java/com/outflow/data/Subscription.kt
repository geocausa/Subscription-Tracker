package com.outflow.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Entity(tableName = "subscriptions")
data class Subscription(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val colorHex: String,
    val price: Double,
    val period: BillingPeriod,
    val renewalDate: String,
    val currency: String = "£",
    val reminderMinutes: Int,
    val reminderHour: Int = 9,
    val reminderMinute: Int = 0,
    val useVibration: Boolean = true,
    val useSound: Boolean = true,
    // Stores the stable Category.storageValue key, not a localized display string.
    val category: String = Category.OTHER.storageValue,
    val isTrial: Boolean = false,
    val trialEndsOn: String? = null,
    val isPaidByOthers: Boolean = false,
    val presetId: String? = null,
    val billingDay: Int? = null,
    val notes: String? = null
) {
    val monthlyPrice: Double
        get() = if (period == BillingPeriod.YEARLY) price / 12.0 else price

    val yearlyPrice: Double
        get() = if (period == BillingPeriod.YEARLY) price else price * 12.0

    val daysUntilRenewal: Long
        get() = runCatching { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(renewalDate)) }.getOrDefault(Long.MIN_VALUE)

    fun nextRenewalAfter(date: String, today: LocalDate = LocalDate.now()): String {
        val base = LocalDate.parse(date)
        val anchor = billingDay ?: base.dayOfMonth
        fun at(month: YearMonth) = month.atDay(anchor.coerceAtMost(month.lengthOfMonth()))
        var month = YearMonth.from(base).plusMonths(if (period == BillingPeriod.MONTHLY) 1 else 12)
        val target = YearMonth.from(today)
        if (month < target) {
            val months = ChronoUnit.MONTHS.between(month, target)
            month = if (period == BillingPeriod.MONTHLY) target else month.plusMonths((months / 12) * 12)
        }
        var next = at(month)
        while (!next.isAfter(today)) {
            month = month.plusMonths(if (period == BillingPeriod.MONTHLY) 1 else 12)
            next = at(month)
        }
        return next.toString()
    }

    companion object {
        fun billingDayFromDate(date: String): Int = LocalDate.parse(date).dayOfMonth

    }
}

enum class BillingPeriod {
    MONTHLY,
    YEARLY
}
