package com.outflow.data

import java.math.BigDecimal
import java.math.MathContext

internal fun Iterable<Double>.safeMoneySum(): Double {
    var total = BigDecimal.ZERO
    for (amount in this) {
        if (!SubscriptionValidation.validMoney(amount)) return Double.NaN
        total = total.add(BigDecimal.valueOf(amount))
    }
    return total.toDouble()
}

internal fun Iterable<RenewalHistory>.totalsByCurrency(): Map<String, Double> =
    groupBy { it.currency }.toSortedMap().mapValues { (_, entries) ->
        entries.map { it.amountPaid }.safeMoneySum()
    }

data class RecurringTotal(val currency: String, val monthly: Double, val yearly: Double)

/** Preserve currencies; annualise using decimal arithmetic and round only for display. */
internal fun recurringTotals(items: List<Subscription>): List<RecurringTotal> =
    items.groupBy { it.currency }.toSortedMap().map { (currency, group) ->
        if (group.any { !SubscriptionValidation.validMoney(it.price) }) {
            RecurringTotal(currency, Double.NaN, Double.NaN)
        } else {
            val annual = group.fold(BigDecimal.ZERO) { sum, item ->
                val amount = BigDecimal.valueOf(item.price)
                sum.add(if (item.period == BillingPeriod.MONTHLY) amount.multiply(BigDecimal.valueOf(12)) else amount)
            }
            RecurringTotal(currency, annual.divide(BigDecimal.valueOf(12), MathContext.DECIMAL128).toDouble(), annual.toDouble())
        }
    }
