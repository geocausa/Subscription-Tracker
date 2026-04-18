package com.outflow.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "renewal_history")
data class RenewalHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subscriptionId: Long,
    val confirmedOn: String,
    val amountPaid: Double,
    val currency: String,
    val period: BillingPeriod
)
