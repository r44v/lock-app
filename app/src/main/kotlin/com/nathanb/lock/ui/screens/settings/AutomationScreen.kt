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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nathanb.lock.R
import com.nathanb.lock.service.ExternalLockReceiver
import com.nathanb.lock.usage.UsageStatsSource
import com.nathanb.lock.ui.theme.LockTheme
import com.nathanb.lock.ui.viewmodel.LockViewModel

/** Fork: ways to start a lock without the tag. */
@Composable
fun AutomationScreen(
    viewModel: LockViewModel,
    onBack: () -> Unit,
    onEditUsageLimit: (Long) -> Unit = {},
) {
    val colors = LockTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val externalLockEnabled by viewModel.externalLockEnabled.collectAsStateWithLifecycle()
    val limits by viewModel.usageLimits.collectAsStateWithLifecycle()
    val usedToday by viewModel.usageTodayMs.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    var hasUsageAccess by remember { mutableStateOf(UsageStatsSource.hasPermission(context)) }

    // Back from system settings: re-read the permission and today's totals.
    LaunchedEffect(lifecycleOwner) {
        viewModel.ensureInstalledAppsLoaded()
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            hasUsageAccess = UsageStatsSource.hasPermission(context)
            viewModel.refreshUsageToday()
        }
    }
    val labels = remember(installedApps) { installedApps.associate { it.packageName to it.label } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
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
                text = stringResource(R.string.automation_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = colors.onSurface,
                letterSpacing = (-0.5).sp,
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.automation_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            lineHeight = 21.sp,
        )

        Spacer(Modifier.height(22.dp))
        SectionHeader(stringResource(R.string.usage_limits_section))
        if (!hasUsageAccess) {
            SettingsCard {
                SettingsRow(
                    icon = Icons.Outlined.Warning,
                    iconColor = colors.error,
                    title = stringResource(R.string.usage_access_title),
                    subtitle = stringResource(R.string.usage_access_desc),
                    onClick = { UsageStatsSource.openSettings(context) },
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        SettingsCard {
            limits.forEach { limit ->
                val names = limit.packages.map { labels[it] ?: it }.sorted().joinToString(", ")
                val limitText = pluralStringResource(
                    R.plurals.usage_limit_minutes_per_day, limit.limitMinutes, limit.limitMinutes,
                )
                val used = usedToday[limit.id]
                SettingsRow(
                    icon = Icons.Outlined.HourglassBottom,
                    title = names,
                    subtitle = if (used != null) {
                        stringResource(R.string.usage_limit_used_today, limitText, (used / 60_000L).toInt())
                    } else {
                        limitText
                    },
                    onClick = { onEditUsageLimit(limit.id) },
                    trailing = {
                        IconButton(onClick = { viewModel.deleteUsageLimit(limit.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.usage_limit_delete),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                    },
                )
                SettingsDivider()
            }
            SettingsRow(
                icon = Icons.Outlined.Add,
                title = stringResource(R.string.usage_limit_add),
                onClick = { onEditUsageLimit(0L) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.usage_limits_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(22.dp))
        SectionHeader(stringResource(R.string.external_lock_section))
        SettingsCard {
            SettingsRow(
                icon = Icons.Outlined.Bolt,
                title = stringResource(R.string.external_lock_toggle),
                trailing = {
                    Switch(
                        checked = externalLockEnabled,
                        onCheckedChange = { viewModel.setExternalLockEnabled(it) },
                        modifier = Modifier.scale(0.8f),
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.primary,
                            checkedThumbColor = colors.cardContainer,
                        ),
                    )
                },
            )
            SettingsDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.external_lock_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
                SelectionContainer {
                    Text(
                        text = ExternalLockReceiver.ACTION_LOCK,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = colors.onSurface,
                    )
                }
            }
        }

        Spacer(Modifier.height(120.dp))
    }
}
