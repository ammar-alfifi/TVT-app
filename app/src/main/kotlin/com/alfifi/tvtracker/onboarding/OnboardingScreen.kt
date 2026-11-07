package com.alfifi.tvtracker.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.alfifi.tvtracker.R
import kotlinx.coroutines.launch

/** First-run tour: three RTL slides; every exit path marks the tour completed before leaving. */
@Composable
fun OnboardingRoute(
    onDone: () -> Unit,
    onRestoreFromCloud: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    BackHandler {
        viewModel.markCompleted()
        onDone()
    }

    Scaffold(modifier = modifier) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = ScreenHorizontalPadding),
        ) {
            val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
            val scope = rememberCoroutineScope()
            Row(modifier = Modifier.fillMaxWidth()) {
                // On the last slide "Start" already leaves; a second exit action is noise.
                if (pagerState.currentPage < PAGE_COUNT - 1) {
                    TextButton(
                        onClick = {
                            viewModel.markCompleted()
                            onDone()
                        },
                    ) {
                        Text(text = stringResource(R.string.onboarding_skip))
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
            ) { page ->
                TourSlidePage(slide = TourSlides[page])
            }

            PageIndicator(
                pageCount = PAGE_COUNT,
                currentPage = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = IndicatorVerticalPadding),
            )

            TourButtons(
                isLastPage = pagerState.currentPage == PAGE_COUNT - 1,
                onNext = {
                    scope.launch {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                },
                onRestore = {
                    viewModel.markCompleted()
                    onRestoreFromCloud()
                },
                onStart = {
                    viewModel.markCompleted()
                    onDone()
                },
            )
        }
    }
}

/** One tour page: artwork, title and body, vertically centered. */
@Composable
private fun TourSlidePage(slide: TourSlide, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(SlideSpacing, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(SlideArtSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = slide.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(SlideIconSize),
            )
        }
        Text(
            text = stringResource(slide.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(slide.bodyRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Dot row under the pager: the current page is a wider pill, the rest are small circles. */
@Composable
private fun PageIndicator(pageCount: Int, currentPage: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(DotSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { page ->
            val active = page == currentPage
            Box(
                modifier = Modifier
                    .height(DotSize)
                    .width(if (active) ActiveDotWidth else DotSize)
                    .background(
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = INACTIVE_DOT_ALPHA)
                        },
                        shape = CircleShape,
                    ),
            )
        }
    }
}

/** Bottom action area: advance on the early pages, restore-or-start on the last one. */
@Composable
private fun TourButtons(
    isLastPage: Boolean,
    onNext: () -> Unit,
    onRestore: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(top = ButtonAreaTopPadding, bottom = ButtonAreaBottomPadding),
        verticalArrangement = Arrangement.spacedBy(ButtonSpacing),
    ) {
        if (isLastPage) {
            OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.onboarding_restore))
            }
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.onboarding_start))
            }
        } else {
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.onboarding_next))
            }
        }
    }
}

/** One tour slide, kept as resource ids so every user-visible word stays in `strings.xml`. */
private data class TourSlide(
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val icon: ImageVector,
)

private val TourSlides = listOf(
    TourSlide(R.string.onboarding_slide1_title, R.string.onboarding_slide1_body, Icons.Filled.Explore),
    TourSlide(R.string.onboarding_slide2_title, R.string.onboarding_slide2_body, Icons.Filled.Bookmarks),
    TourSlide(R.string.onboarding_slide3_title, R.string.onboarding_slide3_body, Icons.Filled.CloudDownload),
)

private const val PAGE_COUNT = 3
private const val INACTIVE_DOT_ALPHA = 0.4f

private val ScreenHorizontalPadding = 24.dp
private val SlideSpacing = 16.dp
private val DotSize = 8.dp
private val ActiveDotWidth = 24.dp
private val DotSpacing = 8.dp
private val IndicatorVerticalPadding = 12.dp
private val SlideArtSize = 132.dp
private val SlideIconSize = 64.dp
private val ButtonAreaTopPadding = 24.dp
private val ButtonAreaBottomPadding = 24.dp
private val ButtonSpacing = 12.dp
