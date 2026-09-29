/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.bumble.appyx.core.navigation.transition.JumpToEndTransitionHandler
import com.bumble.appyx.core.navigation.transition.ModifierTransitionHandler
import com.bumble.appyx.core.navigation.transition.TransitionDescriptor
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.NewRoot
import com.bumble.appyx.navmodel.backstack.operation.Pop
import com.bumble.appyx.navmodel.backstack.operation.Push
import com.bumble.appyx.navmodel.backstack.operation.Remove
import com.bumble.appyx.navmodel.backstack.operation.Replace
import com.bumble.appyx.navmodel.backstack.operation.SingleTop
import com.bumble.appyx.navmodel.backstack.transitionhandler.rememberBackstackFader

/**
 * A TransitionHandler that uses fade transition when Placeholder is being removed,
 * instant transition when switching between rooms in-place (e.g. merged contact channels),
 * and Material 3 Shared Axis (subtle slide + fade) for all other cases.
 */
class LoggedInFlowTransitionHandler(
    private val backstack: BackStack<LoggedInFlowNode.NavTarget>,
    private val sharedAxis: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
    private val fader: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
    private val instant: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State> = JumpToEndTransitionHandler(),
) : ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>() {
    override fun createModifier(
        modifier: Modifier,
        transition: Transition<BackStack.State>,
        descriptor: TransitionDescriptor<LoggedInFlowNode.NavTarget, BackStack.State>
    ): Modifier {
        val isPlaceholderBeingRemoved = backstack.elements.value.any { element ->
            element.key.navTarget == LoggedInFlowNode.NavTarget.Placeholder &&
                element.targetState != BackStack.State.ACTIVE
        }
        if (isPlaceholderBeingRemoved) {
            return fader.createModifier(modifier, transition, descriptor)
        }

        val isRoomToRoomSwitch = descriptor.element is LoggedInFlowNode.NavTarget.Room &&
            descriptor.operation is Replace

        val handler = if (isRoomToRoomSwitch) instant else sharedAxis
        return handler.createModifier(modifier, transition, descriptor)
    }
}

/**
 * Material 3 Shared Axis (X) transition handler using GPU [Modifier.graphicsLayer].
 * Uses subtle translation (~15% width) combined with smooth alpha fade for buttery-smooth
 * transitions, eliminating the harsh 1080px layout strain and stutter of full-width sliders.
 */
private class SharedAxisBackstackTransitionHandler<T>(
    private val transitionSpec: @Composable Transition.Segment<BackStack.State>.() -> FiniteAnimationSpec<Float> = {
        tween(durationMillis = 220, easing = FastOutSlowInEasing)
    },
    clipToBounds: Boolean = false,
) : ModifierTransitionHandler<T, BackStack.State>(clipToBounds) {

    override fun createModifier(
        modifier: Modifier,
        transition: Transition<BackStack.State>,
        descriptor: TransitionDescriptor<T, BackStack.State>
    ): Modifier = modifier.composed {
        val width = descriptor.params.bounds.width
        val density = LocalDensity.current
        val widthPx = width.value * density.density
        val subtleShiftPx = widthPx * 0.15f

        val progress by transition.animateFloat(
            transitionSpec = transitionSpec,
            label = "SharedAxisProgress"
        ) { state ->
            when (state) {
                BackStack.State.CREATED -> 1f // Incoming (from right)
                BackStack.State.ACTIVE -> 0f  // Active on screen
                BackStack.State.STASHED -> -1f // Outgoing (to left)
                BackStack.State.DESTROYED -> when (descriptor.operation) {
                    is Push, is Pop, is Remove, is SingleTop.SingleTopReactivateBackStackOperation -> 1f
                    is Replace, is NewRoot, is SingleTop.SingleTopReplaceBackStackOperation -> -1f
                    else -> 1f
                }
            }
        }

        this.graphicsLayer {
            if (progress > 0f) {
                // Incoming child (Room): slides in from right (~15% width) and fades in
                translationX = progress * subtleShiftPx
                alpha = (1f - progress).coerceIn(0f, 1f)
            } else if (progress < 0f) {
                // Outgoing child (Home list): subtly shifts left (~7% width) and fades out
                translationX = progress * (subtleShiftPx * 0.5f)
                alpha = (1f + progress).coerceIn(0f, 1f)
            } else {
                translationX = 0f
                alpha = 1f
            }
        }
    }
}

@Composable
fun rememberLoggedInFlowTransitionHandler(
    backstack: BackStack<LoggedInFlowNode.NavTarget>,
): ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State> {
    val sharedAxis = remember {
        SharedAxisBackstackTransitionHandler<LoggedInFlowNode.NavTarget>(
            transitionSpec = { tween(durationMillis = 220, easing = FastOutSlowInEasing) },
        )
    }
    val fader = rememberBackstackFader<LoggedInFlowNode.NavTarget>(
        transitionSpec = { tween(durationMillis = 180, easing = FastOutSlowInEasing) },
    )
    return remember(backstack, sharedAxis, fader) {
        LoggedInFlowTransitionHandler(backstack, sharedAxis, fader)
    }
}
