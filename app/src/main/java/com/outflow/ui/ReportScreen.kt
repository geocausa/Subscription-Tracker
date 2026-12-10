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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outflow.R
import androidx.compose.ui.res.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    report: ReportUiState,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()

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
            Text(
                text = stringResource(R.string.report_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            report.currencies.forEach { currencyReport ->
                Text(currencyReport.currency.ifBlank { "—" }, fontWeight = FontWeight.Bold,
                    fontSize = 18.sp, color = colorScheme.onSurface)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(themeSpec.heroBrush)
                        .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(22.dp))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(
                                R.string.report_headline,
                                currencyReport.currentMonthLabel,
                                currencyReport.lastMonthLabel
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = themeSpec.heroMutedTextColor
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            ReportHeadlineValue(
                                label = stringResource(R.string.report_this_month),
                                amount = currencyReport.currentMonthTotal,
                                currency = currencyReport.currency,
                                color = themeSpec.heroTextColor
                            )
                            ReportHeadlineValue(
                                label = stringResource(R.string.report_last_month),
                                amount = currencyReport.lastMonthTotal,
                                currency = currencyReport.currency,
                                color = themeSpec.heroTextColor
                            )
                        }
                    }
                }

                ReportSection(title = stringResource(R.string.report_last_six_months))
                if (currencyReport.monthlyTrend.any { !it.amount.isFinite() }) {
                    Text(stringResource(R.string.legacy_data_warning), color = colorScheme.error)
                } else if (currencyReport.monthlyTrend.all { it.amount == 0.0 }) {
                    Text(
                        text = stringResource(R.string.report_empty_history),
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                } else {
                    MiniBarChart(currencyReport)
                }

                ReportSection(title = stringResource(R.string.report_category_breakdown))
                currencyReport.categoryBreakdown.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(localizedCategory(entry.category), color = colorScheme.onSurface, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(
                                R.string.report_monthly_equivalent,
                                currencyAmount(currencyReport.currency, entry.monthlyTotal)
                            ),
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            ReportSection(title = stringResource(R.string.report_lifetime_spend))
            if (report.lifetimeSpend.isEmpty()) {
                Text(
                    text = stringResource(R.string.report_empty_history),
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
            } else {
                report.lifetimeSpend.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.icon, fontSize = 18.sp)
                            Text(entry.name, color = colorScheme.onSurface, fontWeight = FontWeight.Medium)
                        }
                        Text(
                            currencyAmount(entry.currency, entry.totalPaid),
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportHeadlineValue(
    label: String,
    amount: Double,
    currency: String,
    color: Color
) {
    Column {
        Text(label, fontSize = 11.sp, color = color.copy(alpha = 0.68f))
        Text(
            currencyAmount(currency, amount),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun ReportSection(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        letterSpacing = 0.5.sp
    )
}

@Composable
private fun MiniBarChart(report: CurrencyReport) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    val maxAmount = report.monthlyTrend.maxOfOrNull { it.amount }?.takeIf { it > 0.0 } ?: 1.0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        report.monthlyTrend.forEach { point ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((96 * (point.amount / maxAmount)).coerceAtLeast(10.0).dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(themeSpec.heroBrush)
                        .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.height(8.dp))
                Text(point.label, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
            }
        }
    }
}
