package com.openminis.app.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.openminis.app.R
import com.openminis.app.release.AuraMinisReleaseNotice
import com.openminis.app.release.AuraMinisReleaseNotice.Result
import com.openminis.app.release.AuraMinisReleasePolicy
import com.openminis.app.ui.components.openExternalUrl
import kotlinx.coroutines.launch

@Composable
internal fun AuraMinisReleaseNoticeSection() {
    val context = LocalContext.current
    if (!AuraMinisReleaseNotice.isAuraMinis(context)) return
    val state by AuraMinisReleaseNotice.state.collectAsState()
    val scope = rememberCoroutineScope()
    var manualChecking by remember { mutableStateOf(false) }
    var manualResult by remember { mutableStateOf<Result?>(null) }
    var savingAuto by remember { mutableStateOf(false) }
    LaunchedEffect(context) { AuraMinisReleaseNotice.load(context) }

    val release = state.release
    val status = when {
        manualChecking -> stringResource(R.string.aura_release_checking)
        else -> when (manualResult) {
            Result.CURRENT -> stringResource(R.string.aura_release_current)
            Result.NO_RELEASE -> stringResource(R.string.aura_release_none)
            Result.FAILED -> stringResource(R.string.aura_release_failed)
            Result.TOO_SOON -> stringResource(R.string.aura_release_too_soon)
            else -> null
        }
    }
    SettingsSection(
        header = stringResource(R.string.aura_release_header),
        footer = stringResource(R.string.aura_release_footer),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.aura_release_auto),
            checked = state.autoEnabled == true,
            enabled = state.autoEnabled != null && !savingAuto,
            onCheckedChange = { enabled ->
                savingAuto = true
                scope.launch {
                    try {
                        AuraMinisReleaseNotice.setAutoEnabled(context, enabled)
                    } finally {
                        savingAuto = false
                    }
                }
            },
        )
        SettingsRow(
            title = stringResource(R.string.aura_release_check),
            subtitle = status,
            showChevron = false,
            onClick = if (state.checking || manualChecking) null else ({
                manualChecking = true
                manualResult = null
                scope.launch {
                    try {
                        manualResult = AuraMinisReleaseNotice.check(context, manual = true)
                    } finally {
                        manualChecking = false
                    }
                }
            }),
        )
        val githubUrl = release?.githubUrl ?: AuraMinisReleasePolicy.RELEASES_URL
        val mirrorUrl = release?.mirrorUrl
        SettingsRow(
            title = stringResource(R.string.aura_release_github),
            subtitle = release?.let { stringResource(R.string.aura_release_available, it.versionName) },
            titleColor = if (release != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            onClick = { openExternalUrl(context, githubUrl) },
            showDivider = mirrorUrl != null,
        )
        if (mirrorUrl != null) {
            SettingsRow(
                title = stringResource(R.string.aura_release_mirror),
                onClick = { openExternalUrl(context, mirrorUrl) },
                showDivider = false,
            )
        }
    }
}
