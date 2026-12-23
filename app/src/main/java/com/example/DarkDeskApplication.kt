package com.example

import android.app.Application
import android.os.StrictMode

/**
 * Minimal Application entry point for DarkDesk v1.7.2.
 *
 * Keeps cold startup lightweight: no blocking I/O or eager subsystem initialization
 * happens here. In debug builds, StrictMode logs accidental main-thread disk or
 * network operations and leaked closeables so regressions surface early.
 */
class DarkDeskApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
    }
}
