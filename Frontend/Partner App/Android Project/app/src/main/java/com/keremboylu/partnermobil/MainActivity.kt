package com.keremboylu.partnermobil

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.keremboylu.partnermobil.data.SessionStore
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.features.AppRoot
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PartnerTheme

class MainActivity : ComponentActivity() {
    /** Kept for the whole process so rotation does not sign the user out of the screen state. */
    private val app: AppModel
        get() = shared ?: AppModel(SessionStore(applicationContext)).also { shared = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PartnerTheme {
                Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), color = Palette.background) {
                    AppRoot(app)
                }
            }
        }
    }

    private companion object {
        var shared: AppModel? = null
    }
}
