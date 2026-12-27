package app.lawnchair.ui.preferences.destinations

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lawnchair.anim.AnimationPreset
import app.lawnchair.anim.PhysicsMode
import app.lawnchair.anim.PixelAnimationConfigHolder
import app.lawnchair.anim.PixelAnimationSnapshot
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.components.AnimationCurveGraph
import app.lawnchair.ui.preferences.components.AnimationLivePreviewCard
import app.lawnchair.ui.preferences.components.controls.SwitchPreference
import app.lawnchair.ui.preferences.components.layout.BottomSpacer
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceScaffold
import app.lawnchair.ui.preferences.components.layout.PreferenceTemplate
import app.lawnchair.ui.theme.preferenceGroupColor
import com.android.launcher3.R
import com.android.launcher3.util.MSDLPlayerWrapper
import com.google.android.msdl.data.model.MSDLToken
import java.util.Locale
import kotlin.math.roundToInt

private enum class AnimationLabTab(val labelRes: Int) {
    OPENING(R.string.animation_lab_tab_open),
    CLOSING(R.string.animation_lab_tab_close),
    MICRO(R.string.animation_lab_tab_micro),
}

@Composable
fun AnimationLabPreferences(
    modifier: Modifier = Modifier,
) {
    val prefs2 = preferenceManager2()
    val context = LocalContext.current
    val msdl = remember(context) { MSDLPlayerWrapper.INSTANCE.get(context) }

    var snapshot by remember {
        mutableStateOf(prefs2.readAnimationSnapshot())
    }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(prefs2) {
        snapshot = prefs2.readAnimationSnapshot()
        PixelAnimationConfigHolder.updateSnapshot(snapshot)
    }

    fun updateLive(updated: PixelAnimationSnapshot) {
        snapshot = updated
        PixelAnimationConfigHolder.updateSnapshot(updated)
    }

    fun commit(updated: PixelAnimationSnapshot) {
        snapshot = updated
        prefs2.applyAnimationSnapshotAsync(updated)
    }

    PreferenceScaffold(
        label = stringResource(R.string.animation_lab_label),
        isExpandedScreen = LocalIsExpandedScreen.current,
        modifier = modifier,
        bottomBar = {},
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            // Sticky interactive home-screen preview card so slider tweaks can be tested immediately.
            AnimationLivePreviewCard(snapshot = snapshot)

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(modifier = Modifier.height(4.dp))

                // Prominent "Show app logo when opening" switch
                PreferenceGroup {
                    SwitchPreference(
                        checked = snapshot.showAppLogoOnOpen,
                        onCheckedChange = { enabled ->
                            commit(
                                snapshot.copy(
                                    presetKey = AnimationPreset.CUSTOM.key,
                                    showAppLogoOnOpen = enabled,
                                ),
                            )
                        },
                        label = stringResource(R.string.animation_lab_show_app_logo_label),
                        description = stringResource(R.string.animation_lab_show_app_logo_description),
                    )
                }

                // Curated presets + Reset to Default
                PresetSelectorBar(
                    activePresetKey = snapshot.presetKey,
                    onSelectPreset = { preset ->
                        msdl.playToken(MSDLToken.TAP_MEDIUM_EMPHASIS)
                        commit(preset.toSnapshot())
                    },
                    onResetDefault = {
                        msdl.playToken(MSDLToken.TAP_MEDIUM_EMPHASIS)
                        commit(AnimationPreset.PIXEL_EXPRESSIVE.toSnapshot())
                    },
                )

                // Section tabs: App Opening | App Closing | Micro-Animations
                AnimationLabTabRow(
                    selectedTab = selectedTab,
                    onSelectTab = { idx ->
                        msdl.playToken(MSDLToken.TAP_LOW_EMPHASIS)
                        selectedTab = idx
                    },
                )

                when (AnimationLabTab.entries[selectedTab]) {
                    AnimationLabTab.OPENING -> {
                        val mode = PhysicsMode.fromId(snapshot.openPhysicsMode)
                        PhysicsPhaseEditor(
                            mode = mode,
                            stiffness = snapshot.openSpatialStiffness,
                            damping = snapshot.openSpatialDamping,
                            effectsSpeed = snapshot.openEffectsSpeed,
                            scaleFactor = snapshot.openScaleFactor,
                            wsZoom = snapshot.openWorkspaceZoom,
                            wsDim = snapshot.openWorkspaceDim,
                            durationMs = snapshot.openBezierDurationMs,
                            x1 = snapshot.openBezierX1,
                            y1 = snapshot.openBezierY1,
                            x2 = snapshot.openBezierX2,
                            y2 = snapshot.openBezierY2,
                            onSelectMode = { newMode ->
                                msdl.playToken(MSDLToken.TAP_LOW_EMPHASIS)
                                commit(
                                    snapshot.copy(
                                        presetKey = AnimationPreset.CUSTOM.key,
                                        openPhysicsMode = newMode.id,
                                    ),
                                )
                            },
                            onLiveUpdate = { s, d, ef, sc, z, dim, dur, px1, py1, px2, py2 ->
                                updateLive(
                                    snapshot.copy(
                                        presetKey = AnimationPreset.CUSTOM.key,
                                        openSpatialStiffness = s,
                                        openSpatialDamping = d,
                                        openEffectsSpeed = ef,
                                        openScaleFactor = sc,
                                        openWorkspaceZoom = z,
                                        openWorkspaceDim = dim,
                                        openBezierDurationMs = dur,
                                        openBezierX1 = px1,
                                        openBezierY1 = py1,
                                        openBezierX2 = px2,
                                        openBezierY2 = py2,
                                    ),
                                )
                            },
                            onCommit = { commit(PixelAnimationConfigHolder.current) },
                        )
                    }

                    AnimationLabTab.CLOSING -> {
                        val mode = PhysicsMode.fromId(snapshot.closePhysicsMode)
                        PhysicsPhaseEditor(
                            mode = mode,
                            stiffness = snapshot.closeSpatialStiffness,
                            damping = snapshot.closeSpatialDamping,
                            effectsSpeed = snapshot.closeEffectsSpeed,
                            scaleFactor = snapshot.closeScaleFactor,
                            wsZoom = snapshot.closeWorkspaceZoom,
                            wsDim = snapshot.closeWorkspaceDim,
                            durationMs = snapshot.closeBezierDurationMs,
                            x1 = snapshot.closeBezierX1,
                            y1 = snapshot.closeBezierY1,
                            x2 = snapshot.closeBezierX2,
                            y2 = snapshot.closeBezierY2,
                            onSelectMode = { newMode ->
                                msdl.playToken(MSDLToken.TAP_LOW_EMPHASIS)
                                commit(
                                    snapshot.copy(
                                        presetKey = AnimationPreset.CUSTOM.key,
                                        closePhysicsMode = newMode.id,
                                    ),
                                )
                            },
                            onLiveUpdate = { s, d, ef, sc, z, dim, dur, px1, py1, px2, py2 ->
                                updateLive(
                                    snapshot.copy(
                                        presetKey = AnimationPreset.CUSTOM.key,
                                        closeSpatialStiffness = s,
                                        closeSpatialDamping = d,
                                        closeEffectsSpeed = ef,
                                        closeScaleFactor = sc,
                                        closeWorkspaceZoom = z,
                                        closeWorkspaceDim = dim,
                                        closeBezierDurationMs = dur,
                                        closeBezierX1 = px1,
                                        closeBezierY1 = py1,
                                        closeBezierX2 = px2,
                                        closeBezierY2 = py2,
                                    ),
                                )
                            },
                            onCommit = { commit(PixelAnimationConfigHolder.current) },
                        )
                    }

                    AnimationLabTab.MICRO -> {
                        PreferenceGroup(heading = stringResource(R.string.animation_lab_tab_micro)) {
                            SwitchPreference(
                                checked = snapshot.iconPressBounceEnabled,
                                onCheckedChange = { enabled ->
                                    commit(
                                        snapshot.copy(
                                            presetKey = AnimationPreset.CUSTOM.key,
                                            iconPressBounceEnabled = enabled,
                                        ),
                                    )
                                },
                                label = stringResource(R.string.animation_lab_micro_icon_bounce_label),
                                description = stringResource(R.string.animation_lab_micro_icon_bounce_desc),
                            )
                            SwitchPreference(
                                checked = snapshot.workspaceZoomDimEnabled,
                                onCheckedChange = { enabled ->
                                    commit(
                                        snapshot.copy(
                                            presetKey = AnimationPreset.CUSTOM.key,
                                            workspaceZoomDimEnabled = enabled,
                                        ),
                                    )
                                },
                                label = stringResource(R.string.animation_lab_micro_ws_zoom_dim_label),
                                description = stringResource(R.string.animation_lab_micro_ws_zoom_dim_desc),
                            )
                            SwitchPreference(
                                checked = snapshot.folderSpringMorphEnabled,
                                onCheckedChange = { enabled ->
                                    commit(
                                        snapshot.copy(
                                            presetKey = AnimationPreset.CUSTOM.key,
                                            folderSpringMorphEnabled = enabled,
                                        ),
                                    )
                                },
                                label = stringResource(R.string.animation_lab_micro_folder_morph_label),
                                description = stringResource(R.string.animation_lab_micro_folder_morph_desc),
                            )
                            SwitchPreference(
                                checked = snapshot.allAppsSpringSettleEnabled,
                                onCheckedChange = { enabled ->
                                    commit(
                                        snapshot.copy(
                                            presetKey = AnimationPreset.CUSTOM.key,
                                            allAppsSpringSettleEnabled = enabled,
                                        ),
                                    )
                                },
                                label = stringResource(R.string.animation_lab_micro_drawer_settle_label),
                                description = stringResource(R.string.animation_lab_micro_drawer_settle_desc),
                            )
                            SwitchPreference(
                                checked = snapshot.closingGhostCardEnabled,
                                onCheckedChange = { enabled ->
                                    commit(
                                        snapshot.copy(
                                            presetKey = AnimationPreset.CUSTOM.key,
                                            closingGhostCardEnabled = enabled,
                                        ),
                                    )
                                },
                                label = stringResource(R.string.animation_lab_micro_closing_ghost_label),
                                description = stringResource(R.string.animation_lab_micro_closing_ghost_desc),
                            )
                        }
                    }
                }

                BottomSpacer()
            }
        }
    }
}

@Composable
private fun PresetSelectorBar(
    activePresetKey: String,
    onSelectPreset: (AnimationPreset) -> Unit,
    onResetDefault: () -> Unit,
) {
    val presetLabels = listOf(
        AnimationPreset.PIXEL_EXPRESSIVE to R.string.animation_lab_preset_pixel_expressive,
        AnimationPreset.PIXEL_CLASSIC to R.string.animation_lab_preset_pixel_classic,
        AnimationPreset.ULTRA_SNAPPY to R.string.animation_lab_preset_ultra_snappy,
        AnimationPreset.BUTTERY_SMOOTH to R.string.animation_lab_preset_buttery_smooth,
        AnimationPreset.INSTANT_MINIMAL to R.string.animation_lab_preset_instant_minimal,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.animation_lab_presets_heading),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            OutlinedButton(
                onClick = onResetDefault,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text(
                    text = stringResource(R.string.animation_lab_reset_default),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presetLabels.forEach { (preset, labelRes) ->
                FilterChip(
                    selected = activePresetKey == preset.key,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun AnimationLabTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(CircleShape)
            .background(preferenceGroupColor()),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        AnimationLabTab.entries.forEachIndexed { index, tab ->
            val selected = index == selectedTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                        },
                    )
                    .clickable { onSelectTab(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(tab.labelRes),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun PhysicsPhaseEditor(
    mode: PhysicsMode,
    stiffness: Float,
    damping: Float,
    effectsSpeed: Float,
    scaleFactor: Float,
    wsZoom: Float,
    wsDim: Float,
    durationMs: Int,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    onSelectMode: (PhysicsMode) -> Unit,
    onLiveUpdate: (
        stiffness: Float,
        damping: Float,
        effectsSpeed: Float,
        scaleFactor: Float,
        wsZoom: Float,
        wsDim: Float,
        durationMs: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ) -> Unit,
    onCommit: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = stringResource(R.string.animation_lab_physics_mode),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == PhysicsMode.SPRING,
                    onClick = { onSelectMode(PhysicsMode.SPRING) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(stringResource(R.string.animation_lab_mode_spring))
                }
                SegmentedButton(
                    selected = mode == PhysicsMode.CUBIC_BEZIER,
                    onClick = { onSelectMode(PhysicsMode.CUBIC_BEZIER) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(stringResource(R.string.animation_lab_mode_bezier))
                }
            }
        }

        AnimationCurveGraph(
            mode = mode,
            stiffness = stiffness,
            dampingRatio = damping,
            durationMs = durationMs,
            bezierX1 = x1,
            bezierY1 = y1,
            bezierX2 = x2,
            bezierY2 = y2,
        )

        PreferenceGroup {
            if (mode == PhysicsMode.SPRING) {
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_stiffness),
                    value = stiffness,
                    valueRange = 120f..1200f,
                    valueFormatter = { "${it.roundToInt()}" },
                    onLiveChange = { newVal ->
                        onLiveUpdate(newVal, damping, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, x1, y1, x2, y2)
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_damping),
                    value = damping,
                    valueRange = 0.40f..1.30f,
                    valueFormatter = { String.format(Locale.US, "%.2f", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, newVal, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, x1, y1, x2, y2)
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_effects_speed),
                    value = effectsSpeed,
                    valueRange = 0.50f..2.50f,
                    valueFormatter = { String.format(Locale.US, "%.2f×", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, damping, newVal, scaleFactor, wsZoom, wsDim, durationMs, x1, y1, x2, y2)
                    },
                    onCommit = onCommit,
                )
            } else {
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_duration),
                    value = durationMs.toFloat(),
                    valueRange = 100f..800f,
                    valueFormatter = { "${it.roundToInt()} ms" },
                    onLiveChange = { newVal ->
                        onLiveUpdate(
                            stiffness,
                            damping,
                            effectsSpeed,
                            scaleFactor,
                            wsZoom,
                            wsDim,
                            (newVal / 10f).roundToInt() * 10,
                            x1,
                            y1,
                            x2,
                            y2,
                        )
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_x1),
                    value = x1,
                    valueRange = 0f..1f,
                    valueFormatter = { String.format(Locale.US, "%.2f", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, newVal, y1, x2, y2)
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_y1),
                    value = y1,
                    valueRange = -0.30f..1.30f,
                    valueFormatter = { String.format(Locale.US, "%.2f", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, x1, newVal, x2, y2)
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_x2),
                    value = x2,
                    valueRange = 0f..1f,
                    valueFormatter = { String.format(Locale.US, "%.2f", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, x1, y1, newVal, y2)
                    },
                    onCommit = onCommit,
                )
                LiveFloatSlider(
                    label = stringResource(R.string.animation_lab_slider_y2),
                    value = y2,
                    valueRange = -0.30f..1.30f,
                    valueFormatter = { String.format(Locale.US, "%.2f", it) },
                    onLiveChange = { newVal ->
                        onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, wsZoom, wsDim, durationMs, x1, y1, x2, newVal)
                    },
                    onCommit = onCommit,
                )
            }

            LiveFloatSlider(
                label = stringResource(R.string.animation_lab_slider_scale_factor),
                value = scaleFactor,
                valueRange = 0.60f..1.20f,
                valueFormatter = { String.format(Locale.US, "%.2f×", it) },
                onLiveChange = { newVal ->
                    onLiveUpdate(stiffness, damping, effectsSpeed, newVal, wsZoom, wsDim, durationMs, x1, y1, x2, y2)
                },
                onCommit = onCommit,
            )
            LiveFloatSlider(
                label = stringResource(R.string.animation_lab_slider_ws_zoom),
                value = wsZoom,
                valueRange = 0f..0.15f,
                valueFormatter = { String.format(Locale.US, "%.1f%%", it * 100f) },
                onLiveChange = { newVal ->
                    onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, newVal, wsDim, durationMs, x1, y1, x2, y2)
                },
                onCommit = onCommit,
            )
            LiveFloatSlider(
                label = stringResource(R.string.animation_lab_slider_ws_dim),
                value = wsDim,
                valueRange = 0f..0.60f,
                valueFormatter = { "${(it * 100f).roundToInt()}%" },
                onLiveChange = { newVal ->
                    onLiveUpdate(stiffness, damping, effectsSpeed, scaleFactor, wsZoom, newVal, durationMs, x1, y1, x2, y2)
                },
                onCommit = onCommit,
            )
        }
    }
}

@Composable
private fun LiveFloatSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueFormatter: (Float) -> String,
    onLiveChange: (Float) -> Unit,
    onCommit: () -> Unit,
) {
    PreferenceTemplate(
        title = {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                )
                Text(
                    text = valueFormatter(value),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        description = {
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onLiveChange,
                onValueChangeFinished = onCommit,
                valueRange = valueRange,
                modifier = Modifier
                    .padding(top = 2.dp, bottom = 8.dp)
                    .height(24.dp),
            )
        },
    )
}
