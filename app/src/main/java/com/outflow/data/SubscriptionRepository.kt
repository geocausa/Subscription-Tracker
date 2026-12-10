package com.outflow.data

import kotlinx.coroutines.flow.Flow

class SubscriptionRepository(
    private val dao: SubscriptionDao,
    private val historyDao: RenewalHistoryDao
) {
    val allSubscriptions: Flow<List<Subscription>> = dao.getAll()
    val allRenewalHistory: Flow<List<RenewalHistory>> = historyDao.getAll()

    suspend fun insert(subscription: Subscription): Long { SubscriptionValidation.requireValid(subscription); return dao.insert(subscription) }

    suspend fun update(subscription: Subscription) { SubscriptionValidation.requireValid(subscription); dao.update(subscription) }

    suspend fun delete(subscription: Subscription) = dao.delete(subscription)

    suspend fun deleteAllSubscriptions() = dao.deleteAll()

    suspend fun getById(id: Long): Subscription? = dao.getById(id)

    suspend fun addRenewalHistory(entry: RenewalHistory): Long = historyDao.insert(entry)

    suspend fun deleteRenewalHistoryForSubscription(subscriptionId: Long) =
        historyDao.deleteForSubscription(subscriptionId)

    suspend fun deleteAllRenewalHistory() = historyDao.deleteAll()
}
