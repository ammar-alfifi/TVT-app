package com.alfifi.tvtracker.tour

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.R
import com.alfifi.tvtracker.core.ui.component.TvCard
import ly.com.tahaben.showcase_layout_compose.model.Gravity
import ly.com.tahaben.showcase_layout_compose.model.MsgAnimation
import ly.com.tahaben.showcase_layout_compose.model.ShowcaseMsg
import ly.com.tahaben.showcase_layout_compose.model.ShowcaseMsgScope

/**
 * Every tour step shares one look and one short fade; only the card content differs. The fades
 * stay short on purpose: long step transitions read as lag between taps. No arrows — each card
 * sits beside its target, and the library's arrows cross whatever lies between far targets.
 */
internal fun firstRunTourStep(
    gravity: Gravity,
    content: @Composable ShowcaseMsgScope.() -> Unit,
): ShowcaseMsg = ShowcaseMsg(
    gravity = gravity,
    enterAnim = MsgAnimation.FadeInOut(ENTER_FADE_MILLIS),
    exitAnim = MsgAnimation.FadeInOut(EXIT_FADE_MILLIS),
    content = content,
)

/** Step 0: the centered welcome card. Starting or skipping both end in the shell's `onFinish`. */
@Composable
internal fun FirstRunTourWelcomeCard(
    scope: ShowcaseMsgScope,
    handle: FirstRunTourHandle,
    modifier: Modifier = Modifier,
) {
    SideEffect { handle.scope = scope }
    TvCard(
        modifier = modifier.width(TourCardWidth),
        contentPadding = PaddingValues(WelcomePadding),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(WelcomeSpacing),
        ) {
            Text(
                text = stringResource(R.string.tour_welcome_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.tour_welcome_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = { scope.next() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = TourButtonMinHeight),
            ) {
                Text(text = stringResource(R.string.tour_start))
            }
            TextButton(
                onClick = { scope.skip() },
                modifier = Modifier.heightIn(min = TourButtonMinHeight),
            ) {
                Text(text = stringResource(R.string.tour_skip))
            }
        }
    }
}

/**
 * One tour step's card: progress dots, the step counter, title, body and Back / Skip / Next.
 *
 * The copy arrives resolved so every user-visible word stays in `strings.xml`; Back is hidden on
 * the first step, where "previous" would reopen the welcome card. Skip is offered on every step
 * but the last, whose primary button already leaves.
 */
@Composable
internal fun FirstRunTourCard(
    step: Int,
    total: Int,
    title: String,
    body: String,
    scope: ShowcaseMsgScope,
    handle: FirstRunTourHandle,
    modifier: Modifier = Modifier,
) {
    SideEffect { handle.scope = scope }
    TvCard(
        // Side padding keeps a margin and the card's rounded corners intact when the showcase
        // anchors the card beside a tab near the screen edge.
        modifier = modifier
            .padding(horizontal = TourCardEdge)
            .width(TourCardWidth),
        contentPadding = PaddingValues(TourCardPadding),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(TourCardSpacing),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TourStepDots(current = step, total = total)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.tour_step_of, step, total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TourCardButtons(step = step, total = total, scope = scope)
        }
    }
}

/** The card footer: Back behind, Skip beside the primary exit, Next or the finish action ahead. */
@Composable
private fun TourCardButtons(step: Int, total: Int, scope: ShowcaseMsgScope) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (step > 1 && scope.hasPrevious) {
            TextButton(
                onClick = { scope.previous() },
                modifier = Modifier.heightIn(min = TourButtonMinHeight),
            ) {
                Text(text = stringResource(R.string.tour_back))
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (step < total) {
            TextButton(
                onClick = { scope.skip() },
                modifier = Modifier.heightIn(min = TourButtonMinHeight),
            ) {
                Text(text = stringResource(R.string.tour_skip))
            }
        }
        Button(
            onClick = { scope.next() },
            modifier = Modifier.heightIn(min = TourButtonMinHeight),
        ) {
            Text(
                text = stringResource(
                    if (step == total) R.string.tour_finish else R.string.tour_next,
                ),
            )
        }
    }
}

/** Progress under the card header: the current step is a wider pill, the rest are small circles. */
@Composable
private fun TourStepDots(current: Int, total: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(DotSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            val active = index + 1 == current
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
                        shape = MaterialTheme.shapes.extraSmall,
                    ),
            )
        }
    }
}

private const val ENTER_FADE_MILLIS = 200
private const val EXIT_FADE_MILLIS = 150
private const val INACTIVE_DOT_ALPHA = 0.4f

private val TourCardWidth = 300.dp
private val TourCardEdge = 8.dp
private val TourCardPadding = 20.dp
private val TourCardSpacing = 10.dp
private val WelcomePadding = 24.dp
private val WelcomeSpacing = 12.dp
private val TourButtonMinHeight = 48.dp
private val DotSize = 6.dp
private val ActiveDotWidth = 18.dp
private val DotSpacing = 6.dp
