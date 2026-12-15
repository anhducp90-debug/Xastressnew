package com.chitieu.app

import android.app.Application
import com.chitieu.app.data.AppSettings
import com.chitieu.app.notify.ReportWorker
import com.chitieu.app.ui.AppLock
import com.chitieu.app.ui.Fmt

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        Fmt.init(this)
        AppLock.lockIfEnabled()
        ReportWorker.schedule(this)
    }
}
