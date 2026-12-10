package com.outflow.notifications

import com.outflow.data.BillingPeriod
import com.outflow.data.Subscription
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ReminderPlanTest {
    private val now=Instant.parse("2027-01-29T00:00:00Z")
    private val london=ZoneId.of("Europe/London")
    private val s=Subscription(id=4,name="Test",icon="*",colorHex="#123456",price=1.0,
        period=BillingPeriod.MONTHLY,renewalDate="2027-01-31",reminderMinutes=1440,
        reminderHour=9,reminderMinute=15,isTrial=true,trialEndsOn="2027-01-30")

    @Test fun timeAndZoneChangesInvalidateScheduleButNotDeliveredKey() {
        val first=ReminderPlan.forSubscription(s,false,london,now)!!
        assertEquals(Instant.parse("2027-01-30T09:15:00Z"),first.trigger)
        val moved=ReminderPlan.forSubscription(s,false,ZoneId.of("America/Los_Angeles"),now)!!
        assertEquals(first.deliveryKey,moved.deliveryKey)
        assertNotEquals(first.scheduleTag,moved.scheduleTag)
        val edited=ReminderPlan.forSubscription(s.copy(reminderHour=10),false,london,now)!!
        assertNotEquals(first.deliveryKey,edited.deliveryKey)
    }
    @Test fun trialAndRenewalDistinctAndInvalidPlansSkipped() {
        val renewal=ReminderPlan.forSubscription(s,false,london,now)!!
        val trial=ReminderPlan.forSubscription(s,true,london,now)!!
        assertNotEquals(renewal.name,trial.name)
        assertNotEquals(renewal.notificationTag,trial.notificationTag)
        assertNull(ReminderPlan.forSubscription(s.copy(reminderMinutes=0),false,london,now))
        assertNull(ReminderPlan.forSubscription(s.copy(reminderHour=99),false,london,now))
        assertNull(ReminderPlan.forSubscription(s.copy(renewalDate="bad"),false,london,now))
        assertNull(ReminderPlan.forSubscription(s.copy(isTrial=false),true,london,now))
        assertNull(ReminderPlan.forSubscription(s,false,london,Instant.parse("2027-02-01T00:00:00Z")))
    }
}
