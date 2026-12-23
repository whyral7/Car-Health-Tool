package com.carhealth.obd

import android.app.Application
import android.content.Context
import com.carhealth.obd.data.Store
import com.carhealth.obd.drive.CarHub
import com.carhealth.obd.drive.Notifier
import com.carhealth.obd.drive.ReminderWorker
import com.carhealth.obd.drive.Speaker
import com.carhealth.obd.tpms.TyreScanner

class CarHealthApp : Application() {
    lateinit var store: Store
        private set
    lateinit var speaker: Speaker
        private set
    lateinit var tyres: TyreScanner
        private set
    lateinit var hub: CarHub
        private set

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        store = Store(this)
        speaker = Speaker(this)
        tyres = TyreScanner(this, store)
        hub = CarHub(this, store, tyres, speaker)
        ReminderWorker.schedule(this)
    }
}

val Context.app: CarHealthApp get() = applicationContext as CarHealthApp
