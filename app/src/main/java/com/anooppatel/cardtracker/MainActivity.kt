package com.anooppatel.cardtracker

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.anooppatel.cardtracker.sms.SmsCapture
import com.anooppatel.cardtracker.ui.AppNavigation
import com.anooppatel.cardtracker.ui.theme.DueNextBillTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** @AndroidEntryPoint lets Hilt hand ViewModels (and through them, the repository) to this screen. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var smsCapture: SmsCapture

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always light, so the clock and battery icons must stay dark even in the phone's dark mode
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            DueNextBillTheme { AppNavigation() }
        }
    }

    // Every time the app comes to the front: SMS may have arrived while the phone kept the app stopped
    override fun onResume() {
        super.onResume()
        smsCapture.catchUp()
    }
}