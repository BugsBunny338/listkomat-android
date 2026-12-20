package cz.flipcom.listkomat.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cz.flipcom.listkomat.AppViewModel
import cz.flipcom.listkomat.R
import cz.flipcom.listkomat.data.SmsPurchase
import cz.flipcom.listkomat.model.AppTheme
import cz.flipcom.listkomat.model.AppearanceMode
import cz.flipcom.listkomat.model.LocationState
import cz.flipcom.listkomat.model.NearestCity
import cz.flipcom.listkomat.model.Purchase
import cz.flipcom.listkomat.model.title
import java.util.Locale

/**
 * Mirrors the iOS flow: the home screen IS the current city's ticket list
 * (the GPS-nearest city, or a manual pick — rules in CitySelection), with the
 * city picker behind a top-bar action. With no city to show, an empty state
 * explains why and opens the picker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListkomatApp(viewModel: AppViewModel) {
    val context = LocalContext.current
    val catalog by viewModel.catalog.collectAsState()
    val refreshFailed by viewModel.refreshFailed.collectAsState()
    val activeTicket by viewModel.activeTicket.collectAsState()
    val purchase by viewModel.purchase.collectAsState()
    val cityKey by viewModel.cityKey.collectAsState()
    val simNoticeDismissed by viewModel.simNoticeDismissed.collectAsState()

    val locationState by viewModel.locationState.collectAsState()

    val currentCity = catalog.cities.firstOrNull { it.key == cityKey }
    var showingPicker by remember { mutableStateOf(false) }
    var showingPrimer by remember { mutableStateOf(false) }
    var showingTheme by remember { mutableStateOf(false) }
    // Saveable: a rotation recreates the activity and must not close the map.
    var showingMap by rememberSaveable { mutableStateOf(false) }
    // Restored after process death before the catalog/GPS yield a city: the
    // map isn't up yet, so neither Back nor TalkBack may act as if it were.
    val mapUp = showingMap && currentCity != null
    var showingNoSms by remember { mutableStateOf(false) }
    var rainNonce by remember { mutableStateOf(0) }

    val themeId by viewModel.themeId.collectAsState()
    val appearanceRaw by viewModel.appearanceMode.collectAsState()
    val theme = AppTheme.resolve(themeId)
    val appearance = AppearanceMode.from(appearanceRaw)

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onLocationPermission(granted)
    }
    // Nothing to show and never asked: prime, then ask (iOS shows the primer
    // whenever authorization is still undetermined). With permission the
    // view model locates by itself on every start.
    androidx.compose.runtime.LaunchedEffect(cityKey == null) {
        if (cityKey == null && locationState is LocationState.Idle) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) showingPrimer = true
        }
    }

    // The third sent ticket asks for a Play rating (RatingPrompt), after the
    // notification-permission answer so the two never stack. The launcher
    // answers at once, without a dialog, once the permission is decided.
    // Saveable: a rotation while the permission dialog is up recreates the
    // activity, and the answer is delivered to the new launcher.
    var rateAfterNotifPermission by rememberSaveable { mutableStateOf(false) }
    val requestRating = { context.findActivity()?.let(PlayRating::request) }
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { granted ->
        // The ongoing notification was posted (and dropped) before the
        // permission existed; post it again now that it does.
        if (granted) viewModel.refreshOngoing()
        if (rateAfterNotifPermission) {
            rateAfterNotifPermission = false
            requestRating()
        }
    }
    val confirmPurchase = {
        val askForRating = viewModel.purchaseConfirmed()
        if (Build.VERSION.SDK_INT >= 33) {
            // Only ever set here: a second, no-op confirm must not clear it.
            if (askForRating) rateAfterNotifPermission = true
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (askForRating) {
            requestRating()
        }
    }

    // The "did you send it?" dialog may only appear once the SMS app has
    // covered us and gone away again: pause → resume while armed. The
    // ON_RESUME delivered on attach is a no-op (nothing paused yet).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.handOffLeft()
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.handOffReturned()
                    viewModel.refreshOngoing()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Fallback: armed but never paused within the timeout — the SMS app
    // didn't take over (disabled, or it bounced straight back).
    val armedAt = (purchase as? Purchase.Armed)?.pending?.armedAt
    androidx.compose.runtime.LaunchedEffect(armedAt) {
        val wait = viewModel.handOffDeadlineIn() ?: return@LaunchedEffect
        kotlinx.coroutines.delay(wait)
        viewModel.handOffTimedOut()
    }

    // Status-bar icons must follow what's painted behind them: the band's
    // darkness when there is one, the surface darkness otherwise.
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val surfaceDark = when (appearance) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.SYSTEM -> systemDark
    }
    val view = androidx.compose.ui.platform.LocalView.current
    val wantLightIcons = if (theme.band != null) theme.isDark else surfaceDark
    // The gesture pill sits on the surface at home and on the surface-tinted
    // scrim over the live map, so it follows the surface darkness in both.
    androidx.compose.runtime.LaunchedEffect(wantLightIcons, surfaceDark) {
        (view.context as? android.app.Activity)?.window?.let { window ->
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !wantLightIcons
            controller.isAppearanceLightNavigationBars = !surfaceDark
        }
    }

    ListkomatTheme(theme = theme, appearanceMode = appearance) {
        Scaffold(
            // Hidden under the opaque map, so keep it out of TalkBack's reach too.
            modifier = if (mapUp) Modifier.clearAndSetSemantics {} else Modifier,
            topBar = {
                val band = theme.band
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    navigationIcon = {
                        theme.mascot?.let { mascot ->
                            val label = stringResource(R.string.rain_button)
                            IconButton(onClick = { rainNonce += 1 }) {
                                // TalkBack says what it does, not the emoji's name.
                                Text(mascot, style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = label })
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { showingTheme = true }) {
                            Icon(Icons.Filled.Palette,
                                contentDescription = stringResource(R.string.theme_button),
                                tint = if (band != null) theme.onBand
                                       else MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { showingPicker = true }) {
                            // Buildings like iOS's building.2: a city, not a GPS pin.
                            Icon(Icons.Outlined.LocationCity,
                                contentDescription = stringResource(R.string.pick_city_button),
                                tint = if (band != null) theme.onBand
                                       else MaterialTheme.colorScheme.primary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = band ?: MaterialTheme.colorScheme.background,
                        titleContentColor = if (band != null) theme.onBand
                                            else MaterialTheme.colorScheme.onBackground,
                    ),
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                activeTicket?.let { active ->
                    ActiveTicketBanner(
                        ticket = active,
                        title = active.title(context, catalog),
                        onConfirmNow = viewModel::confirmNow,
                        onEnd = viewModel::endTicket,
                    )
                }
                if (currentCity == null) {
                    EmptyState(
                        state = locationState,
                        cityName = { key -> catalog.cities.firstOrNull { it.key == key }
                            ?.name(Locale.getDefault().language) },
                        onPick = { showingPicker = true },
                        onOpenSettings = {
                            try {
                                context.startActivity(Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)))
                            } catch (e: ActivityNotFoundException) {
                                // A stripped-down ROM; the picker is right above.
                            }
                        },
                    )
                } else {
                    // A city that changes by itself (a late fix) fades in, and
                    // its rows ignore taps for a moment: a tap aimed at the
                    // previous list must not buy a ticket for this one.
                    Crossfade(targetState = currentCity, label = "city") { city ->
                        val shownAt = remember(city.key) { SystemClock.uptimeMillis() }
                        TicketListScreen(
                            city = city,
                            updatedAt = catalog.updatedAt,
                            staleHint = refreshFailed,
                            showSimNotice = !simNoticeDismissed &&
                                viewModel.shouldShowSimNotice(Locale.getDefault().language),
                            onDismissSimNotice = viewModel::dismissSimNotice,
                            onOpenMap = { showingMap = true },
                            onBuy = { ticket ->
                                if (SystemClock.uptimeMillis() - shownAt < CITY_TAP_GUARD_MS) {
                                    // Aimed at the list that was here a moment ago.
                                } else if (!context.packageManager.hasSystemFeature(
                                        android.content.pm.PackageManager.FEATURE_TELEPHONY)) {
                                    // iOS parity: a device that can't send SMS at all (wifi
                                    // tablet) gets an explanation, not a dead intent.
                                    showingNoSms = true
                                } else if (viewModel.smsHandedOff(city, ticket)) {
                                    // Armed (and persisted) before we leave, so even
                                    // an immediate process death is remembered.
                                    try {
                                        context.startActivity(
                                            SmsPurchase.intent(city.smsNumber, ticket.code))
                                    } catch (e: ActivityNotFoundException) {
                                        viewModel.handOffFailed()
                                    } catch (e: SecurityException) {
                                        viewModel.handOffFailed()
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        // The map is a full-screen layer in the activity window (not a Dialog,
        // which has its own window): edge-to-edge and the system-bar tints
        // above apply to it. No navigation library — one destination.
        androidx.activity.compose.BackHandler(enabled = mapUp) { showingMap = false }
        AnimatedVisibility(
            visible = mapUp,
            enter = fadeIn() + slideInHorizontally { it / 5 },
            exit = fadeOut() + slideOutHorizontally { it / 5 },
        ) {
            currentCity?.let { city ->
                LiveMapScreen(city = city, theme = theme, onBack = { showingMap = false })
            }
        }
        if (showingNoSms) {
            AlertDialog(
                onDismissRequest = { showingNoSms = false },
                title = { Text(stringResource(R.string.sms_impossible_title)) },
                text = { Text(stringResource(R.string.sms_impossible_body)) },
                confirmButton = {
                    TextButton(onClick = { showingNoSms = false }) { Text("OK") }
                },
            )
        }
        RainOverlay(trigger = rainNonce, mascot = theme.mascot)
        if (showingTheme) {
            ThemeSheet(
                themeId = themeId,
                appearanceMode = appearance,
                onTheme = { viewModel.setTheme(it); showingTheme = false },
                onAppearance = { viewModel.setAppearanceMode(it.name) },
                onDismiss = { showingTheme = false },
            )
        }
        if (showingPrimer) {
            LocationPrimer(onContinue = {
                showingPrimer = false
                locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            })
        }
        if (showingPicker) {
            CityPickerSheet(
                cities = catalog.cities,
                selectedKey = currentCity?.key,
                onSelect = { city ->
                    viewModel.selectCity(city.key)
                    showingPicker = false
                },
                onDismiss = { showingPicker = false },
            )
        }
        when (val p = purchase) {
            is Purchase.AwaitingAnswer -> SmsSentDialog(
                onSent = confirmPurchase,
                onNotSent = viewModel::purchaseDismissed,
            )
            is Purchase.Armed -> if (p.timedOut) {
                SmsFailedAlert(onDismiss = viewModel::handOffFailureAcknowledged)
            }
            Purchase.Failed -> SmsFailedAlert(onDismiss = viewModel::handOffFailureAcknowledged)
            null -> {}
        }
    }
}

/** The Activity behind a Compose context (it may be wrapped). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Taps on a city's rows count only this long after it appeared. */
private const val CITY_TAP_GUARD_MS = 600L

/** iOS parity: searching / denied / too-far each explain themselves. */
@Composable
private fun EmptyState(
    state: LocationState,
    cityName: (String) -> String?,
    onPick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val far = (state as? LocationState.Located)
        ?.takeIf { it.distanceKm > NearestCity.MAX_DEFAULT_DISTANCE_KM }
    val denied = state is LocationState.Denied
    val title = when {
        far != null -> stringResource(R.string.empty_far)
        denied -> stringResource(R.string.empty_denied)
        state is LocationState.Searching -> stringResource(R.string.empty_searching)
        else -> stringResource(R.string.empty_pick_city)
    }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            far?.let {
                Text(
                    stringResource(R.string.empty_far_subtitle,
                        cityName(it.cityKey) ?: it.cityKey, it.distanceKm.toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (denied) {
                Text(
                    stringResource(R.string.empty_denied_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Button(onClick = onPick) { Text(stringResource(R.string.pick_city_button)) }
            if (denied) {
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings)) }
            }
        }
    }
}

/** Friendly priming dialog before the system prompt, so the ask makes sense. */
@Composable
private fun LocationPrimer(onContinue: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.primer_title)) },
        text = { Text(stringResource(R.string.primer_body)) },
        confirmButton = {
            Button(onClick = onContinue) { Text(stringResource(R.string.primer_continue)) }
        },
    )
}

/** iOS parity: .deviceCannotSendSMS is an alert, not a toast. */
@Composable
private fun SmsFailedAlert(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sms_impossible_title)) },
        text = { Text(stringResource(R.string.sms_no_app)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/** Asked when the user comes back from the SMS app — ACTION_SENDTO reports nothing. */
@Composable
private fun SmsSentDialog(onSent: () -> Unit, onNotSent: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotSent,
        title = { Text(stringResource(R.string.sms_sent_title)) },
        text = { Text(stringResource(R.string.sms_sent_message)) },
        confirmButton = {
            TextButton(onClick = onSent) { Text(stringResource(R.string.sms_sent_yes)) }
        },
        dismissButton = {
            TextButton(onClick = onNotSent) { Text(stringResource(R.string.sms_sent_no)) }
        },
    )
}
