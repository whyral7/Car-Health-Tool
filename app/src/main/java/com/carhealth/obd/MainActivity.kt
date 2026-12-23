package com.carhealth.obd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.carhealth.obd.ui.CarHealthRoot
import com.carhealth.obd.ui.CarHealthTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { CarHealthTheme { CarHealthRoot(app) } }
    }

    override fun onStart() {
        super.onStart()
        app.hub.connectOnOpen()
    }
}
