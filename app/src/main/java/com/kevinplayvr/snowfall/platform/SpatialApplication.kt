package com.kevinplayvr.snowfall.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.kevinplayvr.snowfall.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
