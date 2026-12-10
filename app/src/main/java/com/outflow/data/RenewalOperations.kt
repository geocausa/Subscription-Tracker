package com.outflow.data

import androidx.room.withTransaction
import java.time.LocalDate

/** Reject a stale second tap; record history and advance the date together. */
internal suspend fun OutflowDatabase.confirmRenewal(
    expected: Subscription, today: LocalDate = LocalDate.now()
): Subscription? = withTransaction {
    val current = subscriptionDao().getById(expected.id) ?: return@withTransaction null
    if (current != expected) return@withTransaction null
    SubscriptionValidation.requireValid(current)
    val updated = current.copy(
        renewalDate = current.nextRenewalAfter(current.renewalDate, today),
        isTrial = false, trialEndsOn = null
    )
    renewalHistoryDao().insert(RenewalHistory(
        subscriptionId = current.id, confirmedOn = today.toString(),
        amountPaid = current.price, currency = current.currency, period = current.period
    ))
    subscriptionDao().update(updated)
    updated
}
