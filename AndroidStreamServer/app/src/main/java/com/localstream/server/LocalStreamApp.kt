package com.localstream.server

import android.app.Application
import com.localstream.server.data.AppState

class LocalStreamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppState.init(this)
    }
}
