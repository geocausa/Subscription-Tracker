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
        get() = ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(renewalDate))

    fun nextRenewalAfter(date: String): String {
        val today = LocalDate.now()
        var next = if (period == BillingPeriod.MONTHLY) {
            nextMonthlyRenewal(LocalDate.parse(date), billingDay ?: billingDayFromDate(date))
        } else {
            LocalDate.parse(date).plusYears(1)
        }

        while (!next.isAfter(today)) {
            next = if (period == BillingPeriod.MONTHLY) {
                nextMonthlyRenewal(next, billingDay ?: billingDayFromDate(date))
            } else {
                next.plusYears(1)
            }
        }

        return next.toString()
    }

    companion object {
        fun billingDayFromDate(date: String): Int = LocalDate.parse(date).dayOfMonth

        private fun nextMonthlyRenewal(currentDate: LocalDate, billingDay: Int): LocalDate {
            val nextMonth = YearMonth.from(currentDate).plusMonths(1)
            return nextMonth.atDay(billingDay.coerceAtMost(nextMonth.lengthOfMonth()))
        }
    }
}

enum class BillingPeriod {
    MONTHLY,
    YEARLY
}
