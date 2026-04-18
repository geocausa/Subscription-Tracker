package com.outflow.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromBillingPeriod(value: BillingPeriod): String = value.name

    @TypeConverter
    fun toBillingPeriod(value: String): BillingPeriod = BillingPeriod.valueOf(value)
}
