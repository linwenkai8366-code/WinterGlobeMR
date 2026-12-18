package com.example.santadoormr.pa7c92e14.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.example.santadoormr.pa7c92e14.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
