package com.carhealth.obd.auto

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.lifecycleScope
import com.carhealth.obd.app
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class HealthCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(this).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            carContext.app.hub.connectLast()
            return LinesScreen(carContext, "Car Health", root = true)
        }
    }
}

/** A list of up to six rows. The first screen shows health and tyres, the second shows gauges. */
@Suppress("DEPRECATION") // The replacement needs a newer car API level than some cars have.
private class LinesScreen(context: CarContext, private val title: String, private val root: Boolean) : Screen(context) {
    private val hub = context.app.hub

    init {
        lifecycleScope.launch {
            hub.state.map { lines() }.distinctUntilChanged().conflate().collect {
                invalidate()
                // Google limits how often a car screen may change.
                delay(3_000)
            }
        }
    }

    private fun lines(): List<CarLine> {
        val state = hub.state.value
        if (!root) return CarLines.gauges(state).take(6)
        val important = CarLines.gauges(state).filter { it.id == "pid:COOLANT" || it.id == "pid:VOLTAGE" }
        val tyre = CarLines.tyres(state, carContext.app.store.profile.value.targets, System.currentTimeMillis())
        return (CarLines.health(state).take(3) + important + tyre.take(1)).take(6)
    }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        lines().forEach { list.addItem(Row.Builder().setTitle(it.title).addText(it.detail).build()) }
        val button = when {
            !root -> null
            hub.state.value.connected -> Action.Builder().setTitle("Gauges").setOnClickListener {
                screenManager.push(LinesScreen(carContext, "Live readings", root = false))
            }.build()
            else -> Action.Builder().setTitle("Connect").setOnClickListener { hub.connectLast() }.build()
        }
        return ListTemplate.Builder().setTitle(title).setSingleList(list.build())
            .setHeaderAction(if (root) Action.APP_ICON else Action.BACK)
            .apply { button?.let { setActionStrip(ActionStrip.Builder().addAction(it).build()) } }
            .build()
    }
}
