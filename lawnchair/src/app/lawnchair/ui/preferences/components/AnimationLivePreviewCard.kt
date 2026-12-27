package app.lawnchair.ui.preferences.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.lawnchair.anim.PixelAnimationSnapshot
import app.lawnchair.anim.math.CubicBezierEvaluator
import app.lawnchair.anim.math.SpringPhysics
import com.android.launcher3.R
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class PreviewPhase {
    HOME,
    OPENING,
    OPEN,
    CLOSING,
}

/**
 * Interactive mini home-screen card pinned at the top of Animation Lab. Tapping the sample
 * app icon plays the live configured App Opening physics, and tapping the open window or
 * close action plays the configured App Closing return-to-home physics.
 */
@Composable
fun AnimationLivePreviewCard(
    snapshot: PixelAnimationSnapshot,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val rawProgress = remember { Animatable(0f) }
    var phase by remember { mutableStateOf(PreviewPhase.HOME) }
    var isTargetPressed by remember { mutableStateOf(false) }

    fun evaluateOpenSpatial(raw: Float): Float = if (snapshot.isOpenSpringMode) {
        SpringPhysics.evaluateAtFraction(
            fraction = raw,
            durationMs = SpringPhysics.calculateSettleDurationMs(
                snapshot.openSpatialStiffness,
                snapshot.openSpatialDamping,
            ),
            stiffness = snapshot.openSpatialStiffness,
            dampingRatio = snapshot.openSpatialDamping,
        )
    } else {
        CubicBezierEvaluator.solveY(
            raw,
            snapshot.openBezierX1,
            snapshot.openBezierY1,
            snapshot.openBezierX2,
            snapshot.openBezierY2,
        )
    }

    fun evaluateOpenEffects(raw: Float): Float {
        val speed = snapshot.openEffectsSpeed.coerceIn(0.4f, 3.0f)
        return if (snapshot.isOpenSpringMode) {
            val st = snapshot.openSpatialStiffness * speed
            val dur = SpringPhysics.calculateSettleDurationMs(st, 1.0f)
            SpringPhysics.evaluateAtFraction(raw, dur, st, 1.0f)
        } else {
            (raw * speed).coerceIn(0f, 1f)
        }
    }

    fun evaluateCloseSpatial(raw: Float): Float = if (snapshot.isCloseSpringMode) {
        SpringPhysics.evaluateAtFraction(
            fraction = raw,
            durationMs = SpringPhysics.calculateSettleDurationMs(
                snapshot.closeSpatialStiffness,
                snapshot.closeSpatialDamping,
            ),
            stiffness = snapshot.closeSpatialStiffness,
            dampingRatio = snapshot.closeSpatialDamping,
        )
    } else {
        CubicBezierEvaluator.solveY(
            raw,
            snapshot.closeBezierX1,
            snapshot.closeBezierY1,
            snapshot.closeBezierX2,
            snapshot.closeBezierY2,
        )
    }

    fun evaluateCloseEffects(raw: Float): Float {
        val speed = snapshot.closeEffectsSpeed.coerceIn(0.4f, 3.0f)
        return if (snapshot.isCloseSpringMode) {
            val st = snapshot.closeSpatialStiffness * speed
            val dur = SpringPhysics.calculateSettleDurationMs(st, 1.0f)
            SpringPhysics.evaluateAtFraction(raw, dur, st, 1.0f)
        } else {
            (raw * speed).coerceIn(0f, 1f)
        }
    }

    fun triggerOpen() {
        scope.launch {
            phase = PreviewPhase.OPENING
            rawProgress.snapTo(0f)
            val dur = if (snapshot.isOpenSpringMode) {
                SpringPhysics.calculateSettleDurationMs(
                    snapshot.openSpatialStiffness,
                    snapshot.openSpatialDamping,
                ).toInt()
            } else {
                snapshot.openBezierDurationMs.coerceIn(80, 1200)
            }
            rawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = dur, easing = LinearEasing),
            )
            phase = PreviewPhase.OPEN
        }
    }

    fun triggerClose() {
        scope.launch {
            phase = PreviewPhase.CLOSING
            rawProgress.snapTo(0f)
            val dur = if (snapshot.isCloseSpringMode) {
                SpringPhysics.calculateSettleDurationMs(
                    snapshot.closeSpatialStiffness,
                    snapshot.closeSpatialDamping,
                ).toInt()
            } else {
                snapshot.closeBezierDurationMs.coerceIn(80, 1200)
            }
            rawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = dur, easing = LinearEasing),
            )
            phase = PreviewPhase.HOME
        }
    }

    val raw = rawProgress.value
    val spatialProgress: Float
    val effectsProgress: Float
    when (phase) {
        PreviewPhase.HOME -> {
            spatialProgress = 0f
            effectsProgress = 0f
        }

        PreviewPhase.OPENING -> {
            spatialProgress = evaluateOpenSpatial(raw)
            effectsProgress = evaluateOpenEffects(raw)
        }

        PreviewPhase.OPEN -> {
            spatialProgress = 1f
            effectsProgress = 1f
        }

        PreviewPhase.CLOSING -> {
            spatialProgress = 1f - evaluateCloseSpatial(raw)
            effectsProgress = 1f - evaluateCloseEffects(raw)
        }
    }

    val wsZoomActive = if (snapshot.workspaceZoomDimEnabled) {
        val zoomCfg = if (phase == PreviewPhase.CLOSING) {
            snapshot.closeWorkspaceZoom
        } else {
            snapshot.openWorkspaceZoom
        }
        1f - zoomCfg.coerceIn(0f, 0.2f) * spatialProgress.coerceAtLeast(0f)
    } else {
        1f
    }

    val wsDimAlpha = if (snapshot.workspaceZoomDimEnabled) {
        val dimCfg = if (phase == PreviewPhase.CLOSING) {
            snapshot.closeWorkspaceDim
        } else {
            snapshot.openWorkspaceDim
        }
        dimCfg.coerceIn(0f, 0.65f) * effectsProgress.coerceIn(0f, 1f)
    } else {
        0f
    }

    val pressBounceScale = if (isTargetPressed && snapshot.iconPressBounceEnabled) 0.90f else 1f
    val isAppShowing = phase != PreviewPhase.HOME
    val density = LocalDensity.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                    ),
                ),
        ) {
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val iconSizePx = with(density) { 38.dp.toPx() }
            // Highlighted second icon position inside top grid row
            val originX = (containerW * 0.34f - iconSizePx * 0.5f)
            val originY = with(density) { 26.dp.toPx() }

            // Mini Workspace grid + Dock layer
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = wsZoomActive
                        scaleY = wsZoomActive
                    }
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PreviewMiniIcon(
                        icon = Icons.Rounded.CameraAlt,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    // Highlighted interactive launch target icon
                    val hideOrigin = (
                        phase == PreviewPhase.OPENING || phase == PreviewPhase.OPEN ||
                            (phase == PreviewPhase.CLOSING && snapshot.closingGhostCardEnabled)
                        )
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .graphicsLayer {
                                alpha = if (hideOrigin) 0f else 1f
                                scaleX = pressBounceScale
                                scaleY = pressBounceScale
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .pointerInput(phase, snapshot.iconPressBounceEnabled) {
                                detectTapGestures(
                                    onPress = {
                                        isTargetPressed = true
                                        tryAwaitRelease()
                                        isTargetPressed = false
                                    },
                                    onTap = {
                                        if (phase == PreviewPhase.HOME) {
                                            triggerOpen()
                                        }
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PreviewMiniIcon(
                        icon = Icons.Rounded.Mail,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    PreviewMiniIcon(
                        icon = Icons.Rounded.Apps,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }

                // Mini Dock bar
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)),
                    )
                }
            }

            // Scrim Dim Layer
            if (wsDimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = wsDimAlpha)),
                )
            }

            // Morphing App Card Layer (Open / Close)
            val showGhostOrCard = phase == PreviewPhase.OPENING || phase == PreviewPhase.OPEN ||
                (phase == PreviewPhase.CLOSING && snapshot.closingGhostCardEnabled)
            if (showGhostOrCard) {
                val p = spatialProgress.coerceIn(0f, 1.06f)
                val activeScaleFactor = if (phase == PreviewPhase.CLOSING) {
                    snapshot.closeScaleFactor.coerceIn(0.6f, 1.15f)
                } else {
                    snapshot.openScaleFactor.coerceIn(0.6f, 1.25f)
                }
                val endW = if (phase == PreviewPhase.CLOSING) containerW * activeScaleFactor else containerW
                val endH = if (phase == PreviewPhase.CLOSING) containerH * activeScaleFactor else containerH
                val endX = (containerW - endW) * 0.5f
                val endY = (containerH - endH) * 0.5f

                val curX = originX + (endX - originX) * p
                val curY = originY + (endY - originY) * p
                val curW = (iconSizePx + (endW - iconSizePx) * p).coerceAtLeast(1f)
                val curH = (iconSizePx + (endH - iconSizePx) * p).coerceAtLeast(1f)
                val cornerPx = with(density) {
                    val startR = 19.dp.toPx()
                    val endR = 22.dp.toPx()
                    startR + (endR - startR) * p.coerceIn(0f, 1f)
                }
                val cornerDp = with(density) { cornerPx.toDp() }
                val cardWdp = with(density) { curW.toDp() }
                val cardHdp = with(density) { curH.toDp() }
                val cardAlpha = if (phase == PreviewPhase.CLOSING) {
                    (effectsProgress * 1.15f).coerceIn(0f, 1f)
                } else {
                    1f
                }

                val showSplashLogo = when (phase) {
                    PreviewPhase.OPENING -> snapshot.showAppLogoOnOpen && raw < 0.78f
                    PreviewPhase.CLOSING -> snapshot.closingGhostCardEnabled
                    PreviewPhase.OPEN -> false
                    PreviewPhase.HOME -> false
                }
                val showFakeAppContent = phase == PreviewPhase.OPEN ||
                    (phase == PreviewPhase.OPENING && raw >= 0.45f)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(curX.roundToInt(), curY.roundToInt()) }
                        .size(width = cardWdp, height = cardHdp)
                        .graphicsLayer { alpha = cardAlpha }
                        .clip(RoundedCornerShape(cornerDp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable {
                            if (phase == PreviewPhase.OPEN || phase == PreviewPhase.OPENING) {
                                triggerClose()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (showFakeAppContent) {
                        val contentAlpha = if (phase == PreviewPhase.OPEN) {
                            1f
                        } else {
                            ((raw - 0.45f) / 0.40f).coerceIn(0f, 1f)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp)
                                .graphicsLayer { alpha = contentAlpha },
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.animation_lab_preview_replay_close),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                )
                            }
                        }
                    }

                    if (showSplashLogo) {
                        val logoScale = 1f + 0.35f * activeScaleFactor * p.coerceIn(0f, 1f)
                        val logoAlpha = if (phase == PreviewPhase.OPENING) {
                            (1f - ((raw - 0.40f) / 0.38f).coerceIn(0f, 1f))
                        } else {
                            1f
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .graphicsLayer {
                                    scaleX = logoScale
                                    scaleY = logoScale
                                    alpha = logoAlpha
                                }
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // Floating status / close badge pill
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        if (isAppShowing) triggerClose() else triggerOpen()
                    },
            ) {
                Text(
                    text = if (isAppShowing) {
                        stringResource(R.string.animation_lab_preview_tap_close)
                    } else {
                        stringResource(R.string.animation_lab_preview_tap_open)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewMiniIcon(
    icon: ImageVector,
    containerColor: Color,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(containerColor.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}
