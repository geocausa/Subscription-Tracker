package com.outflow.data

import java.math.BigDecimal

/** Do not add unrelated currencies together. Decimal arithmetic avoids binary rounding during sums. */
internal fun Iterable<RenewalHistory>.totalsByCurrency(): Map<String, Double> =
    groupBy { it.currency }.toSortedMap().mapValues { (_, entries) ->
        if (entries.any { !it.amountPaid.isFinite() }) Double.NaN else entries.fold(BigDecimal.ZERO) { sum, entry -> sum.add(BigDecimal.valueOf(entry.amountPaid)) }.toDouble()
    }
