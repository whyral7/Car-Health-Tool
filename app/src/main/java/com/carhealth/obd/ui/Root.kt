package com.carhealth.obd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.R
import kotlinx.coroutines.delay

/** Where the user is: a path such as "health" or "code/P0301", newest last. */
class Navigator(private val get: () -> List<String>, private val set: (List<String>) -> Unit) {
    fun open(route: String) = set(get() + route)
    fun back() = set(get().dropLast(1))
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
    val nav = remember { Navigator({ stack }, { stack = it }) }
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                TABS.forEach { (route, label, icon) ->
                    NavigationBarItem(stack.first() == route, { nav.tab(route) }, { Glyph(icon) }, label = { Text(label) })
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val route = stack.last()
            // Each page keeps its own scroll position and form fields.
            key(route) {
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
                    "car" -> CarScreen(app, nav)
                    "auto" -> AndroidAutoScreen(nav)
                }
            }
        }
    }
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
