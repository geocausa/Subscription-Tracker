package com.outflow.notifications

import com.outflow.data.Subscription
import com.outflow.data.SubscriptionValidation
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

internal data class ReminderPlan(
    val subscriptionId: Long, val trial: Boolean, val date: String,
    val deliveryKey: String, val trigger: Instant
) {
    val name get() = (if (trial) "trial_" else "reminder_") + subscriptionId
    val notificationTag get() = (if (trial) "trial_" else "renewal_") + subscriptionId
    val scheduleTag get() = "plan:" + deliveryKey + ":" + trigger.toEpochMilli()

    companion object {
        fun forSubscription(s: Subscription, trial: Boolean, zone: ZoneId, now: Instant): ReminderPlan? {
            if (s.reminderMinutes <= 0 || (trial && !s.isTrial)) return null
            if (s.reminderHour !in 0..23 || s.reminderMinute !in 0..59 ||
                !SubscriptionValidation.validMoney(s.price)) return null
            val dateText = if (trial) s.trialEndsOn ?: return null else s.renewalDate
            val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return null
            if (date.year !in 1..9999 || date.isBefore(now.atZone(zone).toLocalDate())) return null
            val local = LocalDateTime.of(date, LocalTime.of(s.reminderHour, s.reminderMinute))
                .minusMinutes(s.reminderMinutes.toLong())
            val key = listOf(s.id, trial, dateText, s.reminderMinutes, s.reminderHour, s.reminderMinute).joinToString(":")
            return ReminderPlan(s.id, trial, dateText, key, local.atZone(zone).toInstant())
        }
    }
}
