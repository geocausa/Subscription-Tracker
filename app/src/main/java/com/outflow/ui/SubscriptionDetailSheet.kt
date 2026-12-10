package com.outflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.stringResource
import com.outflow.R
import com.outflow.data.BillingPeriod
import com.outflow.data.RenewalHistory
import com.outflow.data.totalsByCurrency
import com.outflow.data.Subscription

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionDetailSheet(
    subscription: Subscription,
    history: List<RenewalHistory>,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    val totals = history.totalsByCurrency().ifEmpty { mapOf(subscription.currency to 0.0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = themeSpec.panelFill
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(parseHexColor(subscription.colorHex).copy(alpha = 0.18f))
                        .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(subscription.icon, fontSize = 28.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sheet_details_title),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(subscription.name, fontSize = 15.sp, color = colorScheme.onSurfaceVariant)
                }
            }

            DetailStatCard(
                title = stringResource(R.string.details_current_plan),
                primary = currencyAmount(subscription.currency, subscription.price),
                secondary = localizedCategory(subscription.category)
            )
            DetailStatCard(
                title = stringResource(R.string.details_next_renewal),
                primary = subscription.renewalDate,
                secondary = if (subscription.isTrial && !subscription.trialEndsOn.isNullOrBlank()) {
                    stringResource(R.string.details_paid_on_trial, subscription.trialEndsOn)
                } else {
                    if (subscription.daysUntilRenewal == Long.MIN_VALUE) { "—" } else if (subscription.daysUntilRenewal >= 0) {
                        stringResource(R.string.badge_in_days, subscription.daysUntilRenewal)
                    } else {
                        stringResource(R.string.badge_expired)
                    }
                }
            )
            DetailStatCard(
                title = stringResource(R.string.details_lifetime_spend),
                primary = totals.entries.joinToString("\n") { (currency, amount) -> currencyAmount(currency, amount) },
                secondary = stringResource(R.string.details_renewal_count, history.size)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(themeSpec.heroBrush)
                    .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = onEdit)
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.action_edit_subscription),
                    color = themeSpec.heroTextColor,
                    fontWeight = FontWeight.SemiBold
                )
            }

            subscription.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.details_notes),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(notes, color = colorScheme.onSurface, fontSize = 15.sp)
                }
            }

            Text(
                text = stringResource(R.string.details_renewal_history),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                letterSpacing = 0.5.sp
            )

            if (history.isEmpty()) {
                Text(
                    text = stringResource(R.string.details_no_history),
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
            } else {
                history.forEach { entry ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(themeSpec.cardFill)
                            .border(1.dp, themeSpec.cardBorder, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.details_renewed_on, entry.confirmedOn),
                                    color = colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(
                                        if (entry.period == BillingPeriod.MONTHLY) {
                                            R.string.period_monthly
                                        } else {
                                            R.string.period_yearly
                                        }
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = currencyAmount(entry.currency, entry.amountPaid),
                                color = colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailStatCard(
    title: String,
    primary: String,
    secondary: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(themeSpec.cardFill)
            .border(1.dp, themeSpec.cardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Column {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                letterSpacing = 0.4.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = primary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = secondary,
                fontSize = 13.sp,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}
