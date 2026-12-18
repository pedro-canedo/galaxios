package com.watchbridge.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.ui.theme.EloIcons
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.watchbridge.ancs.AncsConstants
import com.watchbridge.call.WatchCalls
import com.watchbridge.notification.AppNameResolver
import com.watchbridge.notification.NotificationIcons
import com.watchbridge.phone.PhoneLink
import com.watchbridge.phone.WatchCalendar
import com.watchbridge.phone.WatchContacts
import com.watchbridge.phone.WatchSettings
import kotlin.concurrent.thread
import com.watchbridge.settings.SettingsManager
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.SectionHeader
import com.watchbridge.ui.components.SwitchRow
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.theme.SystemColors
import com.watchbridge.update.AppUpdater
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The pages of Settings: short lists instead of one long one. */
private enum class Page(@StringRes val title: Int) {
    MAIN(R.string.set_title), NOTIFICATIONS(R.string.set_notifications), APPS(R.string.set_apps), ALERTS(R.string.set_alerts)
}

@Composable
fun SettingsScreen(settings: SettingsManager) {
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    BackHandler(page != Page.MAIN) { page = if (page == Page.APPS) Page.NOTIFICATIONS else Page.MAIN }
    // Every page starts at its top
    key(page) {
        when (page) {
            Page.MAIN -> MainSettings(settings) { page = it }
            Page.NOTIFICATIONS -> NotificationSettings(settings) { page = Page.APPS }
            Page.APPS -> AppSettings(settings)
            Page.ALERTS -> AlertSettings(settings)
        }
    }
}

@Composable
private fun MainSettings(settings: SettingsManager, onOpen: (Page) -> Unit) {
    val callsOnWatch by settings.callsOnWatch.collectAsState()
    val showPhoneInfo by settings.showPhoneInfo.collectAsState()
    val context = LocalContext.current
    // Turning stringResource(R.string.set_calls) on needs the phone permissions first
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results -> settings.setCallsOnWatch(results.values.all { it }) }
    // The iPhone's contacts and calendar in the watch's own apps
    var contactsOn by remember { mutableStateOf(WatchContacts.isOn(context)) }
    var calendarOn by remember { mutableStateOf(WatchCalendar.isOn(context)) }
    var hidesIcon by remember { mutableStateOf(WatchSettings.hidesDisconnectedIcon(context)) }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        contactsOn = results.values.all { it }
        if (contactsOn) thread { WatchContacts.setOn(context, true) }
    }
    val calendarLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        calendarOn = results.values.all { it }
        if (calendarOn) {
            WatchCalendar.setOn(context, true)
            PhoneLink.refreshAgenda()
        }
    }
    val updateState by AppUpdater.state.collectAsState()
    var canInstall by remember { mutableStateOf(AppUpdater.canInstallUpdates(context)) }
    var showAdbHint by remember { mutableStateOf(false) }
    val openInstallSettings = {
        if (!AppUpdater.openInstallPermissionSettings(context)) showAdbHint = true
    }

    // Check once when Settings opens, so an available update shows up right away
    LaunchedEffect(Unit) {
        if (AppUpdater.state.value == AppUpdater.State.Idle) AppUpdater.checkForUpdate(context)
    }
    // Back from the system "Install unknown apps" screen: refresh, and continue a waiting update
    LifecycleResumeEffect(Unit) {
        canInstall = AppUpdater.canInstallUpdates(context)
        val waiting = AppUpdater.state.value as? AppUpdater.State.NeedsInstallPermission
        if (waiting != null && canInstall) AppUpdater.downloadAndInstall(context, waiting.release)
        onPauseOrDispose { }
    }

    WatchList(stringResource(Page.MAIN.title)) {
        item {
            NavigationRow(stringResource(R.string.set_notifications), EloIcons.Bell) { onOpen(Page.NOTIFICATIONS) }
        }
        item { NavigationRow(stringResource(R.string.set_alerts), EloIcons.Warn) { onOpen(Page.ALERTS) } }
        item {
            SwitchRow(
                stringResource(R.string.set_calls), callsOnWatch && WatchCalls.hasPermissions(context),
                stringResource(R.string.set_calls_detail)
            ) { enable ->
                if (enable && !WatchCalls.hasPermissions(context)) callPermissionLauncher.launch(WatchCalls.PERMISSIONS)
                else settings.setCallsOnWatch(enable)
            }
        }
        if (callsOnWatch) item {
            Footnote(stringResource(R.string.set_calls_hint))
        }
        item {
            SwitchRow(stringResource(R.string.set_phone_tile), showPhoneInfo, stringResource(R.string.set_phone_tile_detail)) {
                settings.setShowPhoneInfo(it)
            }
        }
        if (WatchSettings.canWriteSecure(context)) item {
            SwitchRow(stringResource(R.string.set_hide_icon), hidesIcon, stringResource(R.string.set_hide_icon_detail)) { on ->
                hidesIcon = on
                WatchSettings.setHidesDisconnectedIcon(context, on)
            }
        }
        item {
            SwitchRow(stringResource(R.string.set_contacts), contactsOn, stringResource(R.string.set_contacts_detail)) { on ->
                if (on && !WatchContacts.isAllowed(context)) contactsLauncher.launch(WatchContacts.permissions)
                else {
                    contactsOn = on
                    thread { WatchContacts.setOn(context, on) }
                }
            }
        }
        item {
            SwitchRow(stringResource(R.string.set_calendar), calendarOn, stringResource(R.string.set_calendar_detail)) { on ->
                if (on && !WatchCalendar.isAllowed(context)) calendarLauncher.launch(WatchCalendar.permissions)
                else {
                    calendarOn = on
                    thread { WatchCalendar.setOn(context, on) }
                    if (on) PhoneLink.refreshAgenda()
                }
            }
        }

        if (AppUpdater.ENABLED) {
            item { SectionHeader(stringResource(R.string.set_update_header)) }
            item {
                UpdateRow(
                    updateState, remember { AppUpdater.installedVersion(context) },
                    onCheck = { AppUpdater.checkForUpdate(context) },
                    onInstall = { AppUpdater.downloadAndInstall(context, it) },
                    onAllowInstalls = openInstallSettings
                )
            }
            (updateState as? AppUpdater.State.Failed)?.let { failed -> item { Footnote(failed.message) } }
            if (!canInstall) item {
                NavigationRow(
                    stringResource(R.string.set_allow_updates), R.drawable.ic_install_apps, SystemColors.Blue, stringResource(R.string.set_allow_updates_detail),
                    onClick = openInstallSettings
                )
            }
            if (showAdbHint && !canInstall) item {
                Footnote(stringResource(R.string.set_adb_hint, AppUpdater.installPermissionAdbCommand(context)))
            }
        }
    }
}

@Composable
private fun AlertSettings(settings: SettingsManager) {
    val phoneBatteryAlert by settings.phoneBatteryAlert.collectAsState()
    val leftBehindAlert by settings.leftBehindAlert.collectAsState()
    WatchList(stringResource(Page.ALERTS.title)) {
        item {
            SwitchRow(stringResource(R.string.set_phone_battery), phoneBatteryAlert, stringResource(R.string.set_phone_battery_detail)) {
                settings.setPhoneBatteryAlert(it)
            }
        }
        item {
            SwitchRow(stringResource(R.string.set_left_behind), leftBehindAlert, stringResource(R.string.set_left_behind_detail)) {
                settings.setLeftBehindAlert(it)
            }
        }
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            var morning by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.watchbridge.phone.Morning.isOn(context)) }
            SwitchRow(stringResource(R.string.set_morning), morning, stringResource(R.string.set_morning_detail)) {
                com.watchbridge.phone.Morning.setOn(context, it)
                morning = it
            }
        }
    }
}

private val CATEGORIES: List<Pair<Byte, Int>> = listOf(
    AncsConstants.CATEGORY_INCOMING_CALL to R.string.cat_incoming,
    AncsConstants.CATEGORY_MISSED_CALL to R.string.cat_missed,
    AncsConstants.CATEGORY_VOICEMAIL to R.string.cat_voicemail,
    AncsConstants.CATEGORY_SOCIAL to R.string.cat_social,
    AncsConstants.CATEGORY_SCHEDULE to R.string.cat_schedule,
    AncsConstants.CATEGORY_EMAIL to R.string.cat_email,
    AncsConstants.CATEGORY_NEWS to R.string.cat_news,
    AncsConstants.CATEGORY_HEALTH_AND_FITNESS to R.string.cat_health,
    AncsConstants.CATEGORY_BUSINESS_AND_FINANCE to R.string.cat_business,
    AncsConstants.CATEGORY_LOCATION to R.string.cat_location,
    AncsConstants.CATEGORY_ENTERTAINMENT to R.string.cat_entertainment,
    AncsConstants.CATEGORY_OTHER to R.string.cat_other
)

@Composable
private fun NotificationSettings(settings: SettingsManager, onApps: () -> Unit) {
    val vibration by settings.vibrationEnabled.collectAsState()
    val respectDnd by settings.respectDnd.collectAsState()
    val showPreExisting by settings.showPreExisting.collectAsState()
    val showSilent by settings.showSilent.collectAsState()
    val muted by settings.mutedApps.collectAsState()
    val categories = settings.getAllCategoryFilters()
    WatchList(stringResource(Page.NOTIFICATIONS.title)) {
        item {
            NavigationRow(
                stringResource(R.string.set_apps), EloIcons.Grid,
                if (muted.isEmpty()) stringResource(R.string.set_all_on) else stringResource(R.string.set_n_off, muted.size), onApps
            )
        }
        item {
            SwitchRow(stringResource(R.string.set_vibration), vibration, stringResource(R.string.set_vibration_detail)) { settings.setVibrationEnabled(it) }
        }
        item {
            SwitchRow(stringResource(R.string.set_dnd), respectDnd, stringResource(R.string.set_dnd_detail)) { settings.setRespectDnd(it) }
        }
        item {
            SwitchRow(stringResource(R.string.set_silent), showSilent, stringResource(R.string.set_silent_detail)) { settings.setShowSilent(it) }
        }
        item {
            SwitchRow(stringResource(R.string.set_earlier), showPreExisting, stringResource(R.string.set_earlier_detail)) {
                settings.setShowPreExisting(it)
            }
        }
        item { SectionHeader(stringResource(R.string.set_kinds)) }
        items(CATEGORIES) { (category, name) ->
            SwitchRow(stringResource(name), categories[category] ?: true, icon = NotificationIcons.iconForCategory(category)) {
                settings.setCategoryEnabled(category, it)
            }
        }
    }
}

/** One switch per iPhone app that has sent something, as in the Watch app's "Mirror iPhone Alerts From". */
@Composable
private fun AppSettings(settings: SettingsManager) {
    val context = LocalContext.current
    val muted by settings.mutedApps.collectAsState()
    val apps = remember { AppNameResolver.knownApps(context) }
    WatchList(stringResource(Page.APPS.title)) {
        if (apps.isEmpty()) item { Footnote(stringResource(R.string.set_apps_empty)) }
        items(apps) { (id, name) ->
            SwitchRow(name, id !in muted) { settings.setAppMuted(id, !it) }
        }
    }
}

@Composable
private fun UpdateRow(
    state: AppUpdater.State,
    installedVersion: String,
    onCheck: () -> Unit,
    onInstall: (AppUpdater.Release) -> Unit,
    onAllowInstalls: () -> Unit
) {
    val context = LocalContext.current
    val version = context.getString(R.string.upd_version, installedVersion)
    // label, detail, and what tapping does (null = busy, not tappable)
    val (label, detail, onClick) = when (state) {
        AppUpdater.State.Idle -> Triple(context.getString(R.string.upd_check), version, onCheck)
        AppUpdater.State.Checking -> Triple(context.getString(R.string.upd_checking), version, null)
        is AppUpdater.State.UpToDate -> Triple(context.getString(R.string.upd_up_to_date), version, onCheck)
        is AppUpdater.State.Available -> Triple(
            context.getString(R.string.upd_to, state.release.version),
            context.getString(R.string.upd_size_tap, formatMegabytes(state.release.apkSizeBytes, context.getString(R.string.upd_unknown_size))),
            { onInstall(state.release) }
        )
        is AppUpdater.State.Downloading -> Triple(
            context.getString(R.string.upd_downloading, (state.progress * 100).roundToInt()),
            context.getString(R.string.upd_version, state.release.version), null
        )
        AppUpdater.State.Installing -> Triple(context.getString(R.string.upd_installing), context.getString(R.string.upd_confirm_next), null)
        is AppUpdater.State.NeedsInstallPermission ->
            Triple(stringResource(R.string.set_allow_updates), context.getString(R.string.upd_then_continues), onAllowInstalls)
        is AppUpdater.State.Failed -> Triple(
            context.getString(R.string.upd_failed), context.getString(R.string.upd_try_again),
            state.release?.let { release -> { onInstall(release) } } ?: onCheck
        )
    }
    NavigationRow(label, EloIcons.Refresh, detail) { onClick?.invoke() }
}

private fun formatMegabytes(bytes: Long, unknown: String): String =
    if (bytes > 0) "%.1f MB".format(bytes / 1_048_576f) else unknown
