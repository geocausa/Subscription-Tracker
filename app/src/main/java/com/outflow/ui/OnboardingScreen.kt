package com.outflow.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outflow.R
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val title: String,
    val body: String,
    val accent: Color
)

private data class OnboardingContent(
    val pages: List<OnboardingPage>,
    val skipLabel: String,
    val nextLabel: String,
    val doneLabel: String
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    val content = onboardingContent()
    val pages = content.pages
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colorScheme.background,
                        colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Outflow",
                color = colorScheme.onSurface,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                val item = pages[page]
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .background(item.accent.copy(alpha = 0.18f), RoundedCornerShape(28.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (page == 0) "🔒" else if (page == 1) "📴" else "🧾",
                            fontSize = 38.sp
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = item.title,
                        color = colorScheme.onSurface,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = item.body,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 16.sp,
                        lineHeight = 23.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(pages.size) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .background(
                                if (pagerState.currentPage == index) colorScheme.primary else colorScheme.surfaceVariant,
                                RoundedCornerShape(999.dp)
                            )
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onComplete) {
                    Text(content.skipLabel)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    repeat(pages.size) { index ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (pagerState.currentPage == index) 10.dp else 8.dp)
                                .background(
                                    if (pagerState.currentPage == index) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    CircleShape
                                )
                        )
                    }
                }
                TextButton(
                    onClick = {
                        if (pagerState.currentPage == pages.lastIndex) {
                            onComplete()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    }
                ) {
                    Text(if (pagerState.currentPage == pages.lastIndex) content.doneLabel else content.nextLabel)
                }
            }
        }
    }
}

@Composable
private fun onboardingContent(): OnboardingContent {
    return OnboardingContent(
        pages = commonPages(
            stringResource(R.string.onboarding_title_private),
            stringResource(R.string.onboarding_body_private),
            stringResource(R.string.onboarding_title_offline),
            stringResource(R.string.onboarding_body_offline),
            stringResource(R.string.onboarding_title_ahead),
            stringResource(R.string.onboarding_body_ahead)
        ),
        skipLabel = stringResource(R.string.onboarding_skip),
        nextLabel = stringResource(R.string.onboarding_next),
        doneLabel = stringResource(R.string.onboarding_done)
    )
}

private fun commonPages(
    title1: String,
    body1: String,
    title2: String,
    body2: String,
    title3: String,
    body3: String
): List<OnboardingPage> = listOf(
    OnboardingPage(title = title1, body = body1, accent = Color(0xFF4F7BE8)),
    OnboardingPage(title = title2, body = body2, accent = Color(0xFF62D5A1)),
    OnboardingPage(title = title3, body = body3, accent = Color(0xFF9FE7FF))
)
