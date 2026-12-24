package com.carhealth.obd.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.R
import kotlinx.coroutines.delay

/** Where the user is: a path such as "health" or "code/P0301", newest last. */
class Navigator(private val get: () -> List<String>, private val set: (List<String>) -> Unit, private val forget: (List<String>) -> Unit = {}) {
    fun open(route: String) = set(get() + route)
    /** Leaves the page for good, so opening it again starts it afresh. */
    fun back() { val left = get(); set(left.dropLast(1)); forget(left) }
    fun tab(route: String) = set(listOf(route))
}

private val TABS = listOf(
    Triple("health", "Health", R.drawable.ic_scan),
    Triple("live", "Live", R.drawable.ic_live),
    Triple("tyres", "Tyres", R.drawable.ic_tyre),
    Triple("garage", "Garage", R.drawable.ic_garage),
)

@Composable
fun CarHealthRoot(app: CarHealthApp, start: String = "health") {
    var stack by rememberSaveable { mutableStateOf(listOf(start)) }
    val pages = rememberSaveableStateHolder()
    val nav = remember(pages) { Navigator({ stack }, { stack = it }, { pages.removeState(it.joinToString(">")) }) }
    val state by app.hub.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    BackHandler(stack.size > 1) { nav.back() }
    BackHandler(stack.size == 1 && stack.first() != "health") { nav.tab("health") }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            app.hub.clearMessage()
        }
    }

    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    SideEffect {
        (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !dark }
    }

    if (state.unplaced != null) WhichCar(app)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.navigationBars,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSurface, selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.outline, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = Color.Transparent,
                    )
                    TABS.forEach { (tab, label, icon) ->
                        NavigationBarItem(stack.first() == tab, { nav.tab(tab) }, { Glyph(icon) }, label = { Text(label, style = MaterialTheme.typography.labelMedium) }, colors = colors)
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            stack, Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            transitionSpec = {
                // Going deeper slides in from the right, going back slides out to it, and tabs only fade.
                val step = when {
                    targetState.first() != initialState.first() || targetState.size == initialState.size -> 0
                    targetState.size > initialState.size -> 1
                    else -> -1
                }
                (fadeIn(tween(220, 40)) + slideInHorizontally(tween(260)) { it / 8 * step }) togetherWith
                    (fadeOut(tween(120)) + slideOutHorizontally(tween(260)) { -it / 8 * step })
            },
            contentKey = { it.joinToString(">") }, label = "page",
        ) { shown ->
            val route = shown.last()
            // Keeps scroll position and typed text for when the user comes back.
            pages.SaveableStateProvider(shown.joinToString(">")) {
                val argument = route.substringAfter('/', "")
                when (route.substringBefore('/')) {
                    "health" -> HealthScreen(app, state, nav)
                    "live" -> LiveScreen(state, nav)
                    "tyres" -> TyresScreen(app, state)
                    "garage" -> GarageScreen(app, state, nav)
                    "connect" -> ConnectScreen(app, state, nav)
                    "code" -> CodeScreen(argument, state.scan, app, nav)
                    "issue" -> IssueScreen(argument, state, nav)
                    "codes" -> CodeSearchScreen(nav)
                    "used" -> UsedCarScreen(state, nav)
                    "history" -> HistoryScreen(app, nav)
                    "scan" -> ScanScreen(argument.toLongOrNull(), app, nav)
                    "reminders" -> RemindersScreen(app, nav)
                    "car" -> CarScreen(argument.toIntOrNull(), app, state, nav)
                    "cars" -> CarsScreen(app, state, nav)
                    "credits" -> CreditsScreen(nav)
                    "auto" -> AndroidAutoScreen(nav)
                }
            }
        }
    }
}

/** Asks which car the scanner is in. It cannot be waved away, because the scan has to go somewhere. */
@Composable
private fun WhichCar(app: CarHealthApp) {
    val cars by app.store.cars.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Which car is this?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Muted("The scanner is in a different car from the one shown. Your answer keeps each car's scans apart, and you are asked only once per car.")
                cars.filter { it.vin == null }.forEach { car -> QuietButton(car.label) { app.hub.placeIn(car.id) } }
                QuietButton("Another car") { app.hub.placeIn(null) }
            }
        },
        confirmButton = {},
    )
}

/** The current time, refreshed so "2 minutes ago" stays true. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}
