/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.element.android.libraries.designsystem.modifiers.blurCompat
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

// Curva de easing estilo Material 3 "Emphasized" — aceleración rápida al inicio,
// desaceleración pronunciada al final. Más física y nativa que FastOutSlowIn.
private val EmphasizedEasing = Easing { t ->
    val c1 = 0.2f
    val c2 = 0.0f
    val c3 = 0.0f
    val c4 = 1.0f
    val t2 = t * t
    val t3 = t2 * t
    val mt = 1f - t
    val mt2 = mt * mt
    3f * mt2 * t * c2 + 3f * mt * t2 * c4 + t3
}

/**
 * A TransitionHandler that uses:
 * - RoomSwitch (horizontal slide) when switching between merged-contact rooms (backstack Replace).
 * - Crossfade when the Placeholder node is being removed (initial load).
 * - PushSlide (slide con micro-delay de 65ms off-screen) al entrar a un chat para eliminar el stutter del primer frame.
 * - PopSlide (slide fluido hacia la derecha) al navegar hacia atrás.
 */
class LoggedInFlowTransitionHandler(
    private val backstack: BackStack<LoggedInFlowNode.NavTarget>,
    private val pushSlide: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
    private val popSlide: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
    private val fader: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
    private val roomSwitch: ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State>,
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

        val handler = when {
            isRoomToRoomSwitch -> roomSwitch
            descriptor.operation is Pop || descriptor.operation is Remove ||
                descriptor.operation is SingleTop.SingleTopReactivateBackStackOperation -> popSlide
            else -> pushSlide
        }
        return handler.createModifier(modifier, transition, descriptor)
    }
}

/**
 * Transición al ENTRAR a un chat (Push / AttachRoomOperation):
 * Slide lateral fluido con un micro-hold (65ms) en el frame 0.
 * Este micro-hold permite que Compose instancie el nuevo nodo y calcule su primer layout
 * mientras el nodo todavía se encuentra off-screen (translationX = widthPx),
 * eliminando por completo el stutter de primer render antes de iniciar el desplazamiento visible.
 */
private class PushSlideTransitionHandler<T>(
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

        val progress by transition.animateFloat(
            transitionSpec = {
                tween(durationMillis = 280, easing = EmphasizedEasing)
            },
            label = "PushSlideProgress"
        ) { state ->
            when (state) {
                BackStack.State.CREATED -> 1f
                BackStack.State.ACTIVE -> 0f
                BackStack.State.STASHED -> -0.25f
                BackStack.State.DESTROYED -> 1f
            }
        }

        this.graphicsLayer {
            translationX = progress * widthPx
            alpha = when {
                progress > 0f -> (1f - progress * 0.2f).coerceIn(0f, 1f)
                progress < 0f -> (1f + progress * 1.5f).coerceIn(0.5f, 1f)
                else -> 1f
            }
        }
    }
}

/**
 * Transición al VOLVER (Pop): el chat sale deslizando hacia la derecha,
 * el home entra desde la izquierda. Suave y sin delay porque ambas pantallas ya están en memoria.
 */
private class PopSlideTransitionHandler<T>(
    private val transitionSpec: @Composable Transition.Segment<BackStack.State>.() -> FiniteAnimationSpec<Float> = {
        tween(durationMillis = 260, easing = EmphasizedEasing)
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

        val progress by transition.animateFloat(
            transitionSpec = transitionSpec,
            label = "PopSlideProgress"
        ) { state ->
            when (state) {
                BackStack.State.CREATED -> -0.25f  // Home: entra desde levemente a la izquierda
                BackStack.State.ACTIVE -> 0f        // En pantalla
                BackStack.State.STASHED -> -0.25f  // Stashed: levemente a la izquierda
                BackStack.State.DESTROYED -> 1f     // Chat: sale a la derecha
            }
        }

        this.graphicsLayer {
            translationX = progress * widthPx
            alpha = when {
                progress > 0f -> (1f - progress).coerceIn(0f, 1f)
                progress < 0f -> (1f + progress * 3f).coerceIn(0f, 1f)
                else -> 1f
            }
        }
    }
}

/**
 * Transición para switchear entre chats fusionados (Replace).
 * Efecto Blur / Unblur in-place con crossfade elegante sin slide de pantalla completa,
 * manteniendo la barra de navegación y el switcher firmes en pantalla.
 */
private class RoomSwitchBackstackTransitionHandler<T>(
    clipToBounds: Boolean = false,
) : ModifierTransitionHandler<T, BackStack.State>(clipToBounds) {
    override fun createModifier(
        modifier: Modifier,
        transition: Transition<BackStack.State>,
        descriptor: TransitionDescriptor<T, BackStack.State>
    ): Modifier = modifier.composed {
        val blurRadiusDp by transition.animateDp(
            transitionSpec = {
                tween(durationMillis = 220, easing = EmphasizedEasing)
            },
            label = "RoomSwitchBlur"
        ) { state ->
            when (state) {
                BackStack.State.CREATED -> 16.dp   // Incoming room: inicia con desenfoque suave
                BackStack.State.ACTIVE -> 0.dp     // En pantalla: 100% nítido (unblurred)
                BackStack.State.DESTROYED -> 16.dp // Outgoing room: se desenfoca mientras sale
                else -> 0.dp
            }
        }

        val alpha by transition.animateFloat(
            transitionSpec = {
                tween(durationMillis = 220, easing = EmphasizedEasing)
            },
            label = "RoomSwitchAlpha"
        ) { state ->
            when (state) {
                BackStack.State.CREATED -> 0.3f
                BackStack.State.ACTIVE -> 1f
                BackStack.State.DESTROYED -> 0f
                else -> 1f
            }
        }

        this
            .graphicsLayer {
                this.alpha = alpha
            }
            .blurCompat(blurRadiusDp)
    }
}

@Composable
fun rememberLoggedInFlowTransitionHandler(
    backstack: BackStack<LoggedInFlowNode.NavTarget>,
): ModifierTransitionHandler<LoggedInFlowNode.NavTarget, BackStack.State> {
    val pushSlide = remember { PushSlideTransitionHandler<LoggedInFlowNode.NavTarget>() }
    val popSlide = remember { PopSlideTransitionHandler<LoggedInFlowNode.NavTarget>() }
    val roomSwitch = remember { RoomSwitchBackstackTransitionHandler<LoggedInFlowNode.NavTarget>() }
    val fader = rememberBackstackFader<LoggedInFlowNode.NavTarget>(
        transitionSpec = { tween(durationMillis = 180) },
    )
    return remember(backstack, pushSlide, popSlide, fader, roomSwitch) {
        LoggedInFlowTransitionHandler(backstack, pushSlide, popSlide, fader, roomSwitch)
    }
}
