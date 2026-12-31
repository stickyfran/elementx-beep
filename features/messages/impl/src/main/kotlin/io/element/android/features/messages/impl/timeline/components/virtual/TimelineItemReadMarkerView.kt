/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.virtual

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
internal fun TimelineItemReadMarkerView(
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    onMarkAsReadClick: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        modifier = modifier,
        visible = isVisible,
        enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) + fadeOut(tween(180)),
    ) {
        var isMarked by remember { mutableStateOf(false) }
        val popScale by animateFloatAsState(
            targetValue = if (isMarked) 1.06f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
            label = "ReadMarkerPopScale",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(250))
                .padding(vertical = 8.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(id = R.string.screen_room_timeline_read_marker_title).uppercase(),
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textActionAccent,
            )
            HorizontalDivider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                color = ElementTheme.colors.textActionAccent,
            )
            AnimatedVisibility(
                visible = onMarkAsReadClick != null,
                exit = fadeOut(tween(220)) + shrinkVertically(tween(220)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = isMarked,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.85f, animationSpec = tween(150)) + fadeIn(tween(150))) togetherWith
                                (scaleOut(targetScale = 0.85f, animationSpec = tween(120)) + fadeOut(tween(120)))
                        },
                        label = "ReadMarkerMarkButton",
                    ) { marked ->
                        TextButton(
                            modifier = Modifier.graphicsLayer {
                                scaleX = popScale
                                scaleY = popScale
                            },
                            text = stringResource(id = CommonStrings.action_mark_as_read),
                            leadingIcon = IconSource.Vector(
                                if (marked) CompoundIcons.CheckCircle() else CompoundIcons.MarkAsRead()
                            ),
                            size = ButtonSize.Small,
                            enabled = !marked,
                            onClick = {
                                isMarked = true
                                onMarkAsReadClick?.invoke()
                            },
                        )
                    }
                }
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun TimelineItemReadMarkerViewPreview() = ElementPreview {
    ContentToPreview(onMarkAsReadClick = null)
}

@PreviewsDayNight
@Composable
internal fun TimelineItemReadMarkerViewWithButtonPreview() = ElementPreview {
    ContentToPreview(onMarkAsReadClick = {})
}

@Composable
private fun ContentToPreview(
    onMarkAsReadClick: (() -> Unit)? = null,
) {
    TimelineItemReadMarkerView(
        onMarkAsReadClick = onMarkAsReadClick,
    )
}
