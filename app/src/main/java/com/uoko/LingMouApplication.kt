package com.uoko

import android.app.Application
import com.uoko.core.data.ServiceLocator

class LingMouApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val container = ServiceLocator.init(this)
        container.bootstrap()
    }
}
