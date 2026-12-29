package com.khorchika.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

data class NavItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val PillWidth = 60.dp

/** Bottom tabs with one pill that travels to the chosen tab. */
@Composable
fun NavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Surface(
        color = scheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        shadowElevation = 12.dp,
    ) {
        BoxWithConstraints(Modifier.navigationBarsPadding().fillMaxWidth().height(72.dp).padding(horizontal = 6.dp)) {
            val slot = maxWidth / items.size
            val x by animateDpAsState(
                slot * selected + (slot - PillWidth) / 2,
                spring(dampingRatio = 0.68f, stiffness = 380f),
                label = "pill",
            )
            Box(
                Modifier.offset { IntOffset(x.roundToPx(), 10.dp.roundToPx()) }.size(PillWidth, 32.dp)
                    .background(scheme.primaryContainer, CircleShape),
            )
            Row(Modifier.selectableGroup()) {
                items.forEachIndexed { index, item ->
                    val chosen = index == selected
                    val tint by animateColorAsState(if (chosen) scheme.onPrimaryContainer else scheme.onSurfaceVariant, label = "tint")
                    val scale by animateFloatAsState(
                        if (chosen) 1.12f else 1f,
                        spring(dampingRatio = 0.4f, stiffness = 420f),
                        label = "icon",
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(chosen, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
                                if (!chosen) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(index)
                            }
                            .padding(top = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Crossfade(chosen, Modifier.graphicsLayer { scaleX = scale; scaleY = scale }, label = "icon") {
                            Icon(if (it) item.selectedIcon else item.icon, null, tint = tint)
                        }
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (chosen) scheme.onSurface else scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
