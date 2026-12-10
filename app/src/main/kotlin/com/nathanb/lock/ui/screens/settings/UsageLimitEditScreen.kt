package com.nathanb.lock.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nathanb.lock.R
import com.nathanb.lock.ui.screens.apppicker.AppCard
import com.nathanb.lock.ui.screens.apppicker.AppSearchBar
import com.nathanb.lock.ui.screens.profile.StepperButton
import com.nathanb.lock.ui.theme.LockTheme
import com.nathanb.lock.ui.theme.SatoshiFamily
import com.nathanb.lock.ui.viewmodel.LockViewModel
import com.nathanb.lock.util.Constants

/** Steps of the minutes stepper: fine below an hour, coarse above. */
private val LIMIT_STEPS = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240)
private const val DEFAULT_LIMIT_MINUTES = 60

/** Fork: pick the apps of one usage limit and their shared daily time. [limitId] 0 = new. */
@Composable
fun UsageLimitEditScreen(
    viewModel: LockViewModel,
    limitId: Long,
    onBack: () -> Unit,
) {
    val colors = LockTheme.colors
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val iconCache by viewModel.appIconCache.collectAsStateWithLifecycle()
    val limits by viewModel.usageLimits.collectAsStateWithLifecycle()

    val selected = remember { mutableStateListOf<String>() }
    var minutes by remember { mutableIntStateOf(DEFAULT_LIMIT_MINUTES) }
    var initialized by remember { mutableStateOf(limitId == 0L) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.ensureInstalledAppsLoaded() }
    LaunchedEffect(limits) {
        if (initialized) return@LaunchedEffect
        limits.firstOrNull { it.id == limitId }?.let { limit ->
            selected.addAll(limit.packages)
            minutes = limit.limitMinutes
            initialized = true
        }
    }

    val apps = remember(installedApps, query) {
        installedApps
            .filter { it.packageName !in Constants.WHITELISTED_PACKAGES }
            .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
            .sortedBy { it.label.lowercase() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(54.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = colors.primary,
                )
            }
            Text(
                text = stringResource(R.string.usage_limit_edit_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = colors.onSurface,
                letterSpacing = (-0.5).sp,
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(stringResource(R.string.usage_limit_time_label))
                    MinutesStepper(minutes = minutes, onChange = { minutes = it })
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(stringResource(R.string.usage_limit_apps_label))
                    AppSearchBar(query = query, onQueryChange = { query = it })
                }
            }
            items(apps, key = { it.packageName }) { app ->
                viewModel.getAppIcon(app.packageName)
                AppCard(
                    app = app,
                    isSelected = app.packageName in selected,
                    icon = iconCache[app.packageName],
                    onToggle = {
                        if (app.packageName in selected) selected.remove(app.packageName)
                        else selected.add(app.packageName)
                    },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
        }

        Button(
            onClick = {
                viewModel.saveUsageLimit(limitId, selected.toSet(), minutes)
                onBack()
            },
            enabled = selected.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
        ) {
            Text(
                text = if (selected.isEmpty()) {
                    stringResource(R.string.usage_limit_pick_apps)
                } else {
                    stringResource(R.string.action_save)
                },
            )
        }
    }
}

@Composable
private fun MinutesStepper(minutes: Int, onChange: (Int) -> Unit) {
    val colors = LockTheme.colors
    val index = LIMIT_STEPS.indexOfFirst { it >= minutes }.let { if (it < 0) LIMIT_STEPS.lastIndex else it }
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StepperButton(
                icon = Icons.Outlined.Remove,
                contentDescription = stringResource(R.string.profile_duration_decrease),
                background = colors.onSurfaceVariant.copy(alpha = 0.08f),
                tint = colors.onSurface,
                enabled = index > 0,
                onClick = { onChange(LIMIT_STEPS[(index - 1).coerceAtLeast(0)]) },
            )
            Text(
                text = pluralStringResource(R.plurals.usage_limit_minutes_per_day, minutes, minutes),
                fontFamily = SatoshiFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.onSurface,
            )
            StepperButton(
                icon = Icons.Outlined.Add,
                contentDescription = stringResource(R.string.profile_duration_increase),
                background = colors.primary,
                tint = Color.White,
                enabled = index < LIMIT_STEPS.lastIndex,
                onClick = { onChange(LIMIT_STEPS[(index + 1).coerceAtMost(LIMIT_STEPS.lastIndex)]) },
            )
        }
    }
}
