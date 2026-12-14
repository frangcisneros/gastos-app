package com.gastosapp

import android.app.Application
import com.gastosapp.data.AppContainer

class GastosApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
