package com.discocock.launcher

import android.app.Application
import com.discocock.launcher.di.AppContainer
import com.discocock.launcher.util.initLocale

class DiscoApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        initLocale(this)
        container = AppContainer(this)
    }
}
